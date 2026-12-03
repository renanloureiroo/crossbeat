package dev.crossbeat.wear.health

import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.HealthAck
import dev.crossbeat.wear.channel.ChannelState
import dev.crossbeat.wear.channel.CrossbeatChannel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Sends the health queue to the iPhone (spec 003, FR-004/FR-005/FR-010).
 *
 * Triggers: the channel becomes [ChannelState.Ready] with [Capability.CAPABILITY_HEALTH]; new
 * items ([notifyNewItems], gathered for [Config.newItemsDelay]); every [Config.retryInterval]
 * while the queue is not empty. One batch is in flight at a time.
 */
class HealthSyncEngine(
    private val queue: HealthQueueStore,
    private val channel: CrossbeatChannel,
    private val scope: CoroutineScope,
    private val config: Config = Config(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    data class Config(
        val batchSize: Int = 50,
        val ackTimeout: Duration = 30.seconds,
        val newItemsDelay: Duration = 60.seconds,
        val retryInterval: Duration = 15.minutes,
        val retention: Duration = 30.days,
    )

    /** Why a [drain] stopped. */
    enum class StopReason { EMPTY, NOT_READY, SEND_FAILED, NO_ACK, NOTHING_ACKED }

    data class DrainResult(val batchesAcked: Int, val itemsAcked: Int, val stopReason: StopReason)

    private val started = AtomicBoolean(false)
    private val inFlight = Mutex()
    private val kicks = Channel<Unit>(Channel.CONFLATED)
    private val nudges = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            for (kick in kicks) {
                try {
                    drain()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    logW("health sync failed: ${e.javaClass.simpleName}")
                }
            }
        }
        scope.launch {
            channel.state
                .map { isReady(it) }
                .distinctUntilChanged()
                .filter { it }
                .collect { kicks.trySend(Unit) }
        }
        scope.launch {
            for (nudge in nudges) {
                delay(config.newItemsDelay)
                nudges.tryReceive() // fold nudges that arrived while waiting
                kicks.trySend(Unit)
            }
        }
        scope.launch {
            while (true) {
                delay(config.retryInterval)
                val pending = withContext(ioDispatcher) { queue.count() }
                if (pending > 0) kicks.trySend(Unit)
            }
        }
    }

    /** New items were queued; a send happens after [Config.newItemsDelay]. */
    fun notifyNewItems() {
        nudges.trySend(Unit)
    }

    /** Sends right away (still one batch at a time). */
    fun syncNow() {
        kicks.trySend(Unit)
    }

    /**
     * Sends batches of at most [Config.batchSize] until the queue is empty, the channel is not
     * ready, or a batch is not acknowledged within [Config.ackTimeout]. Only acknowledged ids leave
     * the queue.
     */
    suspend fun drain(): DrainResult = inFlight.withLock {
        var batches = 0
        var acked = 0
        withContext(ioDispatcher) { queue.pruneEndedBefore(clock() - config.retention.inWholeMilliseconds) }
        while (true) {
            if (!isReady(channel.state.value)) return@withLock DrainResult(batches, acked, StopReason.NOT_READY)

            val items = withContext(ioDispatcher) { queue.oldest(config.batchSize) }
            if (items.isEmpty()) return@withLock DrainResult(batches, acked, StopReason.EMPTY)

            val corrupt = mutableListOf<QueueItem>()
            val batch = buildBatch(items, corrupt)
            if (corrupt.isNotEmpty()) {
                logW("dropping ${corrupt.size} unreadable queue items")
                withContext(ioDispatcher) { queue.deleteAcked(corrupt.associate { it.syncId to it.syncVersion }) }
            }
            val sent = items - corrupt.toSet()
            if (sent.isEmpty()) continue
            val versions = sent.associate { it.syncId to it.syncVersion }

            val outcome = sendAndAwaitAck(Envelope(health_batch = batch), versions.keys)
            val ack = when (outcome) {
                is Outcome.Acked -> outcome.ack
                Outcome.SendFailed -> return@withLock DrainResult(batches, acked, StopReason.SEND_FAILED)
                Outcome.Timeout -> {
                    logI("health batch of ${sent.size} not acknowledged in time")
                    return@withLock DrainResult(batches, acked, StopReason.NO_ACK)
                }
            }

            val confirmed = ack.sync_ids.filter { it in versions }.toSet()
            withContext(ioDispatcher) {
                queue.deleteAcked(versions.filterKeys { it in confirmed })
                queue.setLastAckEpochMs(clock())
            }
            batches++
            acked += confirmed.size
            logI("health batch acknowledged: ${confirmed.size}/${sent.size}")
            if (confirmed.isEmpty()) return@withLock DrainResult(batches, acked, StopReason.NOTHING_ACKED)
        }
        @Suppress("UNREACHABLE_CODE")
        DrainResult(batches, acked, StopReason.EMPTY)
    }

    private sealed interface Outcome {
        data class Acked(val ack: HealthAck) : Outcome
        data object SendFailed : Outcome
        data object Timeout : Outcome
    }

    private suspend fun sendAndAwaitAck(envelope: Envelope, ids: Set<String>): Outcome = coroutineScope {
        // Subscribe before sending so a fast ack is not missed. An ack that mentions none of the
        // ids (left over from an earlier, timed-out batch) is ignored; an empty one counts.
        val ackWait = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(config.ackTimeout) {
                channel.incoming
                    .mapNotNull { it.health_ack }
                    .first { ack -> ack.sync_ids.isEmpty() || ack.sync_ids.any { it in ids } }
            }
        }
        val ok = try {
            channel.send(envelope)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            false
        }
        if (!ok) {
            ackWait.cancel()
            return@coroutineScope Outcome.SendFailed
        }
        ackWait.await()?.let { Outcome.Acked(it) } ?: Outcome.Timeout
    }

    private fun isReady(state: ChannelState): Boolean =
        state is ChannelState.Ready && Capability.CAPABILITY_HEALTH in state.capabilities
}
