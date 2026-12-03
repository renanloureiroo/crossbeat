package dev.crossbeat.bridge

import android.app.Activity
import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutRecord
import java.time.Instant

/** State of the Samsung Health platform as seen by the bridge. */
enum class SdkStatus {
    AVAILABLE,
    /** The app was built without the Samsung Health Data SDK AAR. */
    SDK_MISSING,
    NOT_INSTALLED,
    OUTDATED,
    DISABLED,
    /** Installed, but the user has not finished the Samsung Health onboarding. */
    NOT_INITIALIZED,
    ERROR,
}

/**
 * Reads Samsung Health data through the Samsung Health Data SDK. The implementation is
 * `dev.crossbeat.bridge.samsung.SdkSamsungHealthSource`, picked at build time from
 * `src/samsung` (with the AAR) or `src/samsungStub` (without it).
 *
 * Read methods return records whose time range intersects `[from, to)`; they throw on SDK errors.
 */
interface SamsungHealthSource {
    suspend fun status(): SdkStatus

    /** Kinds whose read permission is granted. Empty when the SDK is not available. */
    suspend fun grantedKinds(): Set<HealthKind>

    /**
     * Shows the Samsung Health permission screen (or the platform fix-up flow when Samsung Health
     * is not ready) and returns the kinds granted afterwards.
     */
    suspend fun requestPermissions(activity: Activity): Set<HealthKind>

    suspend fun readSleep(from: Instant, to: Instant): List<SleepStageRecord>

    suspend fun readSpo2(from: Instant, to: Instant): List<Spo2Record>

    suspend fun readWorkouts(from: Instant, to: Instant): List<WorkoutRecord>

    /**
     * Active calories in hourly buckets starting at or after [from] (expected on an hour boundary)
     * and already closed at [to]: every returned bucket has `end <= to`. Hours without data may be
     * missing or come with zero.
     */
    suspend fun readActiveCalories(from: Instant, to: Instant): List<ActiveCaloriesRecord>
}
