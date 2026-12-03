package dev.crossbeat.bridge.samsung

import android.app.Activity
import android.content.Context
import dev.crossbeat.bridge.SamsungHealthSource
import dev.crossbeat.bridge.SdkStatus
import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutRecord
import java.time.Instant

/**
 * Used when the app is built without the Samsung Health Data SDK AAR in app/libs/.
 * Everything reports the SDK as missing; nothing is ever read.
 */
@Suppress("UNUSED_PARAMETER")
class SdkSamsungHealthSource(context: Context) : SamsungHealthSource {
    override suspend fun status(): SdkStatus = SdkStatus.SDK_MISSING

    override suspend fun grantedKinds(): Set<HealthKind> = emptySet()

    override suspend fun requestPermissions(activity: Activity): Set<HealthKind> = emptySet()

    override suspend fun readSleep(from: Instant, to: Instant): List<SleepStageRecord> = emptyList()

    override suspend fun readSpo2(from: Instant, to: Instant): List<Spo2Record> = emptyList()

    override suspend fun readWorkouts(from: Instant, to: Instant): List<WorkoutRecord> = emptyList()

    override suspend fun readActiveCalories(from: Instant, to: Instant): List<ActiveCaloriesRecord> = emptyList()
}
