package dev.crossbeat.bridge.samsung

// Samsung Health Data SDK 1.1 implementation. Compiled only when
// app/libs/samsung-health-data-api*.aar exists (see app/build.gradle.kts).
//
// NOT COMPILED against the AAR yet: the AAR is not redistributable and was not available
// when this was written. Written against the public API reference at
// developer.samsung.com/health/data/api-reference and the migration guide samples.
//
// Verified in the documentation (signature or official sample):
//   HealthDataService.getStore(Context), HealthDataStore.getGrantedPermissions(Set<Permission>),
//   HealthDataStore.requestPermissions(Set<Permission>, Activity) returning the granted set,
//   HealthDataStore.readData(request).dataList / .pageToken, Permission.of(DataType, AccessType),
//   DataTypes.SLEEP / BLOOD_OXYGEN / EXERCISE .readDataRequestBuilder,
//   ReadDataRequest.DualTimeBuilder.setInstantTimeFilter / setOrdering / setPageToken,
//   InstantTimeFilter.of(Instant?, Instant?), Ordering.ASC,
//   HealthDataPoint.startTime / endTime / updateTime / getValue(Field),
//   DataType.SleepType.SESSIONS, SleepSession.stages, SleepStage.startTime / endTime / stage,
//   DataType.BloodOxygenType.OXYGEN_SATURATION (Float, percent 0..100),
//   DataType.ExerciseType.SESSIONS, ExerciseSession.startTime / endTime / exerciseType /
//   calories / distance, ResolvablePlatformException.hasResolution / resolve(Activity),
//   ErrorCode.ERR_PLATFORM_NOT_INSTALLED (3000) / ERR_OLD_VERSION_PLATFORM (3001),
//   DataTypes.ACTIVITY_SUMMARY (predefined instance of DataType.ActivitySummaryType),
//   DataType.ActivitySummaryType.TOTAL_ACTIVE_CALORIES_BURNED:
//     AggregateOperation<Float, AggregateRequest.LocalTimeBuilder<Float>> (kilocalories),
//   AggregateOperation.requestBuilder, AggregateRequest.LocalTimeBuilder
//     .setLocalTimeFilterWithGroup(LocalTimeFilter?, LocalTimeGroup?) / setOrdering / build,
//   LocalTimeFilter.of(LocalDateTime?, LocalDateTime?),
//   LocalTimeGroup.of(LocalTimeGroupUnit, Int), LocalTimeGroupUnit.HOURLY,
//   suspend HealthDataStore.aggregateData(AggregateRequest<T>): DataResponse<AggregatedData<T>>,
//   AggregatedData.startTime (inclusive) / endTime (exclusive) as Instant, AggregatedData.value: T?.
//
// UNVERIFIED (check when the AAR is present):
//   - ReadDataRequest.DualTimeBuilder.setPageSize(Int) (seen only in a BLOOD_GLUCOSE sample).
//   - BLOOD_OXYGEN and EXERCISE builders being DualTimeBuilder (EXERCISE uses setLocalTimeFilter
//     in a sample, which suggests it).
//   - HealthDataException.errorCode being an Int property, and the ErrorCode names
//     ERR_PLATFORM_DISABLED / ERR_PLATFORM_NOT_INITIALIZED (named in the guide, values unknown).
//   - Nullability of ExerciseSession.calories / distance and of HealthDataPoint.updateTime
//     (handled defensively below).
//   - Whether resolve(Activity) and requestPermissions are suspend functions (called from a
//     suspend context, so either compiles).
//   - Active calories: that the read permission of the activity summary is
//     Permission.of(DataTypes.ACTIVITY_SUMMARY, AccessType.READ) (the reference only says the
//     user's consent is required and points to the generic Permission sample).
//   - Active calories: that HOURLY groups are aligned to the clock hour when the filter starts
//     on one, that each AggregatedData spans exactly its group (startTime/endTime), and whether
//     hours without data are returned (as null/zero) or left out. Both cases are handled.
//   - Active calories: that aggregateData returns every group in one response when no page size
//     is set (DataResponse.pageToken is documented as null in that case). If the platform cuts
//     the list, the ascending order makes the next run continue from the last hour sent.
//   - Active calories: LocalTimeFilter.of(start, end) excluding the end (the 4-argument
//     overload has explicit inclusion flags; the 2-argument default is not documented).

import android.app.Activity
import android.content.Context
import com.samsung.android.sdk.health.data.HealthDataService
import com.samsung.android.sdk.health.data.HealthDataStore
import com.samsung.android.sdk.health.data.data.HealthDataPoint
import com.samsung.android.sdk.health.data.error.ErrorCode
import com.samsung.android.sdk.health.data.error.HealthDataException
import com.samsung.android.sdk.health.data.error.ResolvablePlatformException
import com.samsung.android.sdk.health.data.permission.AccessType
import com.samsung.android.sdk.health.data.permission.Permission
import com.samsung.android.sdk.health.data.request.DataType
import com.samsung.android.sdk.health.data.request.DataTypes
import com.samsung.android.sdk.health.data.request.InstantTimeFilter
import com.samsung.android.sdk.health.data.request.LocalTimeFilter
import com.samsung.android.sdk.health.data.request.LocalTimeGroup
import com.samsung.android.sdk.health.data.request.LocalTimeGroupUnit
import com.samsung.android.sdk.health.data.request.Ordering
import com.samsung.android.sdk.health.data.request.ReadDataRequest
import dev.crossbeat.bridge.SamsungHealthSource
import dev.crossbeat.bridge.SdkStatus
import dev.crossbeat.bridge.WatermarkPolicy
import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutRecord
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class SdkSamsungHealthSource(context: Context) : SamsungHealthSource {

    private val appContext = context.applicationContext

    private val store: HealthDataStore by lazy { HealthDataService.getStore(appContext) }

    private val permissionsByKind: Map<HealthKind, Permission> = mapOf(
        HealthKind.SLEEP to Permission.of(DataTypes.SLEEP, AccessType.READ),
        HealthKind.SPO2 to Permission.of(DataTypes.BLOOD_OXYGEN, AccessType.READ),
        HealthKind.WORKOUT to Permission.of(DataTypes.EXERCISE, AccessType.READ),
        HealthKind.ACTIVE_CALORIES to Permission.of(DataTypes.ACTIVITY_SUMMARY, AccessType.READ),
    )

    private val allPermissions: Set<Permission> = permissionsByKind.values.toSet()

    override suspend fun status(): SdkStatus = try {
        store.getGrantedPermissions(allPermissions)
        SdkStatus.AVAILABLE
    } catch (e: ResolvablePlatformException) {
        statusFor(e.errorCode)
    } catch (e: HealthDataException) {
        SdkStatus.ERROR
    }

    override suspend fun grantedKinds(): Set<HealthKind> = try {
        kindsOf(store.getGrantedPermissions(allPermissions))
    } catch (e: HealthDataException) {
        emptySet()
    }

    override suspend fun requestPermissions(activity: Activity): Set<HealthKind> = try {
        val granted = store.getGrantedPermissions(allPermissions)
        if (granted.containsAll(allPermissions)) {
            kindsOf(granted)
        } else {
            kindsOf(store.requestPermissions(allPermissions, activity))
        }
    } catch (e: ResolvablePlatformException) {
        // Samsung Health missing, outdated, disabled or not set up: let the platform fix it.
        if (e.hasResolution) e.resolve(activity)
        emptySet()
    } catch (e: HealthDataException) {
        emptySet()
    }

    override suspend fun readSleep(from: Instant, to: Instant): List<SleepStageRecord> =
        readPoints({ DataTypes.SLEEP.readDataRequestBuilder }, from, to).flatMap { point ->
            val updatedAt = updateTimeOf(point)
            val sessions = point.getValue(DataType.SleepType.SESSIONS).orEmpty()
            sessions.flatMap { session ->
                session.stages.orEmpty().mapNotNull { stage ->
                    val type = SamsungNames.sleepStage(stage.stage.name) ?: return@mapNotNull null
                    if (!stage.endTime.isAfter(stage.startTime)) return@mapNotNull null
                    SleepStageRecord(
                        start = stage.startTime,
                        end = stage.endTime,
                        stage = type,
                        updatedAt = updatedAt,
                    )
                }
            }
        }

    override suspend fun readSpo2(from: Instant, to: Instant): List<Spo2Record> =
        readPoints({ DataTypes.BLOOD_OXYGEN.readDataRequestBuilder }, from, to).mapNotNull { point ->
            val percent = point.getValue(DataType.BloodOxygenType.OXYGEN_SATURATION)
                ?: return@mapNotNull null
            Spo2Record(
                time = point.startTime,
                percent = percent.toDouble(),
                updatedAt = updateTimeOf(point),
            )
        }

    override suspend fun readWorkouts(from: Instant, to: Instant): List<WorkoutRecord> =
        readPoints({ DataTypes.EXERCISE.readDataRequestBuilder }, from, to).flatMap { point ->
            val updatedAt = updateTimeOf(point)
            point.getValue(DataType.ExerciseType.SESSIONS).orEmpty().map { session ->
                WorkoutRecord(
                    start = session.startTime,
                    end = session.endTime,
                    type = SamsungNames.workoutActivity(session.exerciseType.name),
                    // `as Number?` tolerates Float or Double, nullable or not.
                    kcal = (session.calories as Number?)?.toDouble() ?: 0.0,
                    distanceM = (session.distance as Number?)?.toDouble() ?: 0.0,
                    updatedAt = updatedAt,
                )
            }
        }

    /**
     * Hourly totals of the activity summary, in the local clock hours between [from] and [to].
     * The filter ends at the start of the current hour, so the hour still in progress is never
     * requested; [WatermarkPolicy.closedHours] drops anything that would still be open.
     */
    override suspend fun readActiveCalories(from: Instant, to: Instant): List<ActiveCaloriesRecord> {
        val zone = ZoneId.systemDefault()
        val start = LocalDateTime.ofInstant(from, zone).truncatedTo(ChronoUnit.HOURS)
        val end = LocalDateTime.ofInstant(to, zone).truncatedTo(ChronoUnit.HOURS)
        if (!end.isAfter(start)) return emptyList()

        val request = DataType.ActivitySummaryType.TOTAL_ACTIVE_CALORIES_BURNED.requestBuilder
            .setLocalTimeFilterWithGroup(
                LocalTimeFilter.of(start, end),
                LocalTimeGroup.of(LocalTimeGroupUnit.HOURLY, 1),
            )
            .setOrdering(Ordering.ASC)
            .build()
        val buckets = store.aggregateData(request).dataList.map { hour ->
            ActiveCaloriesRecord(
                start = hour.startTime,
                end = hour.endTime,
                kcal = (hour.value ?: 0f).toDouble(),
            )
        }
        return WatermarkPolicy.closedHours(buckets, to)
    }

    /** Reads every data point that starts in `[from, to]`, following page tokens. */
    private suspend fun readPoints(
        builder: () -> ReadDataRequest.DualTimeBuilder<HealthDataPoint>,
        from: Instant,
        to: Instant,
    ): List<HealthDataPoint> {
        val points = mutableListOf<HealthDataPoint>()
        var request = builder()
            .setInstantTimeFilter(InstantTimeFilter.of(from, to))
            .setOrdering(Ordering.ASC)
            .setPageSize(PAGE_SIZE)
            .build()
        var pages = 0
        while (true) {
            val response = store.readData(request)
            points += response.dataList
            val token = response.pageToken
            pages++
            if (token.isNullOrEmpty() || response.dataList.isEmpty() || pages >= MAX_PAGES) break
            request = builder().setPageToken(token).build()
        }
        return points
    }

    private fun updateTimeOf(point: HealthDataPoint): Instant? = (point.updateTime as Instant?)

    private fun kindsOf(granted: Set<Permission>): Set<HealthKind> =
        permissionsByKind.filterValues { it in granted }.keys

    private fun statusFor(code: Int?): SdkStatus = when (code) {
        ErrorCode.ERR_PLATFORM_NOT_INSTALLED -> SdkStatus.NOT_INSTALLED
        ErrorCode.ERR_OLD_VERSION_PLATFORM -> SdkStatus.OUTDATED
        ErrorCode.ERR_PLATFORM_DISABLED -> SdkStatus.DISABLED
        ErrorCode.ERR_PLATFORM_NOT_INITIALIZED -> SdkStatus.NOT_INITIALIZED
        else -> SdkStatus.ERROR
    }

    private companion object {
        const val PAGE_SIZE = 200
        const val MAX_PAGES = 50
    }
}
