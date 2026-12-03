package dev.crossbeat.wear.health

import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.HealthAck
import java.util.concurrent.TimeUnit

/**
 * Receives `HealthBatch` from android-bridge over the Data Layer (spec 004, T007), stores it in the
 * health queue and replies with a `HealthAck` of the stored ids (docs/protocolo.md, "Data Layer").
 */
class BridgeListenerService : WearableListenerService() {

    // Runs on a background thread, so blocking SQLite and Tasks.await are fine here.
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != BridgeBatchHandler.PATH_BATCH) return
        val reply = try {
            BridgeBatchHandler.handle(
                payload = event.data,
                nowMs = System.currentTimeMillis(),
                enqueue = { items -> HealthModule.enqueue(this, items) },
                markReceived = { HealthModule.queue(this).setLastBridgeBatchEpochMs(it) },
            )
        } catch (e: Exception) {
            logW("bridge health batch not stored: ${e.javaClass.simpleName}")
            null
        } ?: return

        try {
            Tasks.await(
                Wearable.getMessageClient(this)
                    .sendMessage(event.sourceNodeId, BridgeBatchHandler.PATH_ACK, reply.ack.encode()),
                ACK_SEND_TIMEOUT_S,
                TimeUnit.SECONDS,
            )
            logI("bridge health batch acknowledged: ${reply.storedCount}")
        } catch (e: Exception) {
            // The bridge resends what it did not see acknowledged; the upsert makes that a no-op.
            logW("bridge health ack not sent: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val ACK_SEND_TIMEOUT_S = 10L
    }
}

/** Data Layer batch handling without Play Services types, so it can be unit tested. */
object BridgeBatchHandler {
    const val PATH_BATCH = "/crossbeat/v1/health/batch"
    const val PATH_ACK = "/crossbeat/v1/health/ack"
    private const val PROTOCOL_VERSION = 1

    class Reply(val ack: Envelope, val storedCount: Int)

    /**
     * Decodes [payload], stores its samples and workouts through [enqueue] (which returns the
     * stored ids) and builds the ack. Returns null when the payload is not a readable
     * `HealthBatch` envelope. Storage errors propagate, so nothing is acknowledged.
     */
    fun handle(
        payload: ByteArray,
        nowMs: Long,
        enqueue: (List<QueueItem>) -> List<String>,
        markReceived: (Long) -> Unit,
    ): Reply? {
        val envelope = try {
            Envelope.ADAPTER.decode(payload)
        } catch (e: Exception) {
            logW("bridge message is not a valid envelope")
            return null
        }
        val batch = envelope.health_batch ?: run {
            logW("bridge message without health batch")
            return null
        }
        val items = QueueItem.ofBatch(batch, nowMs)
        val skipped = batch.samples.size + batch.workouts.size - items.size
        if (skipped > 0) logW("bridge health batch: $skipped invalid items skipped")
        val stored = if (items.isEmpty()) emptyList() else enqueue(items)
        markReceived(nowMs)
        return Reply(
            ack = Envelope(protocol_version = PROTOCOL_VERSION, health_ack = HealthAck(sync_ids = stored)),
            storedCount = stored.size,
        )
    }
}
