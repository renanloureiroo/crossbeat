package dev.crossbeat.bridge

import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.SleepStageType
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutActivity
import dev.crossbeat.bridge.model.WorkoutRecord
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.SleepStage
import dev.crossbeat.protocol.v1.Source
import dev.crossbeat.protocol.v1.Workout
import dev.crossbeat.protocol.v1.WorkoutType
import java.time.Instant

/** Converts SDK-independent records into protocol v1 messages (docs/protocolo.md, "Saúde"). */
object HealthMapper {

    fun sleepSyncId(start: Instant, end: Instant): String =
        "sh:${HealthType.HEALTH_TYPE_SLEEP_STAGE.value}:${start.toEpochMilli()}:${end.toEpochMilli()}"

    fun spo2SyncId(time: Instant): String =
        "sh:${HealthType.HEALTH_TYPE_SPO2.value}:${time.toEpochMilli()}:${time.toEpochMilli()}"

    fun workoutSyncId(start: Instant): String = "sh:w:${start.toEpochMilli()}"

    fun activeCaloriesSyncId(start: Instant, end: Instant): String =
        "sh:${HealthType.HEALTH_TYPE_ACTIVE_CALORIES.value}:${start.toEpochMilli()}:${end.toEpochMilli()}"

    /** Closed hours are sent once and never reprocessed (spec 006, FR-005). */
    const val CLOSED_HOUR_SYNC_VERSION: Int = 1

    /**
     * Epoch seconds of the last update, truncated to uint32 (Wire maps uint32 to Int, same bits).
     * Falls back to 1 when unknown; never 0, because 0 is the proto3 default ("not set").
     */
    fun syncVersion(updatedAt: Instant?): Int {
        if (updatedAt == null) return 1
        val truncated = (updatedAt.epochSecond and 0xFFFF_FFFFL).toInt()
        return if (truncated == 0) 1 else truncated
    }

    fun toSample(record: SleepStageRecord): HealthSample = HealthSample(
        sync_id = sleepSyncId(record.start, record.end),
        sync_version = syncVersion(record.updatedAt),
        type = HealthType.HEALTH_TYPE_SLEEP_STAGE,
        start_epoch_ms = record.start.toEpochMilli(),
        end_epoch_ms = record.end.toEpochMilli(),
        value_ = sleepStage(record.stage).value.toDouble(),
        unit = "",
        source = Source.SOURCE_SAMSUNG_HEALTH,
    )

    fun toSample(record: Spo2Record): HealthSample = HealthSample(
        sync_id = spo2SyncId(record.time),
        sync_version = syncVersion(record.updatedAt),
        type = HealthType.HEALTH_TYPE_SPO2,
        start_epoch_ms = record.time.toEpochMilli(),
        end_epoch_ms = record.time.toEpochMilli(),
        value_ = (record.percent / 100.0).coerceIn(0.0, 1.0),
        unit = "fraction",
        source = Source.SOURCE_SAMSUNG_HEALTH,
    )

    /** Null when the hour has no active energy (zero, negative or not a number): nothing to store. */
    fun toSampleOrNull(record: ActiveCaloriesRecord): HealthSample? {
        if (!record.kcal.isFinite() || record.kcal <= 0.0) return null
        return HealthSample(
            sync_id = activeCaloriesSyncId(record.start, record.end),
            sync_version = CLOSED_HOUR_SYNC_VERSION,
            type = HealthType.HEALTH_TYPE_ACTIVE_CALORIES,
            start_epoch_ms = record.start.toEpochMilli(),
            end_epoch_ms = record.end.toEpochMilli(),
            value_ = record.kcal,
            unit = "kcal",
            source = Source.SOURCE_SAMSUNG_HEALTH,
        )
    }

    fun toWorkout(record: WorkoutRecord): Workout = Workout(
        sync_id = workoutSyncId(record.start),
        sync_version = syncVersion(record.updatedAt),
        type = workoutType(record.type),
        start_epoch_ms = record.start.toEpochMilli(),
        end_epoch_ms = record.end.toEpochMilli(),
        active_calories_kcal = record.kcal.coerceAtLeast(0.0),
        distance_m = record.distanceM.coerceAtLeast(0.0),
        source = Source.SOURCE_SAMSUNG_HEALTH,
    )

    fun sleepStage(stage: SleepStageType): SleepStage = when (stage) {
        SleepStageType.AWAKE -> SleepStage.SLEEP_STAGE_AWAKE
        SleepStageType.LIGHT -> SleepStage.SLEEP_STAGE_LIGHT
        SleepStageType.DEEP -> SleepStage.SLEEP_STAGE_DEEP
        SleepStageType.REM -> SleepStage.SLEEP_STAGE_REM
    }

    fun workoutType(activity: WorkoutActivity): WorkoutType = when (activity) {
        WorkoutActivity.WALKING -> WorkoutType.WORKOUT_TYPE_WALKING
        WorkoutActivity.RUNNING -> WorkoutType.WORKOUT_TYPE_RUNNING
        WorkoutActivity.CYCLING -> WorkoutType.WORKOUT_TYPE_CYCLING
        WorkoutActivity.SWIMMING -> WorkoutType.WORKOUT_TYPE_SWIMMING
        WorkoutActivity.STRENGTH -> WorkoutType.WORKOUT_TYPE_STRENGTH
        WorkoutActivity.YOGA -> WorkoutType.WORKOUT_TYPE_YOGA
        WorkoutActivity.HIKING -> WorkoutType.WORKOUT_TYPE_HIKING
        WorkoutActivity.ELLIPTICAL -> WorkoutType.WORKOUT_TYPE_ELLIPTICAL
        WorkoutActivity.ROWING -> WorkoutType.WORKOUT_TYPE_ROWING
        WorkoutActivity.OTHER -> WorkoutType.WORKOUT_TYPE_UNSPECIFIED
    }
}
