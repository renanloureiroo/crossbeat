package dev.crossbeat.bridge

import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class WatermarkPolicyTest {

    private val now = Instant.parse("2026-11-27T10:00:00Z")
    private val wm = Instant.parse("2026-11-26T08:00:00Z")

    @Test
    fun firstRunLooksBackSevenDays() {
        assertEquals(Instant.parse("2026-11-20T10:00:00Z"), WatermarkPolicy.initial(now))
    }

    @Test
    fun readWindowStartsThirtySixHoursBeforeTheWatermark() {
        assertEquals(wm.minus(Duration.ofHours(36)), WatermarkPolicy.readFrom(wm))
    }

    @Test
    fun advancesToLatestEndWhenEverythingIsAcked() {
        val ends = listOf(Instant.parse("2026-11-27T06:30:00Z"), Instant.parse("2026-11-27T07:10:00Z"))
        val next = WatermarkPolicy.advance(wm, ends, setOf("a", "b"), setOf("a", "b"))
        assertEquals(Instant.parse("2026-11-27T07:10:00Z"), next)
    }

    @Test
    fun staysWhenAnyItemIsNotAcked() {
        val ends = listOf(Instant.parse("2026-11-27T07:10:00Z"))
        assertEquals(wm, WatermarkPolicy.advance(wm, ends, setOf("a", "b"), setOf("a")))
        assertEquals(wm, WatermarkPolicy.advance(wm, ends, setOf("a"), emptySet()))
    }

    @Test
    fun extraAcksDoNotMatter() {
        val ends = listOf(Instant.parse("2026-11-27T07:10:00Z"))
        val next = WatermarkPolicy.advance(wm, ends, setOf("a"), setOf("a", "zzz"))
        assertEquals(Instant.parse("2026-11-27T07:10:00Z"), next)
    }

    @Test
    fun neverMovesBackwards() {
        // Only re-read items (all before the watermark) were confirmed.
        val ends = listOf(wm.minus(Duration.ofHours(20)))
        assertEquals(wm, WatermarkPolicy.advance(wm, ends, setOf("a"), setOf("a")))
    }

    @Test
    fun activeCaloriesWindowStartsAtTheWatermarkTruncatedToTheHour() {
        val inTheHour = Instant.parse("2026-11-26T08:42:17.250Z")
        assertEquals(Instant.parse("2026-11-26T08:00:00Z"), WatermarkPolicy.readFromHour(inTheHour, ZoneOffset.UTC))
        // Already on the hour: no margin is subtracted.
        val onTheHour = Instant.parse("2026-11-26T08:00:00Z")
        assertEquals(onTheHour, WatermarkPolicy.readFromHour(onTheHour, ZoneOffset.UTC))
        assertEquals(onTheHour, WatermarkPolicy.readFromHour(onTheHour, ZoneId.of("America/Sao_Paulo")))
    }

    @Test
    fun activeCaloriesHourFollowsTheLocalClock() {
        // 08:42Z is 14:12 in India (UTC+05:30); the local hour started at 14:00 = 08:30Z.
        assertEquals(
            Instant.parse("2026-11-26T08:30:00Z"),
            WatermarkPolicy.readFromHour(Instant.parse("2026-11-26T08:42:00Z"), ZoneId.of("Asia/Kolkata")),
        )
    }

    @Test
    fun onlyClosedHoursAreKept() {
        fun hour(start: String, end: String) = ActiveCaloriesRecord(Instant.parse(start), Instant.parse(end), 10.0)
        val closed = hour("2026-11-27T08:00:00Z", "2026-11-27T09:00:00Z")
        val endsNow = hour("2026-11-27T09:00:00Z", "2026-11-27T10:00:00Z")
        val open = hour("2026-11-27T10:00:00Z", "2026-11-27T11:00:00Z")
        val empty = hour("2026-11-27T07:00:00Z", "2026-11-27T07:00:00Z")
        val inverted = hour("2026-11-27T07:00:00Z", "2026-11-27T06:00:00Z")

        assertEquals(
            listOf(closed, endsNow),
            WatermarkPolicy.closedHours(listOf(closed, endsNow, open, empty, inverted), now),
        )
        // One millisecond before the hour ends, it is still open.
        assertEquals(listOf(closed), WatermarkPolicy.closedHours(listOf(closed, endsNow), now.minusMillis(1)))
    }

    @Test
    fun persistedKeysOfExistingKindsDidNotChange() {
        // The DataStore keys are derived from HealthKind.key; renaming one would lose its watermark.
        assertEquals(
            mapOf(
                HealthKind.SLEEP to "sleep",
                HealthKind.SPO2 to "spo2",
                HealthKind.WORKOUT to "workout",
                HealthKind.ACTIVE_CALORIES to "activeCalories",
            ),
            HealthKind.entries.associateWith { it.key },
        )
    }

    @Test
    fun staysWhenNothingWasRead() {
        assertEquals(wm, WatermarkPolicy.advance(wm, emptyList(), emptySet(), emptySet()))
    }
}
