package dev.crossbeat.bridge

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.HealthBatch
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.Workout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Data Layer constants shared with wear/ (docs/protocolo.md, "Data Layer"). */
object DataLayer {
    const val WATCH_CAPABILITY = "crossbeat_wear"
    const val BATCH_PATH = "/crossbeat/v1/health/batch"
    const val ACK_PATH = "/crossbeat/v1/health/ack"
    const val PROTOCOL_VERSION = 1
}

/** Minimal view of the Wearable Data Layer, so the batching logic can be tested with a fake. */
interface WatchTransport {
    /** Id of a reachable node announcing [DataLayer.WATCH_CAPABILITY], or null. */
    suspend fun reachableWatch(): String?

    /** Runs [block] while every payload received on [DataLayer.ACK_PATH] is passed to [onAck]. */
    suspend fun <T> withAckListener(onAck: (ByteArray) -> Unit, block: suspend () -> T): T

    suspend fun send(nodeId: String, path: String, payload: ByteArray)
}

data class SendResult(
    val sentIds: Set<String>,
    val ackedIds: Set<String>,
    val failure: Failure?,
) {
    enum class Failure { WATCH_UNREACHABLE, ACK_TIMEOUT, SEND_FAILED }

    val allAcked: Boolean get() = failure == null && ackedIds.containsAll(sentIds)
}

/**
 * Sends health items to the watch in batches of at most [batchSize] and waits up to [ackTimeout]
 * for each batch's `HealthAck`. Stops at the first failed batch; the caller keeps the watermark.
 *
 * Acks carry no batch id, so every ack received during the session is accumulated and a batch is
 * considered answered by the first ack that mentions one of its ids. A late ack for an earlier
 * batch still counts towards [SendResult.ackedIds].
 */
class WatchSender(
    private val transport: WatchTransport,
    private val ackTimeout: Duration = 30.seconds,
    private val batchSize: Int = 50,
) {
    init {
        require(batchSize > 0)
    }

    suspend fun send(samples: List<HealthSample>, workouts: List<Workout>): SendResult {
        val items: List<Item> = samples.map { Item.Sample(it) } + workouts.map { Item.Training(it) }
        if (items.isEmpty()) return SendResult(emptySet(), emptySet(), null)

        val nodeId = transport.reachableWatch()
            ?: return SendResult(emptySet(), emptySet(), SendResult.Failure.WATCH_UNREACHABLE)

        val acks = Channel<Set<String>>(Channel.UNLIMITED)
        val sent = LinkedHashSet<String>()
        val acked = HashSet<String>()

        val failure = transport.withAckListener(
            onAck = { payload -> decodeAck(payload)?.let { acks.trySend(it) } },
        ) {
            for (batch in items.chunked(batchSize)) {
                val ids = batch.map { it.syncId }.toSet()
                try {
                    transport.send(nodeId, DataLayer.BATCH_PATH, encode(batch))
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    return@withAckListener SendResult.Failure.SEND_FAILED
                }
                sent += ids
                val answered = withTimeoutOrNull(ackTimeout) {
                    while (true) {
                        val ackIds = acks.receive()
                        acked += ackIds
                        if (ackIds.any { it in ids }) break
                    }
                }
                if (answered == null) return@withAckListener SendResult.Failure.ACK_TIMEOUT
            }
            null
        }
        // Drain acks that arrived after the last wait.
        while (true) acked += acks.tryReceive().getOrNull() ?: break
        acks.close()

        return SendResult(sentIds = sent, ackedIds = acked intersect sent, failure = failure)
    }

    private sealed interface Item {
        val syncId: String

        data class Sample(val value: HealthSample) : Item {
            override val syncId: String get() = value.sync_id
        }

        data class Training(val value: Workout) : Item {
            override val syncId: String get() = value.sync_id
        }
    }

    private fun encode(batch: List<Item>): ByteArray = Envelope.ADAPTER.encode(
        Envelope(
            protocol_version = DataLayer.PROTOCOL_VERSION,
            health_batch = HealthBatch(
                samples = batch.filterIsInstance<Item.Sample>().map { it.value },
                workouts = batch.filterIsInstance<Item.Training>().map { it.value },
            ),
        ),
    )

    private fun decodeAck(payload: ByteArray): Set<String>? = try {
        Envelope.ADAPTER.decode(payload).health_ack?.sync_ids?.toSet()
    } catch (e: Exception) {
        null // Malformed payload: ignore it, the batch will time out.
    }
}

/** [WatchTransport] over the Wearable Data Layer ([CapabilityClient] + [MessageClient]). */
class DataLayerTransport(context: Context) : WatchTransport {

    private val appContext = context.applicationContext
    private val capabilityClient: CapabilityClient get() = Wearable.getCapabilityClient(appContext)
    private val messageClient: MessageClient get() = Wearable.getMessageClient(appContext)

    override suspend fun reachableWatch(): String? = try {
        val nodes = capabilityClient
            .getCapability(DataLayer.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .await()
            .nodes
        (nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null // Wearable API unavailable (no Play services or no paired watch).
    }

    override suspend fun <T> withAckListener(onAck: (ByteArray) -> Unit, block: suspend () -> T): T {
        val client = messageClient
        val listener = MessageClient.OnMessageReceivedListener { event ->
            if (event.path == DataLayer.ACK_PATH) onAck(event.data)
        }
        client.addListener(listener).await()
        try {
            return block()
        } finally {
            withContext(NonCancellable) {
                runCatching { client.removeListener(listener).await() }
            }
        }
    }

    override suspend fun send(nodeId: String, path: String, payload: ByteArray) {
        messageClient.sendMessage(nodeId, path, payload).await()
    }
}
