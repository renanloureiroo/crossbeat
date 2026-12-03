package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.ParcelUuid
import dev.crossbeat.probe.log.EventLog

/**
 * Form B discovery (contracts/ble-link.md, research.md R4): scan filtered by the
 * prototype service UUID that `ios-probe` advertises in the `link-peripheral` role.
 * The connection itself is a direct GATT client (autoConnect=false, TRANSPORT_LE),
 * opened by the controller through [GattSession].
 *
 * Android downgrades scans longer than 30 minutes to opportunistic, so a long scan
 * is restarted every 25 minutes.
 */
@SuppressLint("MissingPermission")
class CentralConnector(
    context: Context,
    private val handler: Handler,
    private val onFound: (BluetoothDevice) -> Unit,
) {
    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var callback: ScanCallback? = null
    private var filters: List<ScanFilter> = emptyList()
    private var lowLatency = true
    private val restart = Runnable { restartScan() }

    /**
     * @param peerAddress when set (b-scan variant), the bonded iPhone is also matched by address,
     * which covers the case where `ios-probe` is in background and its service UUID is hidden.
     */
    fun scan(peerAddress: String?, lowLatency: Boolean) {
        stop()
        val list = mutableListOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(BleIds.PROBE_SERVICE)).build())
        if (peerAddress != null) list += ScanFilter.Builder().setDeviceAddress(peerAddress).build()
        filters = list
        this.lowLatency = lowLatency
        startScan()
    }

    private fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(if (lowLatency) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handler.post {
                    if (callback !== this) return@post
                    stop()
                    onFound(result.device)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                handler.post {
                    EventLog.write("scan_failed", mapOf("error" to errorCode))
                    if (callback === this) {
                        callback = null
                        handler.postDelayed(restart, SCAN_RETRY_MS)
                    }
                }
            }
        }
        callback = cb
        scanner.startScan(filters, settings, cb)
        handler.postDelayed(restart, SCAN_RESTART_MS)
    }

    private fun restartScan() {
        val cb = callback
        if (cb != null) {
            try {
                adapter?.bluetoothLeScanner?.stopScan(cb)
            } catch (_: Exception) {
            }
        }
        handler.removeCallbacks(restart)
        startScan()
    }

    fun stop() {
        handler.removeCallbacks(restart)
        val cb = callback ?: return
        callback = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val SCAN_RESTART_MS = 25 * 60_000L
        private const val SCAN_RETRY_MS = 30_000L
    }
}
