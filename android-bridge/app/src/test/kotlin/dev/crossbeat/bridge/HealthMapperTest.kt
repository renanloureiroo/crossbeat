package dev.crossbeat.bridge

import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.SleepStageType
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutActivity
import dev.crossbeat.bridge.model.WorkoutRecord
import dev.crossbeat.bridge.samsung.SamsungNames
import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.SleepStage
import dev.crossbeat.protocol.v1.Source
import dev.crossbeat.protocol.v1.WorkoutType
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthMapperTest {

    private val start = Instant.ofEpochMilli(1_764_201_600_000)
    private val end = Instant.ofEpochMilli(1_764_203_400_000)

    @Test
    fun sleepStageMatchesTestVector() {
        // Same values as the HealthSample "sh:6:..." in protocol/testvectors/vectors.json.
        val sample = HealthMapper.toSample(
            SleepStageRecord(start, end, SleepStageType.DEEP, updatedAt = Instant.ofEpochSecond(2)),
        )
        assertEquals("sh:6:1764201600000:1764203400000", sample.sync_id)
        assertEquals(2, sample.sync_version)
        assertEquals(HealthType.HEALTH_TYPE_SLEEP_STAGE, sample.type)
        assertEquals(1_764_201_600_000, sample.start_epoch_ms)
        assertEquals(1_764_203_400_000, sample.end_epoch_ms)
        assertEquals(3.0, sample.value_, 0.0)
        assertEquals("", sample.unit)
        assertEquals(Source.SOURCE_SAMSUNG_HEALTH, sample.source)
    }

    @Test
    fun everySleepStageMapsToItsProtocolNumber() {
        assertEquals(SleepStage.SLEEP_STAGE_AWAKE, HealthMapper.sleepStage(SleepStageType.AWAKE))
        assertEquals(SleepStage.SLEEP_STAGE_LIGHT, HealthMapper.sleepStage(SleepStageType.LIGHT))
        assertEquals(SleepStage.SLEEP_STAGE_DEEP, HealthMapper.sleepStage(SleepStageType.DEEP))
        assertEquals(SleepStage.SLEEP_STAGE_REM, HealthMapper.sleepStage(SleepStageType.REM))
    }

    @Test
    fun spo2IsAFractionWithAPointInterval() {
        val time = Instant.ofEpochMilli(1_764_230_400_000)
        val sample = HealthMapper.toSample(Spo2Record(time, percent = 97.0, updatedAt = null))
        assertEquals("sh:7:1764230400000:1764230400000", sample.sync_id)
        assertEquals(HealthType.HEALTH_TYPE_SPO2, sample.type)
        assertEquals(0.97, sample.value_, 1e-9)
        assertEquals(sample.start_epoch_ms, sample.end_epoch_ms)
        assertEquals(1, sample.sync_version)
        assertEquals(Source.SOURCE_SAMSUNG_HEALTH, sample.source)
    }

    @Test
    fun spo2OutOfRangeIsClamped() {
        val time = Instant.ofEpochMilli(0)
        assertEquals(1.0, HealthMapper.toSample(Spo2Record(time, 104.0, null)).value_, 0.0)
        assertEquals(0.0, HealthMapper.toSample(Spo2Record(time, -3.0, null)).value_, 0.0)
    }

    @Test
    fun workoutMatchesTestVector() {
        val workout = HealthMapper.toWorkout(
            WorkoutRecord(
                start = Instant.ofEpochMilli(1_764_150_000_000),
                end = Instant.ofEpochMilli(1_764_151_800_000),
                type = WorkoutActivity.RUNNING,
                kcal = 312.5,
                distanceM = 5012.25,
                updatedAt = null,
            ),
        )
        assertEquals("sh:w:1764150000000", workout.sync_id)
        assertEquals(1, workout.sync_version)
        assertEquals(WorkoutType.WORKOUT_TYPE_RUNNING, workout.type)
        assertEquals(1_764_150_000_000, workout.start_epoch_ms)
        assertEquals(1_764_151_800_000, workout.end_epoch_ms)
        assertEquals(312.5, workout.active_calories_kcal, 0.0)
        assertEquals(5012.25, workout.distance_m, 0.0)
        assertEquals(Source.SOURCE_SAMSUNG_HEALTH, workout.source)
    }

    @Test
    fun activeCaloriesOfAClosedHour() {
        val hourStart = Instant.parse("2026-11-27T08:00:00Z")
        val hourEnd = Instant.parse("2026-11-27T09:00:00Z")
        val sample = HealthMapper.toSampleOrNull(ActiveCaloriesRecord(hourStart, hourEnd, kcal = 86.5))!!

        assertEquals("sh:3:${hourStart.toEpochMilli()}:${hourEnd.toEpochMilli()}", sample.sync_id)
        assertEquals(1, sample.sync_version)
        assertEquals(HealthType.HEALTH_TYPE_ACTIVE_CALORIES, sample.type)
        assertEquals(hourStart.toEpochMilli(), sample.start_epoch_ms)
        assertEquals(hourEnd.toEpochMilli(), sample.end_epoch_ms)
        assertEquals(86.5, sample.value_, 0.0)
        assertEquals("kcal", sample.unit)
        assertEquals(Source.SOURCE_SAMSUNG_HEALTH, sample.source)
    }

    @Test
    fun hoursWithoutActiveEnergyAreDropped() {
        val hourStart = Instant.parse("2026-11-27T03:00:00Z")
        val hourEnd = Instant.parse("2026-11-27T04:00:00Z")
        assertNull(HealthMapper.toSampleOrNull(ActiveCaloriesRecord(hourStart, hourEnd, kcal = 0.0)))
        assertNull(HealthMapper.toSampleOrNull(ActiveCaloriesRecord(hourStart, hourEnd, kcal = -4.0)))
        assertNull(HealthMapper.toSampleOrNull(ActiveCaloriesRecord(hourStart, hourEnd, kcal = Double.NaN)))
        assertNull(HealthMapper.toSampleOrNull(ActiveCaloriesRecord(hourStart, hourEnd, Double.POSITIVE_INFINITY)))
    }

    @Test
    fun workoutTypes() {
        val expected = mapOf(
            WorkoutActivity.WALKING to WorkoutType.WORKOUT_TYPE_WALKING,
            WorkoutActivity.RUNNING to WorkoutType.WORKOUT_TYPE_RUNNING,
            WorkoutActivity.CYCLING to WorkoutType.WORKOUT_TYPE_CYCLING,
            WorkoutActivity.SWIMMING to WorkoutType.WORKOUT_TYPE_SWIMMING,
            WorkoutActivity.STRENGTH to WorkoutType.WORKOUT_TYPE_STRENGTH,
            WorkoutActivity.YOGA to WorkoutType.WORKOUT_TYPE_YOGA,
            WorkoutActivity.HIKING to WorkoutType.WORKOUT_TYPE_HIKING,
            WorkoutActivity.ELLIPTICAL to WorkoutType.WORKOUT_TYPE_ELLIPTICAL,
            WorkoutActivity.ROWING to WorkoutType.WORKOUT_TYPE_ROWING,
            WorkoutActivity.OTHER to WorkoutType.WORKOUT_TYPE_UNSPECIFIED,
        )
        assertEquals(WorkoutActivity.entries.toSet(), expected.keys)
        expected.forEach { (activity, type) -> assertEquals(type, HealthMapper.workoutType(activity)) }
    }

    @Test
    fun syncVersionIsEpochSecondsTruncatedToUint32AndNeverZero() {
        assertEquals(1_764_201_600, HealthMapper.syncVersion(Instant.ofEpochSecond(1_764_201_600)))
        assertEquals(1, HealthMapper.syncVersion(null))
        assertEquals(1, HealthMapper.syncVersion(Instant.ofEpochSecond(0)))
        assertEquals(1, HealthMapper.syncVersion(Instant.ofEpochSecond(1L shl 32)))
        // Past 2106 the value wraps; after 2038 it is negative as a signed Int but the same uint32 bits.
        assertEquals(5, HealthMapper.syncVersion(Instant.ofEpochSecond((1L shl 32) + 5)))
        assertEquals(
            0xF000_0000L,
            HealthMapper.syncVersion(Instant.ofEpochSecond(0xF000_0000L)).toLong() and 0xFFFF_FFFFL,
        )
    }

    @Test
    fun laterUpdateGivesHigherVersion() {
        val v1 = HealthMapper.syncVersion(Instant.parse("2026-11-27T07:00:00Z"))
        val v2 = HealthMapper.syncVersion(Instant.parse("2026-11-27T09:30:00Z"))
        assertTrue(v2.toUInt() > v1.toUInt())
    }

    @Test
    fun samsungNames() {
        assertEquals(SleepStageType.AWAKE, SamsungNames.sleepStage("AWAKE"))
        assertEquals(SleepStageType.LIGHT, SamsungNames.sleepStage("LIGHT"))
        assertEquals(SleepStageType.DEEP, SamsungNames.sleepStage("DEEP"))
        assertEquals(SleepStageType.REM, SamsungNames.sleepStage("REM"))
        assertNull(SamsungNames.sleepStage("UNDEFINED"))

        assertEquals(WorkoutActivity.RUNNING, SamsungNames.workoutActivity("RUNNING"))
        assertEquals(WorkoutActivity.RUNNING, SamsungNames.workoutActivity("TREADMILL"))
        assertEquals(WorkoutActivity.CYCLING, SamsungNames.workoutActivity("BIKING"))
        assertEquals(WorkoutActivity.SWIMMING, SamsungNames.workoutActivity("POOL_SWIMMING"))
        assertEquals(WorkoutActivity.STRENGTH, SamsungNames.workoutActivity("WEIGHT_MACHINE"))
        assertEquals(WorkoutActivity.ROWING, SamsungNames.workoutActivity("ROWING_MACHINE"))
        assertEquals(WorkoutActivity.HIKING, SamsungNames.workoutActivity("HIKING"))
        assertEquals(WorkoutActivity.OTHER, SamsungNames.workoutActivity("ZUMBA"))
    }
}
