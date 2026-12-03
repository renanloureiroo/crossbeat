package dev.crossbeat.wear.extras

import android.util.Log
import dev.crossbeat.protocol.v1.AppCatalog
import dev.crossbeat.protocol.v1.CameraPreview
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.DeviceStatus
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.NotificationFilter
import dev.crossbeat.wear.channel.ChannelState
import dev.crossbeat.wear.channel.CrossbeatChannel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Side effects of the extras, implemented by [ExtrasModule] on Android and by fakes in tests. */
interface ExtrasHost {
    /** Current watch battery, or null if unknown. */
    fun watchBattery(): DeviceStatus?

    /** Current app catalog (waits for the filter store to load). */
    suspend fun catalog(): AppCatalog

    fun onFindDevice(ring: Boolean)

    fun onCameraState(state: CameraState)

    /** One live preview frame of the Crossbeat camera (best effort, may arrive out of order). */
    fun onCameraPreview(preview: CameraPreview)

    /** A complete contact list arrived (all pages, up to the one with `last = true`). */
    suspend fun onContacts(contacts: List<Contact>)

    suspend fun onNotificationFilter(filter: NotificationFilter)

    suspend fun onPeerStatus(status: DeviceStatus)

    /** The Crossbeat session ended (link down or service gone). */
    fun onSessionEnded()
}

/**
 * Connects the extras to the [CrossbeatChannel]: sends DeviceStatus/AppCatalog at session start,
 * reports battery changes, and dispatches incoming extras messages to the [host].
 */
class ExtrasEngine(
    private val channel: CrossbeatChannel,
    private val scope: CoroutineScope,
    private val host: ExtrasHost,
) {
    private val batteryMutex = Mutex()
    private var lastSentBattery: DeviceStatus? = null

    private val contactsMutex = Mutex()
    private val contacts = ContactsAccumulator()

    val state get() = channel.state

    fun start() {
        scope.launch {
            var wasReady = false
            channel.state.collect { state ->
                val ready = state is ChannelState.Ready
                if (ready && !wasReady) onSessionReady()
                if (!ready && wasReady) onSessionLost()
                wasReady = ready
            }
        }
        scope.launch {
            channel.incoming.collect { envelope ->
                try {
                    dispatch(envelope)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to handle an incoming extras message", e)
                }
            }
        }
    }

    suspend fun send(envelope: Envelope): Boolean = channel.send(envelope)

    /** Sends the catalog if the session is Ready and the filter capability was negotiated. */
    suspend fun publishCatalog(): Boolean {
        val state = channel.state.value
        if (state !is ChannelState.Ready) return false
        if (Capability.CAPABILITY_NOTIFICATION_FILTER !in state.capabilities) return false
        return channel.send(Envelope(app_catalog = host.catalog()))
    }

    /** Called for every battery broadcast; only meaningful changes are sent (FR-006). */
    fun onWatchBattery(status: DeviceStatus) {
        scope.launch { reportBattery(status, force = false) }
    }

    private suspend fun onSessionReady() {
        contactsMutex.withLock { contacts.reset() }
        batteryMutex.withLock { lastSentBattery = null }
        host.watchBattery()?.let { reportBattery(it, force = true) }
        publishCatalog()
    }

    private suspend fun onSessionLost() {
        contactsMutex.withLock { contacts.reset() }
        batteryMutex.withLock { lastSentBattery = null }
        host.onSessionEnded()
    }

    private suspend fun reportBattery(status: DeviceStatus, force: Boolean) {
        batteryMutex.withLock {
            if (channel.state.value !is ChannelState.Ready) return
            if (!force && !BatteryReportPolicy.shouldSend(lastSentBattery, status)) return
            if (channel.send(Envelope(device_status = status))) lastSentBattery = status
        }
    }

    internal suspend fun dispatch(envelope: Envelope) {
        envelope.find_device?.let { host.onFindDevice(it.ring) }
        envelope.camera_state?.let { host.onCameraState(it) }
        envelope.camera_preview?.let { host.onCameraPreview(it) }
        envelope.contacts_list?.let { page ->
            val complete = contactsMutex.withLock { contacts.add(page) }
            if (complete != null) host.onContacts(complete)
        }
        envelope.notification_filter?.let {
            host.onNotificationFilter(it)
            // The watch owns the list: answer with the state it actually applied (docs/protocolo.md).
            publishCatalog()
        }
        envelope.device_status?.let { host.onPeerStatus(it) }
    }

    private companion object {
        const val TAG = "ExtrasEngine"
    }
}
