package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice

/**
 * How the watch looks for the iPhone, per strategy (research.md R7). Every
 * `link_seeking` written here carries the strategy and the watch's link role.
 *
 * | Strategy        | Before the bond                | After a drop, with the bond                  |
 * |-----------------|--------------------------------|----------------------------------------------|
 * | `a-advertise`   | advertise, wait for the iPhone | advertise again, wait for the iPhone         |
 * | `a-outbound`    | advertise, wait for the iPhone | `connectGatt(autoConnect=true)` to the peer  |
 * | `b-autoconnect` | scan for the probe service     | `connectGatt(autoConnect=true)` to the peer  |
 * | `b-scan`        | scan for the probe service     | scan for the probe service or peer address   |
 *
 * It never seeks after `bond_lost`.
 */
@SuppressLint("MissingPermission")
class Reconnector(
    private val adapter: BluetoothAdapter?,
    private val machine: LinkStateMachine,
    private val bonds: BondManager,
    private val incoming: IncomingConnector,
    private val central: CentralConnector,
    /** Opens a GATT client session to [BluetoothDevice] with the given role and autoConnect. */
    private val openSession: (BluetoothDevice, LinkRole, Boolean) -> Unit,
) {
    private fun bondedPeer(): BluetoothDevice? {
        val address = bonds.peerAddress ?: return null
        val device = adapter?.getRemoteDevice(address) ?: return null
        return if (device.bondState == BluetoothDevice.BOND_BONDED) device else null
    }

    /** Starts looking for the iPhone with the configured strategy. */
    fun seek() {
        if (machine.state == LinkState.BOND_LOST) return
        if (adapter?.isEnabled != true) return // resumed on adapter_state on
        stopSeeking()
        val peer = bondedPeer()
        incoming.peerAddress = bonds.peerAddress
        when (machine.strategy) {
            "a-advertise" -> advertise()
            "a-outbound" -> if (peer != null) outbound(peer) else advertise()
            "b-autoconnect" -> if (peer != null) outbound(peer) else scan(null, lowLatency = true)
            "b-scan" -> scan(peer?.address, lowLatency = peer == null)
        }
    }

    private fun advertise() {
        machine.seeking(LinkRole.PERIPHERAL)
        incoming.listen()
    }

    private fun outbound(peer: BluetoothDevice) {
        machine.seeking(LinkRole.CENTRAL)
        openSession(peer, LinkRole.CENTRAL, true)
    }

    private fun scan(peerAddress: String?, lowLatency: Boolean) {
        machine.seeking(LinkRole.CENTRAL)
        central.scan(peerAddress, lowLatency)
    }

    /** Called by [CentralConnector] when the scan finds the iPhone. */
    fun onFound(device: BluetoothDevice) {
        if (machine.state != LinkState.SEEKING) return
        openSession(device, LinkRole.CENTRAL, false)
    }

    fun stopSeeking() {
        incoming.stop()
        central.stop()
    }
}
