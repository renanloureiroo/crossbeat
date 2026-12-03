package dev.crossbeat.wear.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattConnectionSettings
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.util.Log
import dev.crossbeat.wear.link.GattOperationQueue.Kind
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One GATT client connection to the iPhone. Every operation goes through [queue], so ANCS, AMS
 * and the Crossbeat channel can share the connection without overlapping GATT calls.
 *
 * Callbacks run on [handler] (the link thread), which is also where [Listener] is called.
 */
@SuppressLint("MissingPermission")
class GattSession(
    private val context: Context,
    val device: BluetoothDevice,
    private val autoConnect: Boolean,
    private val handler: Handler,
    private val listener: Listener,
) {
    interface Listener {
        fun onConnected(session: GattSession)

        /** The connection is gone; [status] is the GATT status of the drop. */
        fun onDisconnected(session: GattSession, status: Int)

        /** The iPhone changed its GATT database; the setup must run again. */
        fun onServicesChanged(session: GattSession)
    }

    val queue = GattOperationQueue()

    /** ATT_MTU negotiated for this connection (23 until [requestMtu] succeeds). */
    @Volatile
    var mtu: Int = DEFAULT_MTU
        private set

    @Volatile
    var closed: Boolean = false
        private set

    private var gatt: BluetoothGatt? = null
    private val notificationListeners = ConcurrentHashMap<UUID, (ByteArray) -> Unit>()

    /** Opens the connection. Returns false if Android refused it. */
    fun connect(): Boolean {
        gatt = try {
            if (Build.VERSION.SDK_INT >= 37) {
                // Wear OS 7 (Android 17) API: settings object plus an executor on the link thread.
                val settings = BluetoothGattConnectionSettings.Builder()
                    .setAutoConnectEnabled(autoConnect)
                    .setTransport(BluetoothDevice.TRANSPORT_LE)
                    .build()
                device.connectGatt(settings, { r -> handler.post(r) }, callback)
            } else {
                @Suppress("DEPRECATION")
                device.connectGatt(
                    context,
                    autoConnect,
                    callback,
                    BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK,
                    handler,
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "connectGatt refused: missing permission")
            null
        }
        return gatt != null
    }

    fun service(uuid: UUID): BluetoothGattService? = gatt?.getService(uuid)

    suspend fun requestMtu(value: Int): Int {
        val g = gatt ?: return mtu
        queue.execute(Kind.MTU, null) { g.requestMtu(value) }
        return mtu
    }

    suspend fun discoverServices(): Boolean {
        val g = gatt ?: return false
        return queue.execute(Kind.DISCOVER, null) { g.discoverServices() }.ok
    }

    suspend fun read(c: BluetoothGattCharacteristic): GattOperationQueue.Result {
        val g = gatt ?: return CLOSED
        return queue.execute(Kind.READ, c.uuid) { g.readCharacteristic(c) }
    }

    suspend fun write(
        c: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
    ): GattOperationQueue.Result {
        val g = gatt ?: return CLOSED
        return queue.execute(Kind.WRITE, c.uuid) {
            g.writeCharacteristic(c, value, writeType) == BluetoothStatusCodes.SUCCESS
        }
    }

    /** Enables or disables notifications (local flag plus the CCCD write). */
    suspend fun setNotifications(c: BluetoothGattCharacteristic, enable: Boolean): GattOperationQueue.Result {
        val g = gatt ?: return CLOSED
        val cccd = c.getDescriptor(BleUuids.CCCD) ?: return GattOperationQueue.Result(GattOperationQueue.STATUS_NOT_STARTED)
        val value = if (enable) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        return queue.execute(Kind.DESCRIPTOR_WRITE, c.uuid) {
            g.setCharacteristicNotification(c, enable) &&
                g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
        }
    }

    /** Registers the handler of notifications of [characteristic]; it runs on the link thread. */
    fun onNotification(characteristic: UUID, block: (ByteArray) -> Unit) {
        notificationListeners[characteristic] = block
    }

    /** Closes the connection and fails pending operations. Idempotent; no callback follows. */
    fun close() {
        if (closed) return
        closed = true
        queue.close()
        notificationListeners.clear()
        gatt?.let {
            try {
                it.disconnect()
                it.close()
            } catch (_: Exception) {
            }
        }
        gatt = null
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (closed) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> listener.onConnected(this@GattSession)
                BluetoothProfile.STATE_DISCONNECTED -> listener.onDisconnected(this@GattSession, status)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, value: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value
            queue.complete(Kind.MTU, null, status)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            queue.complete(Kind.DISCOVER, null, status)
        }

        override fun onServiceChanged(g: BluetoothGatt) {
            if (!closed) listener.onServicesChanged(this@GattSession)
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            queue.complete(Kind.READ, c.uuid, status, value.copyOf())
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            queue.complete(Kind.WRITE, c.uuid, status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            queue.complete(Kind.DESCRIPTOR_WRITE, d.characteristic.uuid, status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (closed) return
            notificationListeners[c.uuid]?.invoke(value.copyOf())
        }
    }

    companion object {
        const val DEFAULT_MTU = 23
        const val REQUESTED_MTU = 247
        private val CLOSED = GattOperationQueue.Result(GattOperationQueue.STATUS_CLOSED)
    }
}
