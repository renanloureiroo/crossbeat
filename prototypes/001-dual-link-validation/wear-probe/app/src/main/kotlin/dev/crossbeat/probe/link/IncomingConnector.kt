package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler

/**
 * Form A, incoming side (contracts/ble-link.md, research.md R3): a GATT server with no
 * services of its own, opened only to learn about the iPhone's connection. On connect,
 * advertising stops and the controller opens a GATT client (TRANSPORT_LE) on the same
 * device, handing it to [GattSession].
 */
@SuppressLint("MissingPermission")
class IncomingConnector(
    private val context: Context,
    private val handler: Handler,
    private val advertiser: PeripheralAdvertiser,
    private val onIncoming: (BluetoothDevice) -> Unit,
) {
    private val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private var server: BluetoothGattServer? = null
    private var accepting = false

    /** Addresses that must never be taken for the iPhone (the Android phone). */
    var ignoredAddress: String? = null

    /** Bonded peer, when known: the only bonded device accepted. */
    var peerAddress: String? = null

    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            handler.post { onState(device, newState) }
        }
    }

    fun listen() {
        if (server == null) server = manager.openGattServer(context, callback)
        accepting = true
        advertiser.start()
    }

    private fun onState(device: BluetoothDevice, newState: Int) {
        if (newState != BluetoothProfile.STATE_CONNECTED || !accepting) return
        if (device.address == ignoredAddress) return
        // Any other bonded device (the Android phone over LE, earbuds) is not the iPhone.
        if (device.bondState == BluetoothDevice.BOND_BONDED && device.address != peerAddress) return
        accepting = false
        advertiser.stop()
        onIncoming(device)
    }

    fun stop() {
        accepting = false
        advertiser.stop()
        server?.let {
            try {
                it.close()
            } catch (_: Exception) {
            }
        }
        server = null
    }
}
