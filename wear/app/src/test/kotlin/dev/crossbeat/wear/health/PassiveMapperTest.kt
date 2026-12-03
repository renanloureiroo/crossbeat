package dev.crossbeat.wear.health

import dev.crossbeat.protocol.v1.HealthType
import dev.crossbeat.protocol.v1.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassiveMapperTest {

    @Test
    fun syncIdUsesTypeNumberAndEpochMillis() {
        assertEquals("hs:2:1000:61000", PassiveMapper.syncId(HealthType.HEALTH_TYPE_STEPS, 1000, 61000))
        assertEquals("hs:1:5:5", PassiveMapper.syncId(HealthType.HEALTH_TYPE_HEART_RATE, 5, 5))
    }

    @Test
    fun mapsEveryPassiveTypeWithCanonicalUnitVersionAndSource() {
        val points = listOf(
            RawPoint(HealthType.HEALTH_TYPE_HEART_RATE, 72.0, 1_000, 1_000),
            RawPoint(HealthType.HEALTH_TYPE_STEPS, 120.0, 1_000, 61_000),
            RawPoint(HealthType.HEALTH_TYPE_DISTANCE, 85.2, 1_000, 61_000),
            RawPoint(HealthType.HEALTH_TYPE_FLOORS, 1.0, 1_000, 61_000),
        )
        val samples = PassiveMapper.toSamples(points)

        assertEquals(4, samples.size)
        assertEquals(listOf("count/min", "count", "m", "count"), samples.map { it.unit })
        assertTrue(samples.all { it.sync_version == 1 && it.source == Source.SOURCE_WATCH_HEALTH_SERVICES })
        val hr = samples.first()
        assertEquals("hs:1:1000:1000", hr.sync_id)
        assertEquals(hr.start_epoch_ms, hr.end_epoch_ms)
        assertEquals(72.0, hr.value_, 0.0)
        assertEquals("hs:2:1000:61000", samples[1].sync_id)
    }

    @Test
    fun caloriesAreNotMappedBecauseHealthServicesIncludesBasalEnergy() {
        val points = listOf(RawPoint(HealthType.HEALTH_TYPE_ACTIVE_CALORIES, 4.5, 1_000, 61_000))
        assertTrue(PassiveMapper.toSamples(points).isEmpty())
    }

    @Test
    fun dropsInvalidPoints() {
        val points = listOf(
            RawPoint(HealthType.HEALTH_TYPE_STEPS, 10.0, 2_000, 1_000), // end < start
            RawPoint(HealthType.HEALTH_TYPE_STEPS, -3.0, 1_000, 2_000), // negative
            RawPoint(HealthType.HEALTH_TYPE_DISTANCE, Double.NaN, 1_000, 2_000),
            RawPoint(HealthType.HEALTH_TYPE_HEART_RATE, 0.0, 1_000, 1_000),
            RawPoint(HealthType.HEALTH_TYPE_STEPS, 0.0, 1_000, 2_000), // empty interval
            RawPoint(HealthType.HEALTH_TYPE_SLEEP_STAGE, 2.0, 1_000, 2_000), // not a passive type
            RawPoint(HealthType.HEALTH_TYPE_STEPS, 7.0, 3_000, 4_000), // valid
        )
        val samples = PassiveMapper.toSamples(points)
        assertEquals(listOf("hs:2:3000:4000"), samples.map { it.sync_id })
    }

    @Test
    fun dropsDuplicatesInTheSameDelivery() {
        val p = RawPoint(HealthType.HEALTH_TYPE_STEPS, 7.0, 3_000, 4_000)
        assertEquals(1, PassiveMapper.toSamples(listOf(p, p.copy(value = 8.0))).size)
    }

    @Test
    fun bootInstantIsNowMinusElapsedRealtime() {
        assertEquals(1_700_000_000_000L - 3_600_000L, PassiveMapper.bootInstant(1_700_000_000_000L, 3_600_000L).toEpochMilli())
    }
}
