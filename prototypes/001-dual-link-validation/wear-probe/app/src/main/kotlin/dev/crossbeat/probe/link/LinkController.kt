package dev.crossbeat.probe.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import androidx.core.content.ContextCompat
import dev.crossbeat.probe.log.EventLog
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns the link with the iPhone: state machine, bond, both forms and the reconnector.
 * Everything runs on [handler]. The desired link (on/off, topology, strategy) is
 * persisted so the link resumes after a reboot or a process restart (FR-009).
 */
@SuppressLint("MissingPermission")
class LinkController(private val context: Context, private val handler: Handler) {
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val prefs = context.getSharedPreferences("link", Context.MODE_PRIVATE)

    val machine = LinkStateMachine()
    val snapshot: StateFlow<LinkSnapshot> get() = machine.snapshot

    private var session: GattSession? = null
    private var authFailures = 0

    private val bonds = BondManager(context, handler, object : BondManager.Listener {
        override fun onBonded(device: BluetoothDevice) {
            if (machine.state == LinkState.BONDING) session?.onBonded()
        }

        override fun onPairingFailed(reason: String) {
            if (machine.state != LinkState.BONDING) return
            session?.closeSilently()
            session = null
            machine.down("pairing-failed")
            // Lets the developer retry without a pairing dialog loop on the iPhone.
            handler.postDelayed({ resumeIfEnabled() }, PAIRING_RETRY_MS)
        }

        override fun onBondRemoved() = bondLost()
    })

    private val advertiser = PeripheralAdvertiser(context, handler)
    private val incoming = IncomingConnector(context, handler, advertiser) { device -> onIncoming(device) }
    private lateinit var reconnector: Reconnector
    private val central = CentralConnector(context, handler) { device -> reconnector.onFound(device) }

    init {
        reconnector = Reconnector(adapter, machine, bonds, incoming, central) { device, role, auto ->
            openSession(device, role, auto)
        }
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            handler.post {
                when (state) {
                    BluetoothAdapter.STATE_ON -> {
                        EventLog.write("adapter_state", mapOf("state" to "on"))
                        resumeIfEnabled()
                    }
                    BluetoothAdapter.STATE_OFF -> {
                        EventLog.write("adapter_state", mapOf("state" to "off"))
                        session?.closeSilently()
                        session = null
                        reconnector.stopSeeking()
                        machine.down("adapter-off")
                    }
                }
            }
        }
    }

    var companionAddress: String?
        get() = prefs.getString(KEY_COMPANION, null)
        set(value) {
            prefs.edit().putString(KEY_COMPANION, value).apply()
            bonds.companionAddress = value
            incoming.ignoredAddress = value
        }

    val enabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)

    fun register() {
        bonds.companionAddress = companionAddress
        incoming.ignoredAddress = companionAddress
        bonds.register()
        ContextCompat.registerReceiver(
            context,
            adapterReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    fun unregister() {
        bonds.unregister()
        try {
            context.unregisterReceiver(adapterReceiver)
        } catch (_: IllegalArgumentException) {
        }
        stopInternal()
    }

    /** Developer starts form A or B (FR-004). After `bond_lost`, this restarts pairing from scratch. */
    fun start(topology: String, strategy: String) {
        if (machine.state == LinkState.BOND_LOST) bonds.forgetPeer()
        stopInternal()
        prefs.edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_TOPOLOGY, topology)
            .putString(KEY_STRATEGY, strategy)
            .apply()
        machine.configure(topology, strategy)
        authFailures = 0
        reconnector.seek()
    }

    fun stop() {
        prefs.edit().putBoolean(KEY_ENABLED, false).apply()
        stopInternal()
    }

    private fun stopInternal() {
        session?.closeSilently()
        session = null
        reconnector.stopSeeking()
        machine.idle()
    }

    /**
     * Resumes the persisted link (boot, restart, Bluetooth back on). Waits for the
     * adapter: [Reconnector.seek] does nothing while it is off (FR-009, FR-012).
     */
    fun resumeIfEnabled() {
        if (!enabled || session != null) return
        if (machine.state == LinkState.BOND_LOST) return
        machine.configure(prefs.getString(KEY_TOPOLOGY, "B")!!, prefs.getString(KEY_STRATEGY, "b-autoconnect")!!)
        reconnector.seek()
    }

    private fun onIncoming(device: BluetoothDevice) {
        machine.connected(LinkRole.PERIPHERAL)
        openSession(device, LinkRole.PERIPHERAL, false)
    }

    private fun openSession(device: BluetoothDevice, role: LinkRole, autoConnect: Boolean) {
        session?.closeSilently()
        val s = GattSession(context, handler, device, role, machine, bonds, object : GattSession.Listener {
            override fun onSessionClosed(session: GattSession, reason: String, status: Int) {
                onClosed(session, reason, status)
            }
        })
        session = s
        s.connect(autoConnect)
    }

    private fun onClosed(closed: GattSession, reason: String, status: Int) {
        if (session !== closed) return
        session = null
        val wasReady = machine.state == LinkState.READY
        if (wasReady) authFailures = 0
        machine.down(reason)
        // Bond removed on the iPhone side: the watch still has keys, but encryption keeps
        // failing (5 insufficient authentication, 6 key missing, 137 auth failure).
        if (!wasReady && status in AUTH_FAILURE_STATUSES && bonds.peerAddress != null) {
            if (++authFailures >= AUTH_FAILURE_LIMIT) {
                bondLost()
                return
            }
        }
        if (!enabled) return
        handler.postDelayed({ if (session == null && machine.state == LinkState.SEEKING) reconnector.seek() },
            if (wasReady) 0L else FAILURE_BACKOFF_MS)
    }

    private fun bondLost() {
        session?.closeSilently()
        session = null
        reconnector.stopSeeking()
        machine.bondLost()
    }

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_TOPOLOGY = "topology"
        private const val KEY_STRATEGY = "strategy"
        private const val KEY_COMPANION = "companion"
        private const val PAIRING_RETRY_MS = 10_000L
        private const val FAILURE_BACKOFF_MS = 5_000L
        private val AUTH_FAILURE_STATUSES = setOf(5, 6, 137)
        private const val AUTH_FAILURE_LIMIT = 3
    }
}
