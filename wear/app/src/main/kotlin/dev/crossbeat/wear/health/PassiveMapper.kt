package dev.crossbeat.wear.health

import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.health.services.client.data.IntervalDataPoint
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.Source
import java.time.Instant

/** A Health Services data point reduced to plain values, already in epoch time and canonical unit. */
data class RawPoint(
    val type: HealthType,
    val value: Double,
    val startEpochMs: Long,
    val endEpochMs: Long,
)

/**
 * Health Services passive data -> [HealthSample] (spec 003, FR-002).
 *
 * The conversion itself ([toSamples]) is pure; [fromContainer] only extracts [RawPoint]s from the
 * Health Services types.
 */
object PassiveMapper {

    /**
     * Passive data types Crossbeat registers, with the protocol type each one becomes.
     * DataType.CALORIES is left out on purpose: Health Services reports total energy (active plus
     * basal), and writing it as HealthKit activeEnergyBurned would inflate it. Active calories come
     * from workouts until an active-only source is validated on the watch (docs/saude.md).
     */
    val dataTypes: Map<DataType<*, *>, HealthType> by lazy {
        mapOf(
            DataType.HEART_RATE_BPM to HealthType.HEALTH_TYPE_HEART_RATE,
            DataType.STEPS to HealthType.HEALTH_TYPE_STEPS,
            DataType.DISTANCE to HealthType.HEALTH_TYPE_DISTANCE,
            DataType.FLOORS to HealthType.HEALTH_TYPE_FLOORS,
        )
    }

    /** Protocol types produced from passive data (kept apart from [dataTypes] so it is plain JVM). */
    val passiveHealthTypes: Set<HealthType> = setOf(
        HealthType.HEALTH_TYPE_HEART_RATE,
        HealthType.HEALTH_TYPE_STEPS,
        HealthType.HEALTH_TYPE_DISTANCE,
        HealthType.HEALTH_TYPE_FLOORS,
    )

    /** `hs:<HealthType number>:<startMs>:<endMs>` (docs/protocolo.md). */
    fun syncId(type: HealthType, startEpochMs: Long, endEpochMs: Long): String =
        "hs:${type.value}:$startEpochMs:$endEpochMs"

    fun unitOf(type: HealthType): String = when (type) {
        HealthType.HEALTH_TYPE_HEART_RATE -> "count/min"
        HealthType.HEALTH_TYPE_STEPS -> "count"
        HealthType.HEALTH_TYPE_ACTIVE_CALORIES -> "kcal"
        HealthType.HEALTH_TYPE_DISTANCE -> "m"
        HealthType.HEALTH_TYPE_FLOORS -> "count"
        else -> ""
    }

    /**
     * Converts points into samples. Drops points with `end < start`, negative or non-finite values,
     * a non-positive heart rate, zero deltas (intervals where nothing happened) and duplicates.
     */
    fun toSamples(points: List<RawPoint>): List<HealthSample> {
        val seen = HashSet<String>()
        val result = ArrayList<HealthSample>(points.size)
        for (p in points) {
            if (!isValid(p)) continue
            val id = syncId(p.type, p.startEpochMs, p.endEpochMs)
            if (!seen.add(id)) continue
            result += HealthSample(
                sync_id = id,
                sync_version = 1,
                type = p.type,
                start_epoch_ms = p.startEpochMs,
                end_epoch_ms = p.endEpochMs,
                value_ = p.value,
                unit = unitOf(p.type),
                source = Source.SOURCE_WATCH_HEALTH_SERVICES,
            )
        }
        return result
    }

    private fun isValid(p: RawPoint): Boolean {
        if (p.endEpochMs < p.startEpochMs) return false
        if (p.value.isNaN() || p.value.isInfinite() || p.value < 0) return false
        // Only the passive types are produced here; a zero is no information for any of them.
        return p.type in passiveHealthTypes && p.value > 0
    }

    /** Wall-clock instant of the boot, used to turn the boot-relative times into epoch times. */
    fun bootInstant(nowEpochMs: Long, elapsedRealtimeMs: Long): Instant =
        Instant.ofEpochMilli(nowEpochMs - elapsedRealtimeMs)

    fun fromContainer(container: DataPointContainer, bootInstant: Instant): List<HealthSample> =
        toSamples(rawPoints(container, bootInstant))

    fun rawPoints(container: DataPointContainer, bootInstant: Instant): List<RawPoint> {
        val points = ArrayList<RawPoint>()
        for (dp in container.getData(DataType.HEART_RATE_BPM)) {
            val t = dp.getTimeInstant(bootInstant).toEpochMilli()
            points += RawPoint(HealthType.HEALTH_TYPE_HEART_RATE, dp.value, t, t)
        }
        points += intervals(container, DataType.STEPS, HealthType.HEALTH_TYPE_STEPS, bootInstant)
        points += intervals(container, DataType.DISTANCE, HealthType.HEALTH_TYPE_DISTANCE, bootInstant)
        points += intervals(container, DataType.FLOORS, HealthType.HEALTH_TYPE_FLOORS, bootInstant)
        return points
    }

    private fun <T : Number> intervals(
        container: DataPointContainer,
        dataType: DeltaDataType<T, IntervalDataPoint<T>>,
        type: HealthType,
        bootInstant: Instant,
    ): List<RawPoint> = container.getData(dataType).map { dp ->
        RawPoint(
            type = type,
            value = dp.value.toDouble(),
            startEpochMs = dp.getStartInstant(bootInstant).toEpochMilli(),
            endEpochMs = dp.getEndInstant(bootInstant).toEpochMilli(),
        )
    }
}
