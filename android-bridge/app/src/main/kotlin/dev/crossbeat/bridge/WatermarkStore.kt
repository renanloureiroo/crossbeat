package dev.crossbeat.bridge

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Watermark rule (spec 004, FR-005). Pure so it can be unit tested.
 *
 * - First run: the watermark is `now - 7 days`.
 * - Each run reads from `watermark - 36 h`, to pick up nights that Samsung Health reprocessed.
 * - The watermark only advances, to the latest end time among the read items, when every sent
 *   item was acknowledged. Otherwise it stays and the next run retries the same window.
 *
 * Active calories (spec 006, FR-005) come in hourly buckets and only closed hours are sent, so
 * they are never reprocessed: the window starts at the watermark truncated to the hour, with no
 * re-read margin, and the watermark ends up at the end of the last acknowledged hour.
 */
object WatermarkPolicy {
    val FIRST_RUN_LOOKBACK: Duration = Duration.ofDays(7)
    val REREAD: Duration = Duration.ofHours(36)

    fun initial(now: Instant): Instant = now.minus(FIRST_RUN_LOOKBACK)

    fun readFrom(watermark: Instant): Instant = watermark.minus(REREAD)

    /**
     * Start of the active calories window: the watermark truncated to the clock hour of [zone]
     * (Samsung Health groups by local time, and some zones are offset by 30 or 45 minutes).
     */
    fun readFromHour(watermark: Instant, zone: ZoneId): Instant =
        watermark.atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant()

    /** Keeps only well-formed buckets that are already over at [now]. */
    fun closedHours(buckets: List<ActiveCaloriesRecord>, now: Instant): List<ActiveCaloriesRecord> =
        buckets.filter { it.end.isAfter(it.start) && !it.end.isAfter(now) }

    /**
     * @param readEnds end instants of every item read in this run.
     * @param sentIds sync ids sent to the watch.
     * @param ackedIds sync ids the watch confirmed.
     * @return the new watermark (possibly the current one).
     */
    fun advance(
        current: Instant,
        readEnds: Collection<Instant>,
        sentIds: Set<String>,
        ackedIds: Set<String>,
    ): Instant {
        if (readEnds.isEmpty()) return current
        if (!ackedIds.containsAll(sentIds)) return current
        val latest = readEnds.max()
        return if (latest.isAfter(current)) latest else current
    }
}

/** Outcome of the last sync of one kind, shown in the UI. */
enum class SyncStatus {
    OK,
    NOTHING_NEW,
    SDK_UNAVAILABLE,
    NO_PERMISSION,
    READ_FAILED,
    WATCH_UNREACHABLE,
    ACK_TIMEOUT,
    SEND_FAILED,
    PARTIAL_ACK,
}

data class LastRun(
    val at: Instant,
    val status: SyncStatus,
    val readCount: Int,
    val ackedCount: Int,
)

/** Persistent state of the bridge: watermarks and last run per kind. */
interface BridgeStateStore {
    suspend fun watermark(kind: HealthKind): Instant?
    suspend fun setWatermark(kind: HealthKind, value: Instant)
    suspend fun setLastRun(kind: HealthKind, run: LastRun)
}

data class KindState(val watermark: Instant?, val lastRun: LastRun?)

private val Context.bridgeDataStore: DataStore<Preferences> by preferencesDataStore(name = "bridge_state")

/** DataStore implementation of [BridgeStateStore]. */
class WatermarkStore(context: Context) : BridgeStateStore {

    private val store = context.applicationContext.bridgeDataStore

    /** Snapshot of every kind, for the UI. */
    val states: Flow<Map<HealthKind, KindState>> = store.data.map { prefs ->
        HealthKind.entries.associateWith { kind ->
            KindState(watermark = prefs.watermarkOf(kind), lastRun = prefs.lastRunOf(kind))
        }
    }

    override suspend fun watermark(kind: HealthKind): Instant? = store.data.first().watermarkOf(kind)

    override suspend fun setWatermark(kind: HealthKind, value: Instant) {
        store.edit { it[Keys.watermark(kind)] = value.toEpochMilli() }
    }

    override suspend fun setLastRun(kind: HealthKind, run: LastRun) {
        store.edit {
            it[Keys.runAt(kind)] = run.at.toEpochMilli()
            it[Keys.runStatus(kind)] = run.status.name
            it[Keys.runRead(kind)] = run.readCount
            it[Keys.runAcked(kind)] = run.ackedCount
        }
    }

    private fun Preferences.watermarkOf(kind: HealthKind): Instant? =
        this[Keys.watermark(kind)]?.let(Instant::ofEpochMilli)

    private fun Preferences.lastRunOf(kind: HealthKind): LastRun? {
        val at = this[Keys.runAt(kind)] ?: return null
        val status = this[Keys.runStatus(kind)]
            ?.let { name -> SyncStatus.entries.firstOrNull { it.name == name } }
            ?: return null
        return LastRun(
            at = Instant.ofEpochMilli(at),
            status = status,
            readCount = this[Keys.runRead(kind)] ?: 0,
            ackedCount = this[Keys.runAcked(kind)] ?: 0,
        )
    }

    private object Keys {
        private fun prefix(kind: HealthKind) = kind.key
        fun watermark(kind: HealthKind) = longPreferencesKey("${prefix(kind)}_watermark_ms")
        fun runAt(kind: HealthKind) = longPreferencesKey("${prefix(kind)}_last_run_ms")
        fun runStatus(kind: HealthKind) = stringPreferencesKey("${prefix(kind)}_last_status")
        fun runRead(kind: HealthKind) = intPreferencesKey("${prefix(kind)}_last_read")
        fun runAcked(kind: HealthKind) = intPreferencesKey("${prefix(kind)}_last_acked")
    }
}
