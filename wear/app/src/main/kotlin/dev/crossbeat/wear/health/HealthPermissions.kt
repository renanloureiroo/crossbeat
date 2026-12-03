package dev.crossbeat.wear.health

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Runtime permissions for passive monitoring. Wear OS 6+ (API 36+) uses the granular
 * `android.permission.health.*` permissions; API 33..35 uses BODY_SENSORS(_BACKGROUND).
 *
 * Background permissions are only granted after their foreground counterpart, so the screen asks
 * for [foreground] first and [background] in a second request.
 */
object HealthPermissions {
    const val READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"
    const val READ_HEALTH_DATA_IN_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    const val BODY_SENSORS = "android.permission.BODY_SENSORS"
    const val BODY_SENSORS_BACKGROUND = "android.permission.BODY_SENSORS_BACKGROUND"
    const val ACTIVITY_RECOGNITION = "android.permission.ACTIVITY_RECOGNITION"

    private const val GRANULAR_HEALTH_SDK = 36

    /** Heart rate in the foreground. */
    fun heartRate(sdk: Int = Build.VERSION.SDK_INT): String =
        if (sdk >= GRANULAR_HEALTH_SDK) READ_HEART_RATE else BODY_SENSORS

    /** Body sensors in the background (needed by the passive listener). */
    fun backgroundSensors(sdk: Int = Build.VERSION.SDK_INT): String =
        if (sdk >= GRANULAR_HEALTH_SDK) READ_HEALTH_DATA_IN_BACKGROUND else BODY_SENSORS_BACKGROUND

    fun foreground(sdk: Int = Build.VERSION.SDK_INT): List<String> =
        listOf(heartRate(sdk), ACTIVITY_RECOGNITION)

    fun background(sdk: Int = Build.VERSION.SDK_INT): List<String> =
        listOf(backgroundSensors(sdk))

    fun required(sdk: Int = Build.VERSION.SDK_INT): List<String> = foreground(sdk) + background(sdk)

    fun isGranted(context: Context, permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun missing(context: Context, sdk: Int = Build.VERSION.SDK_INT): List<String> =
        required(sdk).filterNot { isGranted(context, it) }

    fun allGranted(context: Context): Boolean = missing(context).isEmpty()

    /** Heart rate can be read passively: foreground and background sensor permissions. */
    fun canReadHeartRate(context: Context): Boolean =
        isGranted(context, heartRate()) && isGranted(context, backgroundSensors())

    /** Steps, calories, distance and floors. */
    fun canReadActivity(context: Context): Boolean = isGranted(context, ACTIVITY_RECOGNITION)
}
