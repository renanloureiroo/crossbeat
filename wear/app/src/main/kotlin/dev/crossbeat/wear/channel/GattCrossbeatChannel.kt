package dev.crossbeat.wear.channel

import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.Hello
import dev.crossbeat.wear.link.BleUuids
import dev.crossbeat.wear.link.GattSession
import dev.crossbeat.wear.link.SessionClient
import dev.crossbeat.wear.link.TAG
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [CrossbeatChannel] over the Crossbeat GATT service of the iOS app (docs/protocolo.md, "Sessão"):
 *
 * 1. read `info` and refuse an unknown framing version;
 * 2. enable `tx` notifications;
 * 3. send `Hello` and wait 10 s for the iPhone's; without it the link goes on with ANCS and AMS
 *    only, and the next connection tries again;
 * 4. capabilities in [ChannelState.Ready] are the intersection of both lists.
 *
 * The object lives as long as the process; it attaches to each GATT session as the link comes and
 * goes, so consumers keep the same [state] and [incoming] flows.
 */
class GattCrossbeatChannel(private val context: Context) : CrossbeatChannel, SessionClient {
    private val _state = MutableStateFlow<ChannelState>(ChannelState.Unavailable)
    override val state: StateFlow<ChannelState> = _state

    private val _incoming = MutableSharedFlow<Envelope>(extraBufferCapacity = 64)
    override val incoming: SharedFlow<Envelope> = _incoming

    @Volatile
    private var session: GattSession? = null

    @Volatile
    private var rx: BluetoothGattCharacteristic? = null

    private val reassembler = Reassembler()
    private val sendLock = Mutex()
    private var nextMsgId = 0
    private var peerHello: CompletableDeferred<Hello>? = null

    /** The watch's Hello went out in the current session. */
    @Volatile
    private var helloSent = false

    override suspend fun attach(session: GattSession, scope: CoroutineScope) {
        val service = session.service(BleUuids.CROSSBEAT_SERVICE)
        val info = service?.getCharacteristic(BleUuids.CROSSBEAT_INFO)
        val tx = service?.getCharacteristic(BleUuids.CROSSBEAT_TX)
        val rxChar = service?.getCharacteristic(BleUuids.CROSSBEAT_RX)
        if (info == null || tx == null || rxChar == null) {
            Log.i(TAG, "channel: Crossbeat service not present")
            return
        }
        val infoValue = session.read(info)
        val framingVersion = infoValue.value.getOrNull(0)?.toInt()?.and(0xFF)
        if (!infoValue.ok || framingVersion != Framing.VERSION) {
            Log.w(TAG, "channel: info status ${infoValue.status}, framing $framingVersion")
            return
        }
        synchronized(reassembler) { reassembler.clear() }
        session.onNotification(BleUuids.CROSSBEAT_TX, ::onFrame)
        val sub = session.setNotifications(tx, true)
        if (!sub.ok) {
            Log.w(TAG, "channel: tx subscribe status ${sub.status}")
            return
        }
        this.session = session
        rx = rxChar
        helloSent = false
        _state.value = ChannelState.Handshaking
        scope.launch { handshake(session) }
    }

    override fun detach() {
        session = null
        rx = null
        helloSent = false
        peerHello?.cancel()
        peerHello = null
        synchronized(reassembler) { reassembler.clear() }
        _state.value = ChannelState.Unavailable
    }

    override suspend fun send(envelope: Envelope): Boolean {
        if (_state.value !is ChannelState.Ready) return false
        return write(envelope)
    }

    private suspend fun handshake(s: GattSession) {
        val deferred = CompletableDeferred<Hello>()
        peerHello = deferred
        if (!write(Envelope(hello = localHello()))) {
            Log.w(TAG, "channel: Hello not sent")
            if (session === s) _state.value = ChannelState.Unavailable
            return
        }
        helloSent = true
        val peer = withTimeoutOrNull(HELLO_TIMEOUT_MS) { deferred.await() }
        if (session !== s) return
        peerHello = null
        if (peer == null) {
            // A Hello arriving later still makes the session Ready (onPeerHello).
            Log.i(TAG, "channel: no Hello from the iPhone in ${HELLO_TIMEOUT_MS / 1000} s")
            if (_state.value !is ChannelState.Ready) _state.value = ChannelState.Unavailable
            return
        }
        applyPeerHello(peer)
    }

    /** Recomputes the session from a peer Hello; no common protocol version means Unavailable. */
    private fun applyPeerHello(peer: Hello) {
        if (peer.supported_versions.isNotEmpty() && PROTOCOL_VERSION !in peer.supported_versions) {
            Log.w(TAG, "channel: no common protocol version")
            _state.value = ChannelState.Unavailable
            return
        }
        val common = CAPABILITIES.intersect(peer.capabilities.toSet())
        Log.i(TAG, "channel: ready, capabilities $common")
        _state.value = ChannelState.Ready(
            peerName = peer.device_name,
            peerAppVersion = peer.app_version,
            capabilities = common,
        )
    }

    /** Frames [envelope] and writes one frame at a time, each awaiting onCharacteristicWrite. */
    private suspend fun write(envelope: Envelope): Boolean = sendLock.withLock {
        val s = session ?: return@withLock false
        val c = rx ?: return@withLock false
        val bytes = envelope.copy(protocol_version = PROTOCOL_VERSION).encode()
        val msgId = nextMsgId
        nextMsgId = (nextMsgId + 1) and 0xFFFF
        val frames = try {
            Framing.split(bytes, msgId, s.mtu)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "channel: message too large (${bytes.size} bytes)")
            return@withLock false
        }
        for (frame in frames) {
            val r = s.write(c, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            if (!r.ok) {
                Log.w(TAG, "channel: frame write status ${r.status}")
                return@withLock false
            }
        }
        true
    }

    private fun onFrame(frame: ByteArray) {
        val payload = synchronized(reassembler) { reassembler.accept(frame, SystemClock.elapsedRealtime()) } ?: return
        val envelope = try {
            Envelope.ADAPTER.decode(payload)
        } catch (e: Exception) {
            Log.w(TAG, "channel: undecodable message (${payload.size} bytes)")
            return
        }
        envelope.hello?.let(::onPeerHello)
        if (!_incoming.tryEmit(envelope)) Log.w(TAG, "channel: incoming buffer full, message dropped")
    }

    /**
     * The iPhone may send its Hello at any moment of a session (an answer, a late answer, or
     * unprompted after iOS state restoration while the watch is still subscribed). Each one
     * recomputes [ChannelState.Ready]. The watch's own Hello goes out once per session from
     * [handshake]; once it was sent, there is no new round to wait for.
     */
    private fun onPeerHello(hello: Hello) {
        if (session == null) return
        val pending = peerHello
        if (pending != null && !pending.isCompleted) {
            pending.complete(hello) // handshake() applies it
        } else if (helloSent) {
            applyPeerHello(hello)
        }
        // Otherwise our Hello is about to be sent: handshake() picks the answer up.
    }

    private fun localHello(): Hello = Hello(
        app_version = appVersion(),
        supported_versions = listOf(PROTOCOL_VERSION),
        capabilities = CAPABILITIES.toList(),
        device_name = deviceName(),
    )

    private fun appVersion(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (_: Exception) {
        ""
    }

    private fun deviceName(): String =
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    companion object {
        const val PROTOCOL_VERSION = 1
        const val HELLO_TIMEOUT_MS = 10_000L

        /** Everything the watch implements (specs 003 and 005 consume them). */
        val CAPABILITIES: Set<Capability> = linkedSetOf(
            Capability.CAPABILITY_HEALTH,
            Capability.CAPABILITY_FIND_DEVICE,
            Capability.CAPABILITY_CAMERA,
            Capability.CAPABILITY_CONTACTS,
            Capability.CAPABILITY_NOTIFICATION_FILTER,
        )
    }
}
