package dev.crossbeat.wear.extras

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dev.crossbeat.protocol.v1.AppCatalog
import dev.crossbeat.protocol.v1.CameraPreview
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.DeviceStatus
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.NotificationFilter
import dev.crossbeat.wear.AppGraph
import dev.crossbeat.wear.channel.ChannelState
import dev.crossbeat.wear.link.LinkStatusBus
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Wires the extras (spec 005) to [AppGraph.channel]: FindDevice, CameraState, ContactsList,
 * NotificationFilter and DeviceStatus in; DeviceStatus and AppCatalog out. Also keeps the two
 * complications and the "Buscar iPhone" tile up to date. Started from Application.onCreate; idempotent.
 */
object ExtrasModule {
    private val started = AtomicBoolean(false)

    private val _channelState = MutableStateFlow<ChannelState>(ChannelState.Unavailable)

    /** Channel state for the screens (Unavailable until [start]). */
    val channelState: StateFlow<ChannelState> = _channelState

    @Volatile private var engine: ExtrasEngine? = null

    /** "Buscar iPhone" state, shared by the screen and the incoming dispatcher. */
    val findPhone: FindPhoneController by lazy { FindPhoneController(AppGraph.scope, ::send) }

    @Volatile private var lastWatchBattery: DeviceStatus? = null

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        val scope = AppGraph.scope
        val channel = AppGraph.channel

        AppFilterStore.init(app, scope)
        ContactsStore.init(app, scope)
        PeerStatus.init(app, scope)
        FindWatchAlarm.createChannel(app)

        val engine = ExtrasEngine(channel, scope, AndroidExtrasHost(app, scope))
        this.engine = engine
        scope.launch { channel.state.collect { _channelState.value = it } }
        engine.start()
        registerBatteryReceiver(app, engine)

        scope.launch { PeerStatus.battery.collect { ComplicationUpdates.requestPhoneBattery(app) } }
        scope.launch { LinkStatusBus.summary.collect { ComplicationUpdates.requestLinkStatus(app) } }
        // The "Buscar iPhone" tile follows the ringing and the session with the iPhone. The first
        // value is requested too: the system keeps the layout a previous process left.
        scope.launch {
            combine(findPhone.ringing, channelState) { ringing, state ->
                findPhoneTileState(featureAvailability(state, Capability.CAPABILITY_FIND_DEVICE), ringing)
            }
                .distinctUntilChanged()
                .collect { FindPhoneTileService.requestUpdate(app) }
        }
    }

    /** Sends [envelope] to the iPhone. False if the module is not started or the send failed. */
    suspend fun send(envelope: Envelope): Boolean = engine?.send(envelope) ?: false

    /** Fire-and-forget send on the process scope (survives the calling screen). */
    fun launchSend(envelope: Envelope) {
        AppGraph.scope.launch { send(envelope) }
    }

    /** Sends the current AppCatalog if the session is Ready with the filter capability. */
    fun publishCatalog() {
        val engine = engine ?: return
        AppGraph.scope.launch { engine.publishCatalog() }
    }

    /** Mutes or unmutes [appId] from the watch, then sends the AppCatalog (the iPhone mirrors). */
    fun setMuted(appId: String, muted: Boolean) {
        AppGraph.scope.launch {
            if (AppFilterStore.update { it.withMuted(appId, muted) }) engine?.publishCatalog()
        }
    }

    private fun registerBatteryReceiver(context: Context, engine: ExtrasEngine) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val status = deviceStatusFromBatteryIntent(intent) ?: return
                lastWatchBattery = status
                engine.onWatchBattery(status)
            }
        }
        val sticky = ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        deviceStatusFromBatteryIntent(sticky)?.let { lastWatchBattery = it }
    }

    private class AndroidExtrasHost(
        private val context: Context,
        private val scope: CoroutineScope,
    ) : ExtrasHost {
        override fun watchBattery(): DeviceStatus? =
            lastWatchBattery ?: deviceStatusFromBatteryIntent(
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)),
            )

        override suspend fun catalog(): AppCatalog {
            AppFilterStore.awaitLoaded()
            return AppFilterStore.state.value.toCatalog()
        }

        override fun onFindDevice(ring: Boolean) {
            scope.launch(Dispatchers.Main) {
                if (ring) {
                    FindWatchAlarm.start(context)
                } else {
                    FindWatchAlarm.stop()
                    // The iPhone also uses ring = false to say it stopped ringing itself.
                    findPhone.reset()
                }
            }
        }

        override fun onCameraState(state: CameraState) = CameraRemote.update(state)

        override fun onCameraPreview(preview: CameraPreview) = CameraRemote.onPreview(preview, scope)

        override suspend fun onContacts(contacts: List<Contact>) = ContactsStore.replace(contacts)

        override suspend fun onNotificationFilter(filter: NotificationFilter) {
            AppFilterStore.update { it.applying(filter) }
        }

        override suspend fun onPeerStatus(status: DeviceStatus) = PeerStatus.update(status)

        override fun onSessionEnded() {
            CameraRemote.clear()
            findPhone.reset()
        }
    }
}
