package dev.crossbeat.wear.health

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.crossbeat.protocol.v1.HealthBatch
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.Workout

/** What a queue row holds: a [HealthSample] or a [Workout], serialized as protobuf. */
enum class QueueItemKind(val code: Int) {
    SAMPLE(0),
    WORKOUT(1);

    companion object {
        fun fromCode(code: Int): QueueItemKind? = entries.firstOrNull { it.code == code }
    }
}

/**
 * One pending item of the health queue (spec 003, FR-003).
 *
 * [syncVersion] is the proto `uint32` read as unsigned, so versions above [Int.MAX_VALUE]
 * (the bridge derives them from timestamps in seconds) still compare correctly.
 * [type] is the [dev.crossbeat.protocol.v1.HealthType] or [dev.crossbeat.protocol.v1.WorkoutType] number.
 */
class QueueItem(
    val syncId: String,
    val syncVersion: Long,
    val kind: QueueItemKind,
    val type: Int,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val payload: ByteArray,
    val insertedAtMs: Long,
) {
    companion object {
        fun of(sample: HealthSample, nowMs: Long) = QueueItem(
            syncId = sample.sync_id,
            syncVersion = sample.sync_version.toUInt().toLong(),
            kind = QueueItemKind.SAMPLE,
            type = sample.type.value,
            startEpochMs = sample.start_epoch_ms,
            endEpochMs = sample.end_epoch_ms,
            payload = HealthSample.ADAPTER.encode(sample),
            insertedAtMs = nowMs,
        )

        fun of(workout: Workout, nowMs: Long) = QueueItem(
            syncId = workout.sync_id,
            syncVersion = workout.sync_version.toUInt().toLong(),
            kind = QueueItemKind.WORKOUT,
            type = workout.type.value,
            startEpochMs = workout.start_epoch_ms,
            endEpochMs = workout.end_epoch_ms,
            payload = Workout.ADAPTER.encode(workout),
            insertedAtMs = nowMs,
        )

        /** Queue items of a [HealthBatch], skipping the ones that are not valid to store. */
        fun ofBatch(batch: HealthBatch, nowMs: Long): List<QueueItem> =
            batch.samples.filter { it.isStorable() }.map { of(it, nowMs) } +
                batch.workouts.filter { it.isStorable() }.map { of(it, nowMs) }

        private fun HealthSample.isStorable() =
            sync_id.isNotBlank() && end_epoch_ms >= start_epoch_ms && !value_.isNaN() && !value_.isInfinite()

        private fun Workout.isStorable() = sync_id.isNotBlank() && end_epoch_ms >= start_epoch_ms
    }
}

/** Builds the [HealthBatch] for [items]. Rows whose payload does not decode go to [corrupt]. */
fun buildBatch(items: List<QueueItem>, corrupt: MutableList<QueueItem>? = null): HealthBatch {
    val samples = mutableListOf<HealthSample>()
    val workouts = mutableListOf<Workout>()
    for (item in items) {
        try {
            when (item.kind) {
                QueueItemKind.SAMPLE -> samples += HealthSample.ADAPTER.decode(item.payload)
                QueueItemKind.WORKOUT -> workouts += Workout.ADAPTER.decode(item.payload)
            }
        } catch (e: Exception) {
            corrupt?.add(item)
        }
    }
    return HealthBatch(samples = samples, workouts = workouts)
}

/**
 * Persistent queue of health items waiting for the iPhone's [dev.crossbeat.protocol.v1.HealthAck].
 * The SQLite implementation is [SqliteHealthQueue]; tests use an in-memory one.
 */
interface HealthQueueStore {
    /**
     * Inserts new items; replaces a stored item only when the incoming `sync_version` is greater
     * (equal or lower is a no-op). Returns the `sync_id`s that are durably in the queue afterwards
     * (inserted, replaced or already present), so they can be acknowledged to the sender.
     */
    fun upsert(items: List<QueueItem>): List<String>

    /** Oldest-first (by insertion) items, at most [limit]. */
    fun oldest(limit: Int): List<QueueItem>

    /**
     * Removes acknowledged items. An entry only removes the row if the stored version is at most
     * the acknowledged one, so an item replaced while its batch was in flight stays queued.
     */
    fun deleteAcked(acked: Map<String, Long>): Int

    /** Drops every item whose end time is before [cutoffEpochMs]. */
    fun pruneEndedBefore(cutoffEpochMs: Long): Int

    fun count(): Int

    fun lastAckEpochMs(): Long?
    fun setLastAckEpochMs(epochMs: Long)

    fun lastBridgeBatchEpochMs(): Long?
    fun setLastBridgeBatchEpochMs(epochMs: Long)
}

/** `health_queue.db`, decided in plan 003 (SQLite instead of Room). */
class SqliteHealthQueue(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION),
    HealthQueueStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE items (
                sync_id TEXT PRIMARY KEY NOT NULL,
                sync_version INTEGER NOT NULL,
                kind INTEGER NOT NULL,
                type INTEGER NOT NULL,
                start_ms INTEGER NOT NULL,
                end_ms INTEGER NOT NULL,
                payload BLOB NOT NULL,
                inserted_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX items_inserted_at ON items(inserted_at)")
        db.execSQL("CREATE INDEX items_end_ms ON items(end_ms)")
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Only one version so far.
    }

    override fun upsert(items: List<QueueItem>): List<String> {
        if (items.isEmpty()) return emptyList()
        val db = writableDatabase
        val stored = ArrayList<String>(items.size)
        db.beginTransaction()
        try {
            for (item in items) {
                val values = ContentValues().apply {
                    put("sync_id", item.syncId)
                    put("sync_version", item.syncVersion)
                    put("kind", item.kind.code)
                    put("type", item.type)
                    put("start_ms", item.startEpochMs)
                    put("end_ms", item.endEpochMs)
                    put("payload", item.payload)
                    put("inserted_at", item.insertedAtMs)
                }
                val rowId = db.insertWithOnConflict("items", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                if (rowId == -1L) {
                    // Existing sync_id: replace only with a newer version.
                    values.remove("sync_id")
                    db.update(
                        "items",
                        values,
                        "sync_id = ? AND sync_version < ?",
                        arrayOf(item.syncId, item.syncVersion.toString()),
                    )
                }
                stored += item.syncId
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return stored
    }

    override fun oldest(limit: Int): List<QueueItem> {
        val result = ArrayList<QueueItem>()
        readableDatabase.query(
            "items",
            arrayOf("sync_id", "sync_version", "kind", "type", "start_ms", "end_ms", "payload", "inserted_at"),
            null, null, null, null,
            "inserted_at ASC, rowid ASC",
            limit.toString(),
        ).use { c ->
            while (c.moveToNext()) {
                val kind = QueueItemKind.fromCode(c.getInt(2)) ?: continue
                result += QueueItem(
                    syncId = c.getString(0),
                    syncVersion = c.getLong(1),
                    kind = kind,
                    type = c.getInt(3),
                    startEpochMs = c.getLong(4),
                    endEpochMs = c.getLong(5),
                    payload = c.getBlob(6),
                    insertedAtMs = c.getLong(7),
                )
            }
        }
        return result
    }

    override fun deleteAcked(acked: Map<String, Long>): Int {
        if (acked.isEmpty()) return 0
        val db = writableDatabase
        var deleted = 0
        db.beginTransaction()
        try {
            for ((syncId, version) in acked) {
                deleted += db.delete(
                    "items",
                    "sync_id = ? AND sync_version <= ?",
                    arrayOf(syncId, version.toString()),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    override fun pruneEndedBefore(cutoffEpochMs: Long): Int =
        writableDatabase.delete("items", "end_ms < ?", arrayOf(cutoffEpochMs.toString()))

    override fun count(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM items", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    override fun lastAckEpochMs(): Long? = getMeta(META_LAST_ACK)
    override fun setLastAckEpochMs(epochMs: Long) = setMeta(META_LAST_ACK, epochMs)

    override fun lastBridgeBatchEpochMs(): Long? = getMeta(META_LAST_BRIDGE_BATCH)
    override fun setLastBridgeBatchEpochMs(epochMs: Long) = setMeta(META_LAST_BRIDGE_BATCH, epochMs)

    private fun getMeta(key: String): Long? =
        readableDatabase.query("meta", arrayOf("value"), "key = ?", arrayOf(key), null, null, null)
            .use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun setMeta(key: String, value: Long) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        writableDatabase.insertWithOnConflict("meta", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private companion object {
        const val DB_NAME = "health_queue.db"
        const val DB_VERSION = 1
        const val META_LAST_ACK = "last_ack_ms"
        const val META_LAST_BRIDGE_BATCH = "last_bridge_batch_ms"
    }
}
