package dev.crossbeat.wear.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A client of the GATT session (ANCS, AMS, Crossbeat channel). [attach] runs once per
 * connection, in order, after discovery; [detach] runs when the connection is gone.
 */
interface SessionClient {
    /** Subscribes on [session]. [scope] is cancelled when the session ends. */
    suspend fun attach(session: GattSession, scope: CoroutineScope)

    fun detach()
}

/**
 * Owns the link with the iPhone (spec 002 US1, ADR 0005): pairing (scan result → connect →
 * bond), reconnection with `connectGatt(autoConnect = true)` to the bonded address, the setup
 * order on every connection (MTU 247 → discovery → ANCS → AMS → Crossbeat), backoff, bond-lost
 * detection and "Esquecer iPhone".
 *
 * Every state change runs on one link thread, which is also the thread of the GATT callbacks.
 */
@SuppressLint("MissingPermission")
class LinkController(
    private val context: Context,
    private val store: PairingStore,
    /** In setup order: ANCS, AMS, Crossbeat channel. */
    private val clients: List<SessionClient>,
) {
    private val thread = HandlerThread("crossbeat-link").apply { start() }
    private val handler = Handler(thread.looper)
    private val scope = CoroutineScope(
        SupervisorJob() + handler.asCoroutineDispatcher("crossbeat-link") + dev.crossbeat.wear.diag.ErrorLog.coroutineHandler,
    )

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    /** Called on the link thread after "Esquecer iPhone" or a lost bond. */
    var onUnpaired: (() -> Unit)? = null

    private val _state = MutableStateFlow<LinkState>(LinkState.NotPaired())
    val state: StateFlow<LinkState> = _state

    private var started = false
    private var session: GattSession? = null
    private var sessionScope: CoroutineScope? = null
    private var setupJob: Job? = null
    private var reconnectJob: Job? = null

    /** Set while pairing a new iPhone: address and name chosen in the list. */
    private var pairing: Pair<String, String>? = null
    private var pendingBond: CompletableDeferred<Boolean>? = null

    private var pairedAddress: String? = null
    private var authFailures = 0
    private var backoffMs = BACKOFF_MIN_MS
    private var disconnectedSince: Long? = null

    init {
        scope.launch { state.collect { LinkStatusBus.publish(it.summary()) } }
    }

    // ---------------------------------------------------------------- public API (any thread)

    /** Loads the paired iPhone and starts reconnecting. Idempotent (boot, service start, app start). */
    fun start() {
        scope.launch { startInternal() }
    }

    /** Pairs with an iPhone found by [IphoneScanner]. */
    fun pair(address: String, name: String) {
        scope.launch { pairInternal(address, name) }
    }

    /** Removes the bond, clears the store and stops reconnecting (FR-014). */
    fun forget() {
        scope.launch { forgetInternal() }
    }

    /** Drops the current connection and reconnects (used when ANCS needs a fresh link). */
    fun reconnect() {
        scope.launch {
            val s = session ?: return@launch
            if (_state.value !is LinkState.Connected) return@launch
            Log.i(TAG, "reconnect requested")
            endSession(s)
            connectPaired(immediate = true)
        }
    }

    // ---------------------------------------------------------------- internals (link thread)

    private suspend fun startInternal() {
        registerReceivers()
        if (session != null || pairing != null) return
        val paired = store.current()
        if (paired == null) {
            pairedAddress = null
            if (_state.value !is LinkState.NotPaired) _state.value = LinkState.NotPaired()
            return
        }
        pairedAddress = paired.address
        if (paired.bondLost) {
            _state.value = LinkState.BondLost
            return
        }
        connectPaired(immediate = true)
    }

    private fun registerReceivers() {
        if (started) return
        started = true
        ContextCompat.registerReceiver(
            context,
            bondReceiver,
            IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            null,
            handler,
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            context,
            adapterReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            null,
            handler,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private suspend fun pairInternal(address: String, name: String) {
        registerReceivers()
        reconnectJob?.cancel()
        session?.let { endSession(it) }
        pairing = address to name
        authFailures = 0
        backoffMs = BACKOFF_MIN_MS
        _state.value = LinkState.Pairing(name)
        val device = remoteDevice(address) ?: return pairingFailed(PairingError.ConnectionFailed)
        if (!openSession(device, autoConnect = false)) pairingFailed(PairingError.ConnectionFailed)
    }

    private suspend fun forgetInternal() {
        reconnectJob?.cancel()
        session?.let { endSession(it) }
        pairing = null
        pendingBond?.complete(false)
        val address = pairedAddress ?: store.current()?.address
        address?.let { remoteDevice(it) }?.let { removeBond(it) }
        store.clear()
        pairedAddress = null
        authFailures = 0
        disconnectedSince = null
        _state.value = LinkState.NotPaired()
        onUnpaired?.invoke()
        context.stopService(Intent(context, LinkService::class.java))
    }

    /** Connects to the paired iPhone with autoConnect, now or after the current backoff. */
    private fun connectPaired(immediate: Boolean) {
        reconnectJob?.cancel()
        val address = pairedAddress ?: return
        if (adapter?.isEnabled != true) {
            _state.value = LinkState.Disconnected(markDisconnected(), bluetoothOff = true)
            return
        }
        reconnectJob = scope.launch {
            if (!immediate) {
                Log.i(TAG, "reconnect in ${backoffMs}ms")
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(BACKOFF_MAX_MS)
            }
            if (session != null) return@launch
            val device = remoteDevice(address) ?: return@launch
            // autoConnect may stay pending for hours: show "desconectado desde" until it connects.
            _state.value = LinkState.Disconnected(markDisconnected())
            if (!openSession(device, autoConnect = true)) connectPaired(immediate = false)
        }
    }

    private fun openSession(device: BluetoothDevice, autoConnect: Boolean): Boolean {
        val s = GattSession(context, device, autoConnect, handler, sessionListener)
        session = s
        sessionScope = CoroutineScope(
            SupervisorJob(scope.coroutineContext[Job]) + handler.asCoroutineDispatcher() +
                dev.crossbeat.wear.diag.ErrorLog.coroutineHandler,
        )
        if (!s.connect()) {
            endSession(s)
            return false
        }
        return true
    }

    private val sessionListener = object : GattSession.Listener {
        override fun onConnected(session: GattSession) {
            if (session !== this@LinkController.session) return
            Log.i(TAG, "gatt connected")
            if (_state.value !is LinkState.Pairing) _state.value = LinkState.Connecting
            setupJob?.cancel()
            setupJob = sessionScope?.launch { setup(session) }
        }

        override fun onDisconnected(session: GattSession, status: Int) {
            if (session !== this@LinkController.session) return
            onSessionDropped(session, status)
        }

        override fun onServicesChanged(session: GattSession) {
            if (session !== this@LinkController.session) return
            Log.i(TAG, "service changed: running setup again")
            clients.forEach { it.detach() }
            setupJob?.cancel()
            setupJob = sessionScope?.launch { setup(session) }
        }
    }

    /** Per-connection setup (plan.md, "Ordem a cada conexão"). */
    private suspend fun setup(s: GattSession) {
        val mtu = s.requestMtu(GattSession.REQUESTED_MTU)
        Log.i(TAG, "mtu $mtu")

        val pairingNow = pairing
        if (pairingNow != null) {
            if (!bond(s.device)) return pairingFailed(PairingError.Rejected)
            store.save(s.device.address, pairingNow.second, System.currentTimeMillis())
            pairedAddress = s.device.address
            pairing = null
            LinkService.start(context)
            // The encrypted services appear after the bond settles.
            delay(BOND_SETTLE_MS)
        } else if (s.device.address != pairedAddress) {
            store.updateAddress(s.device.address)
            pairedAddress = s.device.address
        }

        if (!discoverWithRetry(s)) {
            if (s.closed) return
            // iOS always has ANCS; it stays hidden only when the link never got encrypted.
            Log.w(TAG, "ANCS not found after discovery")
            onSessionDropped(s, STATUS_NO_ANCS)
            return
        }

        authFailures = 0
        backoffMs = BACKOFF_MIN_MS
        disconnectedSince = null
        _state.value = LinkState.Connected(System.currentTimeMillis())

        val clientScope = sessionScope ?: return
        for (client in clients) {
            if (s.closed) return
            try {
                client.attach(s, clientScope)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "client setup failed: ${client.javaClass.simpleName}", e)
            }
        }
    }

    /** ANCS only shows up once the link is encrypted: discover again a few times if it is missing. */
    private suspend fun discoverWithRetry(s: GattSession): Boolean {
        repeat(DISCOVERY_ATTEMPTS) { attempt ->
            if (s.closed) return false
            if (s.discoverServices() && s.service(BleUuids.ANCS_SERVICE) != null) return true
            if (attempt < DISCOVERY_ATTEMPTS - 1) delay(DISCOVERY_RETRY_MS)
        }
        return false
    }

    /** Creates the bond if needed and waits for the user to accept it on the iPhone. */
    private suspend fun bond(device: BluetoothDevice): Boolean {
        if (device.bondState == BluetoothDevice.BOND_BONDED) return true
        val deferred = CompletableDeferred<Boolean>()
        pendingBond = deferred
        if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) {
            pendingBond = null
            return false
        }
        val result = withTimeoutOrNull(BOND_TIMEOUT_MS) { deferred.await() } ?: false
        pendingBond = null
        return result && device.bondState == BluetoothDevice.BOND_BONDED
    }

    private fun onSessionDropped(s: GattSession, status: Int) {
        val wasConnected = _state.value is LinkState.Connected
        Log.i(TAG, "link down: status $status, wasConnected $wasConnected")
        endSession(s)

        if (pairing != null) {
            pairingFailed(PairingError.ConnectionFailed)
            return
        }
        if (pairedAddress == null) return

        // The bond is gone on the iPhone side: encryption keeps failing on every connection.
        if (!wasConnected && status in AUTH_FAILURE_STATUSES) {
            if (++authFailures >= AUTH_FAILURE_LIMIT) {
                bondLost()
                return
            }
        }
        _state.value = LinkState.Disconnected(markDisconnected())
        connectPaired(immediate = wasConnected)
    }

    private fun pairingFailed(error: PairingError) {
        Log.i(TAG, "pairing failed: $error")
        session?.let { endSession(it) }
        pairing = null
        _state.value = LinkState.NotPaired(error)
    }

    private fun bondLost() {
        Log.i(TAG, "bond lost")
        reconnectJob?.cancel()
        session?.let { endSession(it) }
        _state.value = LinkState.BondLost
        onUnpaired?.invoke()
        scope.launch { store.markBondLost() }
    }

    private fun endSession(s: GattSession) {
        if (session === s) {
            session = null
            setupJob?.cancel()
            setupJob = null
            sessionScope?.cancel()
            sessionScope = null
            clients.forEach { it.detach() }
        }
        s.close()
    }

    private fun markDisconnected(): Long = disconnectedSince ?: System.currentTimeMillis().also { disconnectedSince = it }

    private fun remoteDevice(address: String): BluetoothDevice? =
        try {
            adapter?.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            null
        }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
            val previous = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR)
            val address = device.address
            // Bond events of the Android phone (or anything else) are not ours.
            val ours = address == pairing?.first || address == session?.device?.address || address == pairedAddress
            if (!ours) return
            when {
                state == BluetoothDevice.BOND_BONDED -> pendingBond?.complete(true)
                state == BluetoothDevice.BOND_NONE && previous == BluetoothDevice.BOND_BONDING -> pendingBond?.complete(false)
                state == BluetoothDevice.BOND_NONE && previous == BluetoothDevice.BOND_BONDED &&
                    address == pairedAddress && pairing == null -> bondLost()
            }
        }
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    reconnectJob?.cancel()
                    session?.let { endSession(it) }
                    if (pairing != null) {
                        pairingFailed(PairingError.ConnectionFailed)
                    } else if (pairedAddress != null && _state.value != LinkState.BondLost) {
                        _state.value = LinkState.Disconnected(markDisconnected(), bluetoothOff = true)
                    }
                }
                BluetoothAdapter.STATE_ON -> {
                    if (session == null && pairedAddress != null && _state.value != LinkState.BondLost) {
                        backoffMs = BACKOFF_MIN_MS
                        connectPaired(immediate = true)
                    }
                }
            }
        }
    }

    /**
     * There is no public API to remove a bond; `removeBond` is a hidden method that companion
     * apps have used for years. If it fails the user can still remove it in the settings.
     */
    private fun removeBond(device: BluetoothDevice) {
        try {
            val ok = device.javaClass.getMethod("removeBond").invoke(device) as? Boolean
            Log.i(TAG, "removeBond: $ok")
        } catch (e: Exception) {
            Log.w(TAG, "removeBond unavailable", e)
        }
    }

    private companion object {
        const val BACKOFF_MIN_MS = 2_000L
        const val BACKOFF_MAX_MS = 60_000L
        const val BOND_TIMEOUT_MS = 60_000L
        const val BOND_SETTLE_MS = 1_000L
        const val DISCOVERY_ATTEMPTS = 3
        const val DISCOVERY_RETRY_MS = 2_000L
        const val AUTH_FAILURE_LIMIT = 3
        /** Internal status: connected, but ANCS never appeared (the link was not encrypted). */
        const val STATUS_NO_ANCS = -100

        /**
         * 5 insufficient authentication, 6 PIN or key missing, 137 (0x89) authentication failure,
         * plus [STATUS_NO_ANCS].
         */
        val AUTH_FAILURE_STATUSES = setOf(5, 6, 137, STATUS_NO_ANCS)
    }
}
