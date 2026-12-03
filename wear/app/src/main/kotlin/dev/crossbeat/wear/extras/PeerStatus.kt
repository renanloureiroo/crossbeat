package dev.crossbeat.wear.extras

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import dev.crossbeat.protocol.v1.DeviceStatus
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** iPhone battery as last reported by a [DeviceStatus]. */
data class PeerBattery(val percent: Int, val charging: Boolean, val updatedAtMs: Long)

/** FR-006: report on session start, then on a 5-point change or when the charger toggles. */
object BatteryReportPolicy {
    const val STEP_PERCENT = 5

    fun shouldSend(lastSent: DeviceStatus?, current: DeviceStatus): Boolean =
        lastSent == null ||
            current.charging != lastSent.charging ||
            abs(current.battery_percent - lastSent.battery_percent) >= STEP_PERCENT
}

/** Watch battery from an ACTION_BATTERY_CHANGED intent (sticky or live). */
fun deviceStatusFromBatteryIntent(intent: Intent?): DeviceStatus? {
    intent ?: return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val charging = plugged ||
        status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return DeviceStatus(battery_percent = (level * 100 / scale).coerceIn(0, 100), charging = charging)
}

/** iPhone battery (memory + DataStore). Feeds the phone battery complication. */
object PeerStatus {
    private const val TAG = "PeerStatus"
    private val PERCENT = intPreferencesKey("percent")
    private val CHARGING = booleanPreferencesKey("charging")
    private val UPDATED_AT = longPreferencesKey("updated_at")

    private val _battery = MutableStateFlow<PeerBattery?>(null)
    val battery: StateFlow<PeerBattery?> = _battery

    @Volatile private var appContext: Context? = null

    fun init(context: Context, scope: CoroutineScope) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        scope.launch {
            val disk = runCatching { read(app) }.getOrNull()
            if (_battery.value == null && disk != null) _battery.value = disk
        }
    }

    suspend fun update(status: DeviceStatus, nowMs: Long = System.currentTimeMillis()) {
        val battery = PeerBattery(status.battery_percent.coerceIn(0, 100), status.charging, nowMs)
        _battery.value = battery
        val app = appContext ?: return
        try {
            app.peerStatusDataStore.edit {
                it[PERCENT] = battery.percent
                it[CHARGING] = battery.charging
                it[UPDATED_AT] = battery.updatedAtMs
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not save the iPhone battery", e)
        }
    }

    /** Current value, loading it from disk when this process has not seen one yet. */
    suspend fun read(context: Context): PeerBattery? {
        _battery.value?.let { return it }
        val prefs: Preferences = context.applicationContext.peerStatusDataStore.data.first()
        val percent = prefs[PERCENT] ?: return null
        return PeerBattery(percent, prefs[CHARGING] ?: false, prefs[UPDATED_AT] ?: 0L)
    }
}
