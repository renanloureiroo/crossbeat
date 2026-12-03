package dev.crossbeat.wear.health

import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.FindDevice
import dev.crossbeat.protocol.v1.HealthBatch
import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.Source
import dev.crossbeat.protocol.v1.Workout
import dev.crossbeat.protocol.v1.WorkoutType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeBatchHandlerTest {
    private val now = 1_800_000_000_000L
    private val queue = InMemoryHealthQueue()

    private fun handle(bytes: ByteArray) = BridgeBatchHandler.handle(
        payload = bytes,
        nowMs = now,
        enqueue = { queue.upsert(it) },
        markReceived = { queue.setLastBridgeBatchEpochMs(it) },
    )

    @Test
    fun storesSamplesAndWorkoutsAndAcksTheStoredIds() {
        val sleep = sample(0, now, type = HealthType.HEALTH_TYPE_SLEEP_STAGE).copy(
            sync_id = "sh:6:1:2", source = Source.SOURCE_SAMSUNG_HEALTH,
        )
        val workout = Workout(
            sync_id = "sh:w:1000", sync_version = 1, type = WorkoutType.WORKOUT_TYPE_WALKING,
            start_epoch_ms = 1000, end_epoch_ms = 2000, source = Source.SOURCE_SAMSUNG_HEALTH,
        )
        val bytes = Envelope(protocol_version = 1, health_batch = HealthBatch(listOf(sleep), listOf(workout))).encode()

        val reply = handle(bytes)

        assertNotNull(reply)
        assertEquals(1, reply!!.ack.protocol_version)
        assertEquals(listOf("sh:6:1:2", "sh:w:1000"), reply.ack.health_ack!!.sync_ids)
        assertEquals(setOf("sh:6:1:2", "sh:w:1000"), queue.ids())
        assertEquals(now, queue.lastBridgeBatchEpochMs())
        // The reply round-trips as an Envelope.
        assertEquals(reply.ack, Envelope.ADAPTER.decode(reply.ack.encode()))
    }

    @Test
    fun resendWithSameVersionIsAckedWithoutReplacing() {
        val s = sample(0, now).copy(sync_id = "sh:2:1:2", sync_version = 5)
        handle(Envelope(health_batch = HealthBatch(samples = listOf(s))).encode())
        val older = s.copy(sync_version = 4, value_ = 1.0)
        val reply = handle(Envelope(health_batch = HealthBatch(samples = listOf(older))).encode())
        assertEquals(listOf("sh:2:1:2"), reply!!.ack.health_ack!!.sync_ids)
        assertEquals(5L, queue.get("sh:2:1:2")!!.syncVersion)
    }

    @Test
    fun skipsInvalidItems() {
        val good = sample(0, now)
        val noId = sample(1, now).copy(sync_id = "")
        val backwards = sample(2, now).copy(start_epoch_ms = now, end_epoch_ms = now - 1)
        val reply = handle(Envelope(health_batch = HealthBatch(samples = listOf(good, noId, backwards))).encode())
        assertEquals(listOf(good.sync_id), reply!!.ack.health_ack!!.sync_ids)
    }

    @Test
    fun ignoresGarbageAndOtherMessages() {
        assertNull(handle(byteArrayOf(0x0a, 0x7f, 0x01)))
        assertNull(handle(Envelope(find_device = FindDevice(ring = true)).encode()))
        assertEquals(0, queue.count())
        assertNull(queue.lastBridgeBatchEpochMs())
    }

    @Test
    fun largeUnsignedVersionsCompareAsUnsigned() {
        val v1 = sample(0, now).copy(sync_id = "sh:2:9:9", sync_version = Int.MAX_VALUE)
        val v2 = v1.copy(sync_version = (Int.MAX_VALUE.toLong() + 10).toInt()) // > 2^31 as uint32
        handle(Envelope(health_batch = HealthBatch(samples = listOf(v1))).encode())
        handle(Envelope(health_batch = HealthBatch(samples = listOf(v2))).encode())
        assertEquals(Int.MAX_VALUE.toLong() + 10, queue.get("sh:2:9:9")!!.syncVersion)
    }
}
