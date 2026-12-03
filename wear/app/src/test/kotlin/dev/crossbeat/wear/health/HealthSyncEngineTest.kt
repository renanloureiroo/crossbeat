package dev.crossbeat.wear.health

import dev.crossbeat.protocol.v1.HealthAck
import dev.crossbeat.protocol.v1.Workout
import dev.crossbeat.protocol.v1.WorkoutType
import dev.crossbeat.protocol.v1.Source
import dev.crossbeat.wear.channel.ChannelState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HealthSyncEngineTest {
    private val base = 1_800_000_000_000L
    private val queue = InMemoryHealthQueue()
    private val channel = FakeChannel()

    private fun TestScope.engine(scope: CoroutineScope = backgroundScope) = HealthSyncEngine(
        queue = queue,
        channel = channel,
        scope = scope,
        clock = { base + testScheduler.currentTime },
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun fill(n: Int) {
        queue.upsert((0 until n).map { QueueItem.of(sample(it, base), base + it) })
    }

    @Test
    fun sendsBatchesOfAtMost50UntilEmpty() = runTest {
        fill(120)
        val result = engine().drain()

        assertEquals(listOf(50, 50, 20), channel.sent.map { it.health_batch!!.samples.size })
        assertEquals(HealthSyncEngine.StopReason.EMPTY, result.stopReason)
        assertEquals(120, result.itemsAcked)
        assertEquals(0, queue.count())
        assertNotNull(queue.lastAckEpochMs())
    }

    @Test
    fun sendsOldestFirst() = runTest {
        fill(60)
        engine().drain()
        val first = channel.sent.first().health_batch!!.samples.map { it.sync_id }
        assertEquals((0 until 50).map { sample(it, base).sync_id }, first)
    }

    @Test
    fun removesOnlyAcknowledgedIds() = runTest {
        fill(10)
        val keep = setOf(sample(3, base).sync_id, sample(7, base).sync_id)
        channel.responder = { env ->
            HealthAck(sync_ids = env.health_batch!!.samples.map { it.sync_id }.filterNot { it in keep } + "hs:9:unknown")
        }
        engine().drain()
        assertEquals(keep, queue.ids())
    }

    @Test
    fun ackTimeoutLeavesItemsQueued() = runTest {
        fill(5)
        channel.responder = { null }
        val result = engine().drain()

        assertEquals(HealthSyncEngine.StopReason.NO_ACK, result.stopReason)
        assertEquals(1, channel.sent.size)
        assertEquals(5, queue.count())
        assertNull(queue.lastAckEpochMs())
        assertTrue(testScheduler.currentTime >= 30_000)
    }

    @Test
    fun staleAckForOtherIdsIsIgnored() = runTest {
        fill(3)
        channel.responder = { HealthAck(sync_ids = listOf("hs:2:0:0")) }
        val result = engine().drain()
        assertEquals(HealthSyncEngine.StopReason.NO_ACK, result.stopReason)
        assertEquals(3, queue.count())
    }

    @Test
    fun doesNothingWhenChannelNotReady() = runTest {
        fill(5)
        channel.state.value = ChannelState.Unavailable
        assertEquals(HealthSyncEngine.StopReason.NOT_READY, engine().drain().stopReason)

        channel.state.value = ChannelState.Ready("iPhone", "1.0", emptySet()) // no CAPABILITY_HEALTH
        assertEquals(HealthSyncEngine.StopReason.NOT_READY, engine().drain().stopReason)
        assertTrue(channel.sent.isEmpty())
        assertEquals(5, queue.count())
    }

    @Test
    fun stopsWhenChannelDropsMidway() = runTest {
        fill(120)
        channel.responder = { env ->
            channel.state.value = ChannelState.Unavailable
            HealthAck(sync_ids = env.health_batch!!.samples.map { it.sync_id })
        }
        val result = engine().drain()
        assertEquals(HealthSyncEngine.StopReason.NOT_READY, result.stopReason)
        assertEquals(1, channel.sent.size)
        assertEquals(70, queue.count())
    }

    @Test
    fun sendFailureKeepsItems() = runTest {
        fill(4)
        channel.sendResult = false
        assertEquals(HealthSyncEngine.StopReason.SEND_FAILED, engine().drain().stopReason)
        assertEquals(4, queue.count())
    }

    @Test
    fun itemReplacedWhileInFlightIsNotRemovedByOldAck() = runTest {
        val s = sample(0, base)
        queue.upsert(listOf(QueueItem.of(s, base)))
        channel.responder = { env ->
            if (channel.sent.size == 1) {
                // A newer version arrives (e.g. from the bridge) before the ack of version 1.
                queue.upsert(listOf(QueueItem.of(s.copy(sync_version = 2), base + 1)))
                assertEquals(2L, queue.get(s.sync_id)?.syncVersion)
            }
            HealthAck(sync_ids = listOf(s.sync_id))
        }
        engine().drain()
        // The old ack did not remove version 2, so it went out in a second batch.
        assertEquals(listOf(1, 2), channel.sent.map { it.health_batch!!.samples.single().sync_version })
        assertEquals(0, queue.count())
    }

    @Test
    fun sendsWorkoutsToo() = runTest {
        val w = Workout(
            sync_id = "sh:w:1000", sync_version = 1, type = WorkoutType.WORKOUT_TYPE_RUNNING,
            start_epoch_ms = base - 3_600_000, end_epoch_ms = base, active_calories_kcal = 300.0,
            distance_m = 5000.0, source = Source.SOURCE_SAMSUNG_HEALTH,
        )
        queue.upsert(listOf(QueueItem.of(w, base)))
        engine().drain()
        assertEquals(listOf(w), channel.sent.single().health_batch!!.workouts)
        assertEquals(0, queue.count())
    }

    @Test
    fun prunesItemsOlderThan30Days() = runTest {
        queue.upsert(listOf(QueueItem.of(sample(0, base - 31.days.inWholeMilliseconds), base)))
        fill(1)
        engine().drain()
        assertEquals(1, channel.sent.single().health_batch!!.samples.size)
    }

    @Test
    fun startSendsWhenChannelBecomesReady() = runTest {
        channel.state.value = ChannelState.Handshaking
        fill(3)
        engine().start()
        runCurrent()
        assertTrue(channel.sent.isEmpty())

        channel.state.value = READY_WITH_HEALTH
        runCurrent()
        assertEquals(1, channel.sent.size)
        assertEquals(0, queue.count())
    }

    @Test
    fun newItemsAreSentAfterTheGatheringDelay() = runTest {
        val e = engine()
        e.start()
        runCurrent() // initial Ready trigger with an empty queue
        fill(2)
        e.notifyNewItems()
        advanceTimeBy(59.seconds)
        runCurrent()
        assertTrue(channel.sent.isEmpty())
        e.notifyNewItems()
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(1, channel.sent.size)
    }

    @Test
    fun retriesEvery15MinutesWhileQueueNotEmpty() = runTest {
        channel.responder = { null }
        fill(2)
        val e = engine()
        e.start()
        runCurrent()
        advanceTimeBy(31.seconds) // first attempt times out
        assertEquals(1, channel.sent.size)

        channel.responder = { env -> HealthAck(sync_ids = env.health_batch!!.samples.map { it.sync_id }) }
        advanceTimeBy(15.minutes)
        runCurrent()
        assertEquals(2, channel.sent.size)
        assertEquals(0, queue.count())
    }
}
