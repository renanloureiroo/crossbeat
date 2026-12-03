package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import androidx.core.content.ContextCompat
import dev.crossbeat.probe.log.EventLog

/**
 * Bond with the iPhone (research.md R5). The peer address (data-model.md →
 * Link com o iPhone.peer) is stored only on the watch, in private preferences.
 */
@SuppressLint("MissingPermission")
class BondManager(
    private val context: Context,
    private val handler: Handler,
    private val listener: Listener,
) {
    interface Listener {
        fun onBonded(device: BluetoothDevice)
        fun onPairingFailed(reason: String)
        fun onBondRemoved()
    }

    private val prefs = context.getSharedPreferences("link", Context.MODE_PRIVATE)

    /** Device we are currently bonding with (address may be a resolvable private address). */
    private var pending: BluetoothDevice? = null

    /** Address of the Android phone, so its bond events are never taken for the iPhone's. */
    var companionAddress: String? = null

    val peerAddress: String? get() = prefs.getString(KEY_PEER, null)

    private fun savePeer(address: String) = prefs.edit().putString(KEY_PEER, address).apply()

    fun forgetPeer() = prefs.edit().remove(KEY_PEER).apply()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
            val previous = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR)
            // Hidden extra; present on AOSP. Reason codes are UNBOND_REASON_* (1 = auth failed, 2 = rejected,
            // 3 = canceled, 4 = remote down, 6 = timeout, 8 = remote canceled, 9 = removed).
            val reason = intent.getIntExtra("android.bluetooth.device.extra.REASON", -1)
            handler.post { onBondChange(device, state, previous, reason) }
        }
    }

    fun register() {
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    fun unregister() {
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun isOurs(device: BluetoothDevice): Boolean {
        if (device.address == companionAddress) return false
        return device.address == peerAddress || device.address == pending?.address
    }

    private fun onBondChange(device: BluetoothDevice, state: Int, previous: Int, reason: Int) {
        if (!isOurs(device)) return
        EventLog.write("bond_state", mapOf("state" to wire(state), "previous" to wire(previous)))
        when {
            state == BluetoothDevice.BOND_BONDED -> {
                pending = null
                savePeer(device.address)
                listener.onBonded(device)
            }
            state == BluetoothDevice.BOND_NONE && previous == BluetoothDevice.BOND_BONDING -> {
                pending = null
                val r = if (reason >= 0) "unbond-reason-$reason" else ""
                EventLog.write("pairing_failed", mapOf("reason" to r))
                listener.onPairingFailed(r)
            }
            state == BluetoothDevice.BOND_NONE && previous == BluetoothDevice.BOND_BONDED -> {
                listener.onBondRemoved()
            }
        }
    }

    fun isBonded(device: BluetoothDevice): Boolean = device.bondState == BluetoothDevice.BOND_BONDED

    /** Starts pairing unless the device is already bonded or bonding. Returns true if a bond is in progress. */
    fun ensureBond(device: BluetoothDevice): Boolean {
        when (device.bondState) {
            BluetoothDevice.BOND_BONDED -> return false
            BluetoothDevice.BOND_BONDING -> {
                pending = device
                return true
            }
        }
        pending = device
        return device.createBond()
    }

    private fun wire(state: Int) = when (state) {
        BluetoothDevice.BOND_NONE -> "none"
        BluetoothDevice.BOND_BONDING -> "bonding"
        BluetoothDevice.BOND_BONDED -> "bonded"
        else -> "unknown"
    }

    companion object {
        private const val KEY_PEER = "peer"
    }
}
