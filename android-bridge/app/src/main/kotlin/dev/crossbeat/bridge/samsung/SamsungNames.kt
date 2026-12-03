package dev.crossbeat.bridge.samsung

import dev.crossbeat.bridge.model.SleepStageType
import dev.crossbeat.bridge.model.WorkoutActivity

/**
 * Maps Samsung Health Data SDK enum names to our own models. Matching by name (instead of by
 * enum constant) keeps this testable without the AAR and tolerant to constants that the SDK
 * renames between versions (1.0.0 renamed several exercise types).
 */
object SamsungNames {

    /** `DataType.SleepType.StageType` name -> stage; UNDEFINED and unknown names are dropped. */
    fun sleepStage(name: String): SleepStageType? = when (name) {
        "AWAKE" -> SleepStageType.AWAKE
        "LIGHT" -> SleepStageType.LIGHT
        "DEEP" -> SleepStageType.DEEP
        "REM" -> SleepStageType.REM
        else -> null
    }

    /** `DataType.ExerciseType.PredefinedExerciseType` name -> activity. */
    fun workoutActivity(name: String): WorkoutActivity = when (name) {
        "WALKING" -> WorkoutActivity.WALKING
        "RUNNING", "TRACK_RUNNING", "TREADMILL" -> WorkoutActivity.RUNNING
        "BIKING", "MOUNTAIN_BIKING", "STATIONARY_BIKING" -> WorkoutActivity.CYCLING
        "POOL_SWIMMING", "OPEN_WATER_SWIMMING" -> WorkoutActivity.SWIMMING
        in STRENGTH -> WorkoutActivity.STRENGTH
        "YOGA" -> WorkoutActivity.YOGA
        "HIKING", "BACKPACKING" -> WorkoutActivity.HIKING
        "ELLIPTICAL" -> WorkoutActivity.ELLIPTICAL
        "ROWING", "ROWING_MACHINE" -> WorkoutActivity.ROWING
        else -> WorkoutActivity.OTHER
    }

    private val STRENGTH = setOf(
        "WEIGHT_MACHINE", "CIRCUIT_TRAINING", "BENCH_PRESS", "SQUATS", "LUNGES", "DEADLIFTS",
        "LEG_PRESSES", "LEG_EXTENSIONS", "LEG_CURLS", "BACK_EXTENSIONS", "LAT_PULLDOWNS",
        "SHOULDER_PRESSES", "FRONT_RAISES", "LATERAL_RAISES", "ARM_CURLS", "ARM_EXTENSIONS",
        "PUSH_UPS", "PULL_UPS", "SIT_UPS", "CRUNCH", "LEG_RAISES", "PLANK",
    )
}
