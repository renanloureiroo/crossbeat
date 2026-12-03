package dev.crossbeat.bridge

import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.SleepStageType
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutActivity
import dev.crossbeat.bridge.model.WorkoutRecord
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {

    private val now = Instant.parse("2026-11-27T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private val night = listOf(
        SleepStageRecord(Instant.parse("2026-11-26T23:10:00Z"), Instant.parse("2026-11-27T01:00:00Z"), SleepStageType.LIGHT, null),
        SleepStageRecord(Instant.parse("2026-11-27T01:00:00Z"), Instant.parse("2026-11-27T06:30:00Z"), SleepStageType.DEEP, null),
    )

    private fun engine(source: FakeSource, transport: FakeTransport, state: InMemoryState) =
        SyncEngine(source, WatchSender(transport), state, clock, zone = { ZoneOffset.UTC })

    private fun hour(start: String, kcal: Double): ActiveCaloriesRecord {
        val s = Instant.parse(start)
        return ActiveCaloriesRecord(s, s.plus(Duration.ofHours(1)), kcal)
    }

    @Test
    fun firstRunReadsSevenDaysPlusMarginAndAdvancesWhenAcked() = runTest {
        val source = FakeSource(sleep = night)
        val state = InMemoryState()
        val result = engine(source, FakeTransport(), state).run()

        assertEquals(SyncStatus.OK, result[HealthKind.SLEEP])
        val (_, from, to) = source.reads.first { it.first == HealthKind.SLEEP }
        assertEquals(now.minus(Duration.ofDays(7)).minus(Duration.ofHours(36)), from)
        assertEquals(now, to)
        assertEquals(Instant.parse("2026-11-27T06:30:00Z"), state.watermarks[HealthKind.SLEEP])
        assertEquals(LastRun(now, SyncStatus.OK, 2, 2), state.lastRuns[HealthKind.SLEEP])
        // Nothing to send for the other kinds, but their first-run watermark is anchored.
        assertEquals(SyncStatus.NOTHING_NEW, result[HealthKind.SPO2])
        assertEquals(now.minus(Duration.ofDays(7)), state.watermarks[HealthKind.SPO2])
    }

    @Test
    fun laterRunReadsFromWatermarkMinusThirtySixHours() = runTest {
        val source = FakeSource()
        val state = InMemoryState().apply { watermarks[HealthKind.WORKOUT] = Instant.parse("2026-11-26T12:00:00Z") }
        engine(source, FakeTransport(), state).run()
        val (_, from, _) = source.reads.first { it.first == HealthKind.WORKOUT }
        assertEquals(Instant.parse("2026-11-25T00:00:00Z"), from)
    }

    @Test
    fun watchUnreachableKeepsTheWatermark() = runTest {
        val wm = Instant.parse("2026-11-26T08:00:00Z")
        val state = InMemoryState().apply { watermarks[HealthKind.SLEEP] = wm }
        val result = engine(FakeSource(sleep = night), FakeTransport(node = null), state).run()

        assertEquals(SyncStatus.WATCH_UNREACHABLE, result[HealthKind.SLEEP])
        assertEquals(wm, state.watermarks[HealthKind.SLEEP])
        assertEquals(2, state.lastRuns[HealthKind.SLEEP]!!.readCount)
        assertEquals(0, state.lastRuns[HealthKind.SLEEP]!!.ackedCount)
    }

    @Test
    fun partialAckKeepsTheWatermark() = runTest {
        val transport = FakeTransport(responder = { env -> listOf(env.health_batch!!.samples.first().sync_id) })
        val state = InMemoryState()
        val result = engine(FakeSource(sleep = night), transport, state).run()

        assertEquals(SyncStatus.PARTIAL_ACK, result[HealthKind.SLEEP])
        assertNull(state.watermarks[HealthKind.SLEEP])
    }

    @Test
    fun sdkMissingMarksEveryKindWithoutReading() = runTest {
        val source = FakeSource(status = SdkStatus.SDK_MISSING, sleep = night)
        val state = InMemoryState()
        val result = engine(source, FakeTransport(), state).run()

        assertEquals(HealthKind.entries.associateWith { SyncStatus.SDK_UNAVAILABLE }, result)
        assertEquals(emptyList<Any>(), source.reads)
    }

    @Test
    fun kindsAreIndependent() = runTest {
        val source = FakeSource(
            granted = setOf(HealthKind.SLEEP, HealthKind.WORKOUT),
            sleep = night,
            spo2 = listOf(Spo2Record(now.minusSeconds(60), 97.0, null)),
            workouts = listOf(
                WorkoutRecord(now.minusSeconds(3600), now.minusSeconds(1800), WorkoutActivity.RUNNING, 300.0, 5000.0, null),
            ),
            failOn = HealthKind.WORKOUT,
        )
        val state = InMemoryState()
        val result = engine(source, FakeTransport(), state).run()

        assertEquals(SyncStatus.OK, result[HealthKind.SLEEP])
        assertEquals(SyncStatus.NO_PERMISSION, result[HealthKind.SPO2])
        assertEquals(SyncStatus.READ_FAILED, result[HealthKind.WORKOUT])
        assertNull(state.watermarks[HealthKind.WORKOUT])
    }

    @Test
    fun duplicateSyncIdsAreSentOnceWithTheNewestVersion() = runTest {
        val start = Instant.parse("2026-11-27T01:00:00Z")
        val end = Instant.parse("2026-11-27T02:00:00Z")
        val source = FakeSource(
            sleep = listOf(
                SleepStageRecord(start, end, SleepStageType.DEEP, Instant.ofEpochSecond(100)),
                SleepStageRecord(start, end, SleepStageType.DEEP, Instant.ofEpochSecond(200)),
            ),
        )
        val transport = FakeTransport()
        engine(source, transport, InMemoryState()).run()

        val sentSamples = transport.sent.flatMap { it.third.health_batch!!.samples }
        assertEquals(1, sentSamples.size)
        assertEquals(200, sentSamples.single().sync_version)
    }

    @Test
    fun activeCaloriesFirstRunReadsSevenDaysFromTheHourWithoutMargin() = runTest {
        val clockAt = Clock.fixed(Instant.parse("2026-11-27T10:20:00Z"), ZoneOffset.UTC)
        val source = FakeSource()
        val state = InMemoryState()
        SyncEngine(source, WatchSender(FakeTransport()), state, clockAt, zone = { ZoneOffset.UTC }).run()

        val (_, from, to) = source.reads.single { it.first == HealthKind.ACTIVE_CALORIES }
        assertEquals(Instant.parse("2026-11-20T10:00:00Z"), from)
        assertEquals(Instant.parse("2026-11-27T10:20:00Z"), to)
        assertEquals(SyncStatus.NOTHING_NEW, state.lastRuns[HealthKind.ACTIVE_CALORIES]!!.status)
    }

    @Test
    fun activeCaloriesLaterRunReadsFromTheWatermarkHourWithoutTheThirtySixHours() = runTest {
        val source = FakeSource()
        val state = InMemoryState().apply {
            watermarks[HealthKind.ACTIVE_CALORIES] = Instant.parse("2026-11-27T07:00:00Z")
        }
        engine(source, FakeTransport(), state).run()

        val (_, from, _) = source.reads.single { it.first == HealthKind.ACTIVE_CALORIES }
        assertEquals(Instant.parse("2026-11-27T07:00:00Z"), from)
    }

    @Test
    fun activeCaloriesSendOnlyClosedHoursWithEnergyAndAdvanceToTheLastOne() = runTest {
        val source = FakeSource(
            activeCalories = listOf(
                hour("2026-11-27T06:00:00Z", 12.0),
                hour("2026-11-27T07:00:00Z", 0.0),
                hour("2026-11-27T08:00:00Z", 140.5),
                hour("2026-11-27T09:00:00Z", 0.0), // closed (ends at `now`), but nothing to send
                hour("2026-11-27T10:00:00Z", 33.0), // still open
            ),
        )
        val transport = FakeTransport()
        val state = InMemoryState().apply {
            watermarks[HealthKind.ACTIVE_CALORIES] = Instant.parse("2026-11-27T06:00:00Z")
        }
        val result = engine(source, transport, state).run()

        assertEquals(SyncStatus.OK, result[HealthKind.ACTIVE_CALORIES])
        val sent = transport.sent.flatMap { it.third.health_batch!!.samples }
        assertEquals(
            listOf("sh:3:1795759200000:1795762800000", "sh:3:1795766400000:1795770000000"),
            sent.map { it.sync_id },
        )
        assertTrue(sent.all { it.sync_version == 1 })
        // End of the last acked hour (08:00-09:00); the empty 09:00-10:00 hour is read again.
        assertEquals(Instant.parse("2026-11-27T09:00:00Z"), state.watermarks[HealthKind.ACTIVE_CALORIES])
        assertEquals(LastRun(now, SyncStatus.OK, 2, 2), state.lastRuns[HealthKind.ACTIVE_CALORIES])
    }

    @Test
    fun activeCaloriesWithOnlyOpenOrEmptyHoursSendNothing() = runTest {
        val wm = Instant.parse("2026-11-27T09:00:00Z")
        val source = FakeSource(
            activeCalories = listOf(hour("2026-11-27T09:00:00Z", 0.0), hour("2026-11-27T10:00:00Z", 50.0)),
        )
        val transport = FakeTransport()
        val state = InMemoryState().apply { watermarks[HealthKind.ACTIVE_CALORIES] = wm }
        val result = engine(source, transport, state).run()

        assertEquals(SyncStatus.NOTHING_NEW, result[HealthKind.ACTIVE_CALORIES])
        assertEquals(emptyList<Any>(), transport.sent)
        assertEquals(wm, state.watermarks[HealthKind.ACTIVE_CALORIES])
    }

    @Test
    fun activeCaloriesKeepTheWatermarkUntilTheWatchConfirms() = runTest {
        val wm = Instant.parse("2026-11-27T06:00:00Z")
        val source = FakeSource(activeCalories = listOf(hour("2026-11-27T08:00:00Z", 140.5)))
        val state = InMemoryState().apply { watermarks[HealthKind.ACTIVE_CALORIES] = wm }

        val result = engine(source, FakeTransport(node = null), state).run()
        assertEquals(SyncStatus.WATCH_UNREACHABLE, result[HealthKind.ACTIVE_CALORIES])
        assertEquals(wm, state.watermarks[HealthKind.ACTIVE_CALORIES])

        // Next run: same window, same sync_id, and now the watermark moves.
        val transport = FakeTransport()
        engine(source, transport, state).run()
        assertEquals(Instant.parse("2026-11-27T06:00:00Z"), source.reads.last { it.first == HealthKind.ACTIVE_CALORIES }.second)
        assertEquals("sh:3:1795766400000:1795770000000", transport.sent.single().third.health_batch!!.samples.single().sync_id)
        assertEquals(Instant.parse("2026-11-27T09:00:00Z"), state.watermarks[HealthKind.ACTIVE_CALORIES])
    }

    @Test
    fun activeCaloriesWithoutPermissionAreNotRead() = runTest {
        val source = FakeSource(
            granted = setOf(HealthKind.SLEEP),
            activeCalories = listOf(hour("2026-11-27T08:00:00Z", 140.5)),
        )
        val result = engine(source, FakeTransport(), InMemoryState()).run()

        assertEquals(SyncStatus.NO_PERMISSION, result[HealthKind.ACTIVE_CALORIES])
        assertTrue(source.reads.none { it.first == HealthKind.ACTIVE_CALORIES })
    }
}
