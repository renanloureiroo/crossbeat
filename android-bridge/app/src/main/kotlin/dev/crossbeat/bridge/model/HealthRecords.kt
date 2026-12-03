package dev.crossbeat.bridge.model

import java.time.Instant

/**
 * Data kinds the bridge reads from Samsung Health. Each one has its own watermark.
 *
 * @property key stable name used in the persisted state; never rename it.
 */
enum class HealthKind(val key: String) {
    SLEEP("sleep"),
    SPO2("spo2"),
    WORKOUT("workout"),
    ACTIVE_CALORIES("activeCalories"),
}

/** Sleep stage, independent of the Samsung SDK enum. */
enum class SleepStageType { AWAKE, LIGHT, DEEP, REM }

/** Workout activity, independent of the Samsung SDK enum. */
enum class WorkoutActivity {
    WALKING,
    RUNNING,
    CYCLING,
    SWIMMING,
    STRENGTH,
    YOGA,
    HIKING,
    ELLIPTICAL,
    ROWING,
    OTHER,
}

/** Common shape used by the watermark rule: every record ends at some instant. */
sealed interface HealthRecord {
    val end: Instant
    /** Last update of the source record in Samsung Health; null when the SDK does not say. */
    val updatedAt: Instant?
}

data class SleepStageRecord(
    val start: Instant,
    override val end: Instant,
    val stage: SleepStageType,
    override val updatedAt: Instant?,
) : HealthRecord

data class Spo2Record(
    val time: Instant,
    /** Oxygen saturation in percent (0..100), as Samsung Health reports it. */
    val percent: Double,
    override val updatedAt: Instant?,
) : HealthRecord {
    override val end: Instant get() = time
}

data class WorkoutRecord(
    val start: Instant,
    override val end: Instant,
    val type: WorkoutActivity,
    val kcal: Double,
    val distanceM: Double,
    override val updatedAt: Instant?,
) : HealthRecord

/**
 * Active energy of one CLOSED clock hour (`end <= now`), as summed by Samsung Health across the
 * phone and the wearables. Closed hours are sent once, so there is no update time.
 */
data class ActiveCaloriesRecord(
    val start: Instant,
    override val end: Instant,
    val kcal: Double,
) : HealthRecord {
    override val updatedAt: Instant? get() = null
}
