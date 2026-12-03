package dev.crossbeat.probe.companion

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dev.crossbeat.probe.ProbeState
import dev.crossbeat.probe.log.EventLog
import kotlinx.coroutines.flow.StateFlow

/**
 * Link with the Android phone (research.md R11, item 1): ACL connect/disconnect events,
 * only for the phone the developer picked once from the bonded list. Earbuds and other
 * Bluetooth devices are ignored. Writes `companion_link`.
 *
 * If the watch app does not receive these events for the companion phone, the fallback
 * is the manual check every 2 hours (research.md R11).
 */
class CompanionLinkMonitor(
    private val context: Context,
    private val companionAddress: () -> String?,
) {
    private val _state = ProbeState.companion

    /** `connected`, `disconnected` or `unknown` until the first event. */
    val state: StateFlow<String> = _state

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            if (device.address != companionAddress()) return
            val state = when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> "connected"
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> "disconnected"
                else -> return
            }
            _state.value = state
            EventLog.write("companion_link", mapOf("state" to state))
        }
    }

    fun register() {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun unregister() {
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        }
    }
}
