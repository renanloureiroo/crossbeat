package dev.crossbeat.wear.health

import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.HealthAck
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.Source
import dev.crossbeat.wear.channel.ChannelState
import dev.crossbeat.wear.channel.CrossbeatChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

val READY_WITH_HEALTH = ChannelState.Ready("iPhone", "1.0", setOf(Capability.CAPABILITY_HEALTH))

/** In-memory [HealthQueueStore] with the same upsert/ack rules as the SQLite one. */
class InMemoryHealthQueue : HealthQueueStore {
    private val items = LinkedHashMap<String, QueueItem>()
    private var lastAck: Long? = null
    private var lastBridge: Long? = null

    @Synchronized override fun upsert(items: List<QueueItem>): List<String> = items.map { item ->
        val existing = this.items[item.syncId]
        if (existing == null || item.syncVersion > existing.syncVersion) this.items[item.syncId] = item
        item.syncId
    }

    @Synchronized override fun oldest(limit: Int): List<QueueItem> =
        items.values.sortedBy { it.insertedAtMs }.take(limit)

    @Synchronized override fun deleteAcked(acked: Map<String, Long>): Int {
        var n = 0
        for ((id, version) in acked) {
            val existing = items[id] ?: continue
            if (existing.syncVersion <= version) {
                items.remove(id)
                n++
            }
        }
        return n
    }

    @Synchronized override fun pruneEndedBefore(cutoffEpochMs: Long): Int {
        val old = items.values.filter { it.endEpochMs < cutoffEpochMs }.map { it.syncId }
        old.forEach { items.remove(it) }
        return old.size
    }

    @Synchronized override fun count(): Int = items.size
    @Synchronized fun ids(): Set<String> = items.keys.toSet()
    @Synchronized fun get(id: String): QueueItem? = items[id]
    override fun lastAckEpochMs(): Long? = lastAck
    override fun setLastAckEpochMs(epochMs: Long) { lastAck = epochMs }
    override fun lastBridgeBatchEpochMs(): Long? = lastBridge
    override fun setLastBridgeBatchEpochMs(epochMs: Long) { lastBridge = epochMs }
}

/** [CrossbeatChannel] whose peer answers each sent envelope with [responder] (null: silence). */
class FakeChannel(initial: ChannelState = READY_WITH_HEALTH) : CrossbeatChannel {
    override val state = MutableStateFlow(initial)
    override val incoming = MutableSharedFlow<Envelope>(extraBufferCapacity = 64)
    val sent = mutableListOf<Envelope>()
    var sendResult = true
    var responder: (Envelope) -> HealthAck? = { env ->
        val batch = env.health_batch!!
        HealthAck(sync_ids = batch.samples.map { it.sync_id } + batch.workouts.map { it.sync_id })
    }

    override suspend fun send(envelope: Envelope): Boolean {
        if (state.value !is ChannelState.Ready || !sendResult) return false
        sent += envelope
        responder(envelope)?.let { incoming.emit(Envelope(protocol_version = 1, health_ack = it)) }
        return true
    }
}

fun sample(
    i: Int,
    endMs: Long,
    version: Int = 1,
    type: HealthType = HealthType.HEALTH_TYPE_STEPS,
): HealthSample = HealthSample(
    sync_id = PassiveMapper.syncId(type, endMs - 60_000 - i, endMs - i),
    sync_version = version,
    type = type,
    start_epoch_ms = endMs - 60_000 - i,
    end_epoch_ms = endMs - i,
    value_ = 10.0 + i,
    unit = "count",
    source = Source.SOURCE_WATCH_HEALTH_SERVICES,
)
