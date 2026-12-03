package dev.crossbeat.wear.ams

import android.bluetooth.BluetoothGattCharacteristic
import android.util.Log
import dev.crossbeat.wear.link.BleUuids
import dev.crossbeat.wear.link.GattSession
import dev.crossbeat.wear.link.SessionClient
import dev.crossbeat.wear.link.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * AMS client (spec 002 US4, FR-009): subscribes the Remote Command (available commands) and the
 * Entity Update, registers the Player and Track attributes, and sends remote commands.
 * The state is memory only.
 */
class AmsClient : SessionClient {
    private val _state = MutableStateFlow(MediaState())
    val state: StateFlow<MediaState> = _state

    @Volatile
    private var session: GattSession? = null

    @Volatile
    private var remoteCommand: BluetoothGattCharacteristic? = null

    override suspend fun attach(session: GattSession, scope: CoroutineScope) {
        val service = session.service(BleUuids.AMS_SERVICE)
        val rc = service?.getCharacteristic(BleUuids.AMS_REMOTE_COMMAND)
        val eu = service?.getCharacteristic(BleUuids.AMS_ENTITY_UPDATE)
        if (rc == null || eu == null) {
            Log.i(TAG, "ams: not available")
            return
        }
        session.onNotification(BleUuids.AMS_REMOTE_COMMAND) { value ->
            _state.update { it.copy(commands = RemoteCommand.parseAvailable(value)) }
        }
        session.onNotification(BleUuids.AMS_ENTITY_UPDATE) { value ->
            val update = EntityUpdate.parse(value) ?: return@onNotification
            _state.update { it.apply(update) }
        }
        val rcStatus = session.setNotifications(rc, true).status
        val euStatus = session.setNotifications(eu, true).status
        if (euStatus != 0) {
            Log.w(TAG, "ams: entity update subscribe status $euStatus")
            return
        }
        val player = session.write(eu, Ams.REGISTER_PLAYER).status
        val track = session.write(eu, Ams.REGISTER_TRACK).status
        Log.i(TAG, "ams: subscribed rc=$rcStatus player=$player track=$track")
        this.session = session
        remoteCommand = rc
        _state.update { it.copy(available = true) }
    }

    override fun detach() {
        session = null
        remoteCommand = null
        _state.value = MediaState()
    }

    /** Sends [command]. Returns false without a link or when the write fails. */
    suspend fun send(command: RemoteCommand): Boolean {
        val s = session ?: return false
        val rc = remoteCommand ?: return false
        val result = s.write(rc, command.encode())
        Log.i(TAG, "ams: command $command status ${result.status}")
        return result.ok
    }

    /** True when iOS announced [command] as available (FR-009: only those are shown). */
    fun accepts(command: RemoteCommand): Boolean = command in _state.value.commands
}
