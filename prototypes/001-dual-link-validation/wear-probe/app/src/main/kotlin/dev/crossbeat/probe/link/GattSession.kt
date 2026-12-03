package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Handler
import android.util.Log
import dev.crossbeat.probe.ancs.AttributeFetcher
import dev.crossbeat.probe.ancs.NotificationSourceParser
import dev.crossbeat.probe.log.EventLog

/**
 * GATT client over one connection to the iPhone, shared by both forms
 * (contracts/ble-link.md → Sequência comum depois de conectar):
 *
 * 1. discover services (ANCS may be missing);
 * 2. without a bond, start pairing;
 * 3. once bonded, wait 1 s and rediscover, up to 3 attempts every 2 s;
 * 4. subscribe Service Changed, Data Source and, last, Notification Source;
 * 5. Notification Source subscribed = link ready.
 *
 * All callbacks are re-posted to [handler]; every method must run on it.
 */
@SuppressLint("MissingPermission")
class GattSession(
    private val context: Context,
    private val handler: Handler,
    val device: BluetoothDevice,
    private val role: LinkRole,
    private val machine: LinkStateMachine,
    private val bonds: BondManager,
    private val listener: Listener,
) {
    interface Listener {
        /** The session is over (link dropped or failed); [status] is the GATT status, -1 if none. */
        fun onSessionClosed(session: GattSession, reason: String, status: Int)
    }

    private var gatt: BluetoothGatt? = null
    private var closed = false
    private var mtu = 23
    private var discoveryAttempts = 0
    private var bondRequested = false
    private val ops = ArrayDeque<() -> Boolean>()
    private var opRunning = false
    private var controlPoint: BluetoothGattCharacteristic? = null

    private val fetcher = AttributeFetcher(handler) { value -> writeControlPoint(value) }

    fun connect(autoConnect: Boolean) {
        gatt = device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
        if (gatt == null) close("connect-gatt-null", -1)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post { onConnectionState(status, newState) }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            handler.post {
                if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu
                afterConnect()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post { onDiscovered(status) }
        }

        override fun onServiceChanged(g: BluetoothGatt) {
            handler.post { rediscover("service-changed") }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            handler.post { onSubscribed(d.characteristic.uuid, status) }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                if (c.uuid == BleIds.ANCS_CONTROL_POINT) fetcher.onControlPointWritten(status)
                opDone()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.copyOf()
            handler.post { onNotify(c.uuid, copy) }
        }
    }

    private fun onConnectionState(status: Int, newState: Int) {
        if (closed) return
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                if (machine.state != LinkState.CONNECTED) machine.connected(role)
                if (gatt?.requestMtu(REQUESTED_MTU) != true) afterConnect()
            }
            BluetoothProfile.STATE_DISCONNECTED -> close("gatt-status-$status", status)
        }
    }

    /** Step 2: bond first when there is none; otherwise go straight to discovery. */
    private fun afterConnect() {
        if (closed) return
        if (bonds.isBonded(device)) {
            discover(first = true)
        } else if (!bondRequested) {
            bondRequested = true
            machine.bonding()
            if (!bonds.ensureBond(device)) close("create-bond-failed", -1)
        }
    }

    /** Called by the controller when [BondManager] reports the bond for this device. */
    fun onBonded() {
        if (closed) return
        machine.bonded()
        handler.postDelayed({ discover(first = true) }, BOND_SETTLE_MS)
    }

    private fun discover(first: Boolean) {
        if (closed) return
        if (first) discoveryAttempts = 0
        discoveryAttempts++
        if (gatt?.discoverServices() != true) close("discover-failed", -1)
    }

    private fun rediscover(why: String) {
        Log.i(EventLog.TAG, "rediscover: $why")
        ops.clear()
        opRunning = false
        fetcher.reset()
        discover(first = true)
    }

    private fun onDiscovered(status: Int) {
        if (closed) return
        val g = gatt ?: return
        val ancs = if (status == BluetoothGatt.GATT_SUCCESS) g.getService(BleIds.ANCS_SERVICE) else null
        if (ancs == null) {
            if (!bonds.isBonded(device) && !bondRequested) {
                afterConnect()
            } else if (discoveryAttempts < DISCOVERY_ATTEMPTS) {
                handler.postDelayed({ discover(first = false) }, DISCOVERY_RETRY_MS)
            } else {
                close("ancs-not-found", -1)
            }
            return
        }
        val ns = ancs.getCharacteristic(BleIds.ANCS_NOTIFICATION_SOURCE)
        val ds = ancs.getCharacteristic(BleIds.ANCS_DATA_SOURCE)
        controlPoint = ancs.getCharacteristic(BleIds.ANCS_CONTROL_POINT)
        if (ns == null || ds == null || controlPoint == null) {
            close("ancs-incomplete", -1)
            return
        }
        // Step 4: Service Changed, then Data Source, then Notification Source (last).
        g.getService(BleIds.GATT_SERVICE)?.getCharacteristic(BleIds.SERVICE_CHANGED)?.let { sc ->
            enqueue { subscribe(sc, indicate = true) }
        }
        enqueue { subscribe(ds, indicate = false) }
        enqueue { subscribe(ns, indicate = false) }
    }

    private fun subscribe(c: BluetoothGattCharacteristic, indicate: Boolean): Boolean {
        val g = gatt ?: return false
        val d = c.getDescriptor(BleIds.CCCD) ?: return false
        g.setCharacteristicNotification(c, true)
        val value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
    }

    private fun onSubscribed(uuid: java.util.UUID, status: Int) {
        if (closed) return
        opDone()
        when (uuid) {
            // The Android stack also handles Service Changed itself; a failure here is not fatal.
            BleIds.SERVICE_CHANGED -> Unit
            BleIds.ANCS_DATA_SOURCE -> if (status != BluetoothGatt.GATT_SUCCESS) close("subscribe-ds-status-$status", status)
            BleIds.ANCS_NOTIFICATION_SOURCE -> {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    close("subscribe-ns-status-$status", status)
                } else if (machine.state != LinkState.READY) {
                    machine.ready(mtu)
                }
            }
        }
    }

    private fun onNotify(uuid: java.util.UUID, value: ByteArray) {
        if (closed) return
        when (uuid) {
            BleIds.ANCS_NOTIFICATION_SOURCE -> {
                val event = NotificationSourceParser.handle(value) ?: return
                if (event.event == "added") fetcher.request(event.uid)
            }
            BleIds.ANCS_DATA_SOURCE -> fetcher.onDataSource(value)
            BleIds.SERVICE_CHANGED -> rediscover("service-changed-indication")
        }
    }

    private fun writeControlPoint(value: ByteArray): Boolean {
        val cp = controlPoint ?: return false
        enqueue {
            gatt?.writeCharacteristic(cp, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        }
        return true
    }

    // Serial GATT operation queue: Android allows one outstanding operation at a time.
    private fun enqueue(op: () -> Boolean) {
        ops.addLast(op)
        runNext()
    }

    private fun runNext() {
        while (!opRunning && !closed) {
            val op = ops.removeFirstOrNull() ?: return
            opRunning = op()
            if (!opRunning) Log.w(EventLog.TAG, "gatt op not started")
        }
    }

    private fun opDone() {
        opRunning = false
        runNext()
    }

    /** Ends the session (idempotent) and tells the controller. */
    fun close(reason: String, status: Int) {
        if (closed) return
        closed = true
        ops.clear()
        fetcher.reset()
        // Delayed runnables of this session check `closed`, so the shared handler is left alone.
        gatt?.let {
            try {
                it.disconnect()
                it.close()
            } catch (_: Exception) {
            }
        }
        gatt = null
        listener.onSessionClosed(this, reason, status)
    }

    /** Closes without notifying (developer stop, adapter off handled by the controller). */
    fun closeSilently() {
        if (closed) return
        closed = true
        ops.clear()
        fetcher.reset()
        gatt?.let {
            try {
                it.disconnect()
                it.close()
            } catch (_: Exception) {
            }
        }
        gatt = null
    }

    companion object {
        private const val REQUESTED_MTU = 185
        private const val BOND_SETTLE_MS = 1_000L
        private const val DISCOVERY_RETRY_MS = 2_000L
        private const val DISCOVERY_ATTEMPTS = 3
    }
}
