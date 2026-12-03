package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Handler
import android.os.ParcelUuid
import dev.crossbeat.probe.log.EventLog

/**
 * Form A advertising (contracts/ble-link.md, research.md R3): legacy, connectable,
 * 128-bit service solicitation of ANCS in the advertising packet, name in the scan
 * response. Started once per connection attempt; never cycled on and off
 * ("too many advertisers" risk).
 *
 * The legacy API cannot set an arbitrary local name: the scan response carries the
 * watch's own Bluetooth name. Renaming the adapter to `CB-Probe` would also change
 * what the Android phone sees, so it is not done (FR-002). See the note in
 * contracts/ble-link.md.
 */
@SuppressLint("MissingPermission")
class PeripheralAdvertiser(context: Context, private val handler: Handler) {
    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var active: AdvertiseCallback? = null

    val isAdvertising: Boolean get() = active != null

    fun start() {
        if (active != null) return
        startInternal(withName = true)
    }

    private fun startInternal(withName: Boolean) {
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            EventLog.write("advertise_result", mapOf("ok" to false, "error" to "no-advertiser"))
            return
        }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceSolicitationUuid(ParcelUuid(BleIds.ANCS_SERVICE))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(withName)
            .build()
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                handler.post {
                    EventLog.write("advertise_result", mapOf("ok" to true, "withName" to withName))
                }
            }

            override fun onStartFailure(errorCode: Int) {
                handler.post {
                    active = null
                    EventLog.write("advertise_result", mapOf("ok" to false, "error" to errorName(errorCode), "withName" to withName))
                    // A long watch name may not fit the 31-byte scan response: one retry without it.
                    if (errorCode == ADVERTISE_FAILED_DATA_TOO_LARGE && withName) {
                        active = this
                        startInternal(withName = false)
                    }
                }
            }
        }
        active = callback
        advertiser.startAdvertising(settings, data, scanResponse, callback)
    }

    fun stop() {
        val callback = active ?: return
        active = null
        try {
            adapter?.bluetoothLeAdvertiser?.stopAdvertising(callback)
        } catch (_: Exception) {
        }
    }

    private fun errorName(code: Int) = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "data-too-large"
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "too-many-advertisers"
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "already-started"
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "internal-error"
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "feature-unsupported"
        else -> "error-$code"
    }
}
