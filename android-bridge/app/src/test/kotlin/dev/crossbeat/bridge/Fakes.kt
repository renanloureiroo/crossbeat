package dev.crossbeat.bridge

import android.app.Activity
import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutRecord
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.HealthAck
import java.time.Instant

/**
 * In-memory watch. [responder] decides the reply to each batch envelope: return the acked ids,
 * or null to stay silent (the sender then times out).
 */
class FakeTransport(
    var node: String? = "watch-1",
    var responder: (Envelope) -> List<String>? = { env ->
        env.health_batch!!.samples.map { it.sync_id } + env.health_batch!!.workouts.map { it.sync_id }
    },
) : WatchTransport {
    val sent = mutableListOf<Triple<String, String, Envelope>>()
    private var listener: ((ByteArray) -> Unit)? = null

    override suspend fun reachableWatch(): String? = node

    override suspend fun <T> withAckListener(onAck: (ByteArray) -> Unit, block: suspend () -> T): T {
        listener = onAck
        try {
            return block()
        } finally {
            listener = null
        }
    }

    override suspend fun send(nodeId: String, path: String, payload: ByteArray) {
        val envelope = Envelope.ADAPTER.decode(payload)
        sent += Triple(nodeId, path, envelope)
        responder(envelope)?.let { ids ->
            deliverAck(Envelope.ADAPTER.encode(Envelope(protocol_version = 1, health_ack = HealthAck(sync_ids = ids))))
        }
    }

    fun deliverAck(payload: ByteArray) {
        listener?.invoke(payload)
    }
}

class FakeSource(
    var status: SdkStatus = SdkStatus.AVAILABLE,
    var granted: Set<HealthKind> = HealthKind.entries.toSet(),
    var sleep: List<SleepStageRecord> = emptyList(),
    var spo2: List<Spo2Record> = emptyList(),
    var workouts: List<WorkoutRecord> = emptyList(),
    var activeCalories: List<ActiveCaloriesRecord> = emptyList(),
    var failOn: HealthKind? = null,
) : SamsungHealthSource {
    val reads = mutableListOf<Triple<HealthKind, Instant, Instant>>()

    override suspend fun status(): SdkStatus = status
    override suspend fun grantedKinds(): Set<HealthKind> = granted
    override suspend fun requestPermissions(activity: Activity): Set<HealthKind> = granted

    override suspend fun readSleep(from: Instant, to: Instant) = read(HealthKind.SLEEP, from, to, sleep)
    override suspend fun readSpo2(from: Instant, to: Instant) = read(HealthKind.SPO2, from, to, spo2)
    override suspend fun readWorkouts(from: Instant, to: Instant) = read(HealthKind.WORKOUT, from, to, workouts)
    override suspend fun readActiveCalories(from: Instant, to: Instant) =
        read(HealthKind.ACTIVE_CALORIES, from, to, activeCalories)

    private fun <T> read(kind: HealthKind, from: Instant, to: Instant, items: List<T>): List<T> {
        reads += Triple(kind, from, to)
        if (failOn == kind) throw IllegalStateException("read failed")
        return items
    }
}

class InMemoryState : BridgeStateStore {
    val watermarks = mutableMapOf<HealthKind, Instant>()
    val lastRuns = mutableMapOf<HealthKind, LastRun>()

    override suspend fun watermark(kind: HealthKind): Instant? = watermarks[kind]
    override suspend fun setWatermark(kind: HealthKind, value: Instant) {
        watermarks[kind] = value
    }
    override suspend fun setLastRun(kind: HealthKind, run: LastRun) {
        lastRuns[kind] = run
    }
}
