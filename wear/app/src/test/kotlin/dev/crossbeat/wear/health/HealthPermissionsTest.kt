package dev.crossbeat.wear.health

import org.junit.Assert.assertEquals
import org.junit.Test

class HealthPermissionsTest {

    @Test
    fun api36AndLaterUseGranularHealthPermissions() {
        for (sdk in listOf(36, 37)) {
            assertEquals(
                listOf(
                    "android.permission.health.READ_HEART_RATE",
                    "android.permission.ACTIVITY_RECOGNITION",
                    "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND",
                ),
                HealthPermissions.required(sdk),
            )
        }
    }

    @Test
    fun api35AndEarlierUseBodySensors() {
        assertEquals(
            listOf(
                "android.permission.BODY_SENSORS",
                "android.permission.ACTIVITY_RECOGNITION",
                "android.permission.BODY_SENSORS_BACKGROUND",
            ),
            HealthPermissions.required(35),
        )
        assertEquals(listOf("android.permission.BODY_SENSORS_BACKGROUND"), HealthPermissions.background(33))
    }
}
