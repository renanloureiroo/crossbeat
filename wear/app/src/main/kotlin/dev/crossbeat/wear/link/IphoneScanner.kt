package dev.crossbeat.wear.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** An iPhone advertising the Crossbeat service. */
data class FoundIphone(val address: String, val name: String, val rssi: Int, val seenAt: Long)

/**
 * Finds iPhones running the Crossbeat iOS app in the foreground: scan filtered by the Crossbeat
 * service UUID (ADR 0005). Used only during pairing; reconnection uses the bonded address.
 */
@SuppressLint("MissingPermission")
class IphoneScanner(context: Context, private val scope: CoroutineScope) {
    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val _found = MutableStateFlow<List<FoundIphone>>(emptyList())
    val found: StateFlow<List<FoundIphone>> = _found

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _error = MutableStateFlow<Int?>(null)

    /** Android scan error code of the last failed scan, or null. */
    val error: StateFlow<Int?> = _error

    private var callback: ScanCallback? = null
    private var stopJob: Job? = null

    /** Starts (or restarts) a scan that stops by itself after [durationMs]. */
    fun start(durationMs: Long = SCAN_DURATION_MS) {
        stop()
        val scanner = adapter?.bluetoothLeScanner ?: run {
            _error.value = ScanCallback.SCAN_FAILED_INTERNAL_ERROR
            return
        }
        _found.value = emptyList()
        _error.value = null
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(BleUuids.CROSSBEAT_SERVICE)).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = onResult(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::onResult)
            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "scan failed: $errorCode")
                _error.value = errorCode
                _scanning.value = false
                callback = null
            }
        }
        try {
            scanner.startScan(filters, settings, cb)
        } catch (e: SecurityException) {
            Log.w(TAG, "scan refused: missing permission")
            _error.value = ScanCallback.SCAN_FAILED_INTERNAL_ERROR
            return
        }
        callback = cb
        _scanning.value = true
        stopJob = scope.launch {
            delay(durationMs)
            stop()
        }
    }

    fun stop() {
        stopJob?.cancel()
        stopJob = null
        val cb = callback ?: return
        callback = null
        _scanning.value = false
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {
        }
    }

    private fun onResult(result: ScanResult) {
        val address = result.device.address
        val name = result.scanRecord?.deviceName
            ?: runCatching { result.device.name }.getOrNull()
            ?: ""
        val item = FoundIphone(address, name, result.rssi, SystemClock.elapsedRealtime())
        _found.value = (_found.value.filterNot { it.address == address } + item).sortedByDescending { it.rssi }
    }

    private companion object {
        const val SCAN_DURATION_MS = 60_000L
    }
}
