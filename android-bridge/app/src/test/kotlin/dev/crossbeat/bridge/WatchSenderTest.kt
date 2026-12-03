package dev.crossbeat.bridge

import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.Workout
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchSenderTest {

    private fun samples(n: Int, prefix: String = "s") = (0 until n).map { HealthSample(sync_id = "$prefix$it") }
    private fun workouts(n: Int) = (0 until n).map { Workout(sync_id = "w$it") }

    @Test
    fun splitsIntoBatchesOfFiftyAndCollectsAllAcks() = runTest {
        val transport = FakeTransport()
        val result = WatchSender(transport).send(samples(110), workouts(10))

        assertEquals(listOf(50, 50, 20), transport.sent.map { (_, _, env) ->
            env.health_batch!!.samples.size + env.health_batch!!.workouts.size
        })
        transport.sent.forEach { (node, path, env) ->
            assertEquals("watch-1", node)
            assertEquals("/crossbeat/v1/health/batch", path)
            assertEquals(1, env.protocol_version)
        }
        // Workouts go in the last batch together with the remaining samples.
        assertEquals(10, transport.sent.last().third.health_batch!!.workouts.size)
        assertEquals(120, result.sentIds.size)
        assertEquals(result.sentIds, result.ackedIds)
        assertNull(result.failure)
        assertTrue(result.allAcked)
    }

    @Test
    fun emptyInputSendsNothing() = runTest {
        val transport = FakeTransport()
        val result = WatchSender(transport).send(emptyList(), emptyList())
        assertTrue(transport.sent.isEmpty())
        assertTrue(result.allAcked)
    }

    @Test
    fun noReachableWatch() = runTest {
        val transport = FakeTransport(node = null)
        val result = WatchSender(transport).send(samples(3), emptyList())
        assertEquals(SendResult.Failure.WATCH_UNREACHABLE, result.failure)
        assertTrue(transport.sent.isEmpty())
        assertFalse(result.allAcked)
    }

    @Test
    fun silentWatchTimesOutAfterThirtySecondsAndStops() = runTest {
        val transport = FakeTransport(responder = { null })
        val result = WatchSender(transport).send(samples(120), emptyList())

        assertEquals(SendResult.Failure.ACK_TIMEOUT, result.failure)
        assertEquals(1, transport.sent.size)
        assertEquals(50, result.sentIds.size)
        assertTrue(result.ackedIds.isEmpty())
        assertEquals(30.seconds.inWholeMilliseconds, currentTime)
    }

    @Test
    fun partialAckIsNotAllAcked() = runTest {
        val transport = FakeTransport(responder = { env -> env.health_batch!!.samples.take(2).map { it.sync_id } })
        val result = WatchSender(transport).send(samples(5), emptyList())

        assertNull(result.failure)
        assertEquals(setOf("s0", "s1"), result.ackedIds)
        assertFalse(result.allAcked)
    }

    @Test
    fun unrelatedAndMalformedAcksAreIgnored() = runTest {
        lateinit var transport: FakeTransport
        transport = FakeTransport(responder = { env ->
            transport.deliverAck(byteArrayOf(0x7f, 0x7f, 0x7f)) // garbage
            listOf("someone-else") + env.health_batch!!.samples.map { it.sync_id }
        })
        val result = WatchSender(transport).send(samples(2), emptyList())
        assertTrue(result.allAcked)
        assertEquals(setOf("s0", "s1"), result.ackedIds) // "someone-else" was not sent
    }

    @Test
    fun ackWithoutAnyIdOfTheBatchDoesNotAnswerIt() = runTest {
        val transport = FakeTransport(responder = { listOf("stale") })
        val result = WatchSender(transport).send(samples(2), emptyList())
        assertEquals(SendResult.Failure.ACK_TIMEOUT, result.failure)
    }

    @Test
    fun sendErrorStopsTheSession() = runTest {
        val transport = object : WatchTransport by FakeTransport() {
            override suspend fun send(nodeId: String, path: String, payload: ByteArray) {
                throw RuntimeException("not connected")
            }
        }
        val result = WatchSender(transport).send(samples(2), emptyList())
        assertEquals(SendResult.Failure.SEND_FAILED, result.failure)
        assertTrue(result.sentIds.isEmpty())
    }
}
