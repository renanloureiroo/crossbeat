package dev.crossbeat.wear.ancs

import android.bluetooth.BluetoothGattCharacteristic
import android.util.Log
import dev.crossbeat.wear.extras.AppFilter
import dev.crossbeat.wear.link.BleUuids
import dev.crossbeat.wear.link.GattSession
import dev.crossbeat.wear.link.PairingStore
import dev.crossbeat.wear.link.SessionClient
import dev.crossbeat.wear.link.TAG
import dev.crossbeat.wear.notify.IphoneNotificationPresenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ANCS client (spec 002 US2, FR-004 to FR-007). On every connection it subscribes the Data Source
 * and then the Notification Source, fetches the attributes of each Added/Modified notification
 * (and the app DisplayName once per app), and hands the result to [presenter].
 *
 * iOS asks for the notification-sharing permission only after the bond, so a fresh subscription
 * may stay silent (spec 001 verdict): without events for 60 s the client flags
 * [AncsStatus.NotAuthorized], subscribes again every 15 s and, once, asks for a reconnection.
 *
 * Notification content lives only in memory (FR-015). Logs carry UIDs and categories only.
 */
class AncsClient(
    private val store: PairingStore,
    private val appNames: AppNameStore,
    private val presenter: IphoneNotificationPresenter,
) : SessionClient {
    /** Called (once per link) when re-subscribing did not bring events; the controller reconnects. */
    var onReconnectRequested: (() -> Unit)? = null

    private val _status = MutableStateFlow(AncsStatus.Unavailable)
    val status: StateFlow<AncsStatus> = _status

    private val _notifications = MutableStateFlow<Map<Int, IphoneNotification>>(emptyMap())

    /** Notifications known on the watch, by UID. Used by the call screen to close itself. */
    val notifications: StateFlow<Map<Int, IphoneNotification>> = _notifications

    @Volatile
    private var session: GattSession? = null

    @Volatile
    private var controlPoint: BluetoothGattCharacteristic? = null

    private var events: Channel<NotificationSourceEvent>? = null
    private var assembler: DataSourceAssembler? = null
    private var response: CompletableDeferred<DataSourceResponse?>? = null

    /** UIDs added and not removed during the current session. */
    private val live = HashSet<Int>()
    private var eventSeen = false
    private var reconnectRequested = false

    override suspend fun attach(session: GattSession, scope: CoroutineScope) {
        val service = session.service(BleUuids.ANCS_SERVICE)
        val ns = service?.getCharacteristic(BleUuids.ANCS_NOTIFICATION_SOURCE)
        val ds = service?.getCharacteristic(BleUuids.ANCS_DATA_SOURCE)
        val cp = service?.getCharacteristic(BleUuids.ANCS_CONTROL_POINT)
        if (ns == null || ds == null || cp == null) {
            Log.w(TAG, "ancs: service incomplete")
            _status.value = AncsStatus.Unavailable
            return
        }
        appNames.load()
        this.session = session
        controlPoint = cp
        live.clear()
        eventSeen = false
        val queue = Channel<NotificationSourceEvent>(Channel.UNLIMITED)
        events = queue
        session.onNotification(BleUuids.ANCS_DATA_SOURCE, ::onDataSource)
        session.onNotification(BleUuids.ANCS_NOTIFICATION_SOURCE, ::onNotificationSource)
        scope.launch { worker(session, cp, queue) }

        _status.value = AncsStatus.Subscribing
        // Notifications posted during the previous link; dropped below unless iOS announces them again.
        val stale = _notifications.value.keys.toSet()
        val status = subscribe(session, ds, ns)
        Log.i(TAG, "ancs: subscribe status $status")
        if (status == 0) {
            _status.value = AncsStatus.Waiting
            scope.launch {
                delay(STALE_GRACE_MS)
                dropStale(stale)
            }
        } else if (status in AUTH_STATUSES) {
            _status.value = AncsStatus.NotAuthorized
        }
        scope.launch { watchdog(session, ds, ns, subscribed = status == 0) }
    }

    override fun detach() {
        session = null
        controlPoint = null
        events?.close()
        events = null
        assembler = null
        response?.complete(null)
        response = null
        live.clear()
        _status.value = AncsStatus.Unavailable
        // A call cannot be answered without the link: close its screen and notification.
        val calls = _notifications.value.values.filter { it.isIncomingCall }.map { it.uid }
        if (calls.isNotEmpty()) {
            _notifications.update { it - calls.toSet() }
            calls.forEach(presenter::remove)
        }
    }

    /** Clears everything after "Esquecer iPhone" or a lost bond. */
    fun clearAll() {
        _notifications.value = emptyMap()
        reconnectRequested = false
        presenter.cancelAll()
    }

    /** Sends PerformNotificationAction (FR-007, FR-008). Returns false without a link. */
    suspend fun performAction(uid: Int, action: AncsAction): Boolean {
        val s = session ?: return false
        val cp = controlPoint ?: return false
        val result = s.write(cp, AncsCommands.performNotificationAction(uid, action))
        Log.i(TAG, "ancs: action $action uid ${uid.toLong() and 0xFFFFFFFFL} status ${result.status}")
        return result.ok
    }

    /** Forgets a notification locally (dismissed or answered on the watch). */
    fun forgetLocally(uid: Int) {
        _notifications.update { it - uid }
    }

    private suspend fun subscribe(s: GattSession, ds: BluetoothGattCharacteristic, ns: BluetoothGattCharacteristic): Int {
        val r1 = s.setNotifications(ds, true)
        if (!r1.ok) return r1.status
        return s.setNotifications(ns, true).status
    }

    /** Retries failed subscriptions and detects a silent ANCS (FR-004, FR-013). */
    private suspend fun watchdog(
        s: GattSession,
        ds: BluetoothGattCharacteristic,
        ns: BluetoothGattCharacteristic,
        subscribed: Boolean,
    ) {
        var ok = subscribed
        while (!ok) {
            delay(RETRY_MS)
            if (s.closed) return
            val status = subscribe(s, ds, ns)
            Log.i(TAG, "ancs: subscribe retry status $status")
            ok = status == 0
            if (ok && !eventSeen) _status.value = AncsStatus.Waiting
        }

        delay(SILENCE_MS)
        if (eventSeen || s.closed) return
        if (store.current()?.ancsSeen == true) {
            // Sharing was allowed before; the notification center is just empty.
            _status.value = AncsStatus.Authorized
            return
        }
        _status.value = AncsStatus.NotAuthorized
        var attempts = 0
        while (!eventSeen && !s.closed && attempts < MAX_RESUBSCRIBE) {
            delay(RETRY_MS)
            attempts++
            s.setNotifications(ns, false)
            s.setNotifications(ds, false)
            val status = subscribe(s, ds, ns)
            Log.i(TAG, "ancs: resubscribe $attempts status $status")
            if (attempts == RECONNECT_AFTER && !eventSeen && !reconnectRequested) {
                reconnectRequested = true
                onReconnectRequested?.invoke()
                return
            }
        }
    }

    private fun onNotificationSource(value: ByteArray) {
        val event = NotificationSourceEvent.parse(value) ?: return
        Log.i(TAG, "ancs: event ${event.eventId} uid ${event.uidLong} category ${event.category} flags ${event.flags}")
        if (!eventSeen) {
            eventSeen = true
            _status.value = AncsStatus.Authorized
            session?.let { s -> if (!s.closed) markSeen() }
        }
        if (event.isRemoved) {
            live.remove(event.uid)
            _notifications.update { it - event.uid }
            presenter.remove(event.uid)
        } else {
            live.add(event.uid)
            events?.trySend(event)
        }
    }

    private fun markSeen() {
        // Off the GATT path; DataStore does its own IO.
        dev.crossbeat.wear.AppGraph.scope.launch { store.markAncsSeen() }
    }

    private fun onDataSource(value: ByteArray) {
        val a = assembler ?: return
        val r = a.append(value)
        if (r != null || a.failed) response?.complete(r)
    }

    /** Fetches attributes one notification at a time (one Control Point command in flight). */
    private suspend fun worker(s: GattSession, cp: BluetoothGattCharacteristic, queue: Channel<NotificationSourceEvent>) {
        for (event in queue) {
            if (s.closed || !kotlinx.coroutines.currentCoroutineContext().isActive) return
            if (event.uid !in live) continue // removed before its attributes arrived
            val attrs = request(s, cp, AncsCommands.getNotificationAttributes(event.uid), DataSourceAssembler.forNotification())
                as? DataSourceResponse.NotificationAttributes ?: continue
            if (attrs.uid != event.uid || event.uid !in live) continue

            val appId = attrs.attributes[Ancs.ATTR_APP_IDENTIFIER].orEmpty()
            val appName = appNames.get(appId) ?: fetchAppName(s, cp, appId) ?: appId
            val n = IphoneNotification(
                uid = event.uid,
                category = event.category,
                flags = event.flags,
                appId = appId,
                appName = appName,
                title = attrs.attributes[Ancs.ATTR_TITLE].orEmpty(),
                subtitle = attrs.attributes[Ancs.ATTR_SUBTITLE].orEmpty(),
                message = attrs.attributes[Ancs.ATTR_MESSAGE].orEmpty(),
                positiveLabel = attrs.attributes[Ancs.ATTR_POSITIVE_ACTION_LABEL]
                    ?.takeIf { it.isNotBlank() && event.hasPositiveAction },
                negativeLabel = attrs.attributes[Ancs.ATTR_NEGATIVE_ACTION_LABEL]
                    ?.takeIf { it.isNotBlank() && event.hasNegativeAction },
            )
            if (event.uid !in live) continue
            _notifications.update { it + (n.uid to n) }

            if (appId.isNotEmpty()) AppFilter.onAppSeen(appId, appName)
            if (!n.isIncomingCall && appId.isNotEmpty() && AppFilter.isMuted(appId)) {
                Log.i(TAG, "ancs: uid ${event.uidLong} muted")
                continue
            }
            presenter.show(n, update = event.eventId == Ancs.EVENT_MODIFIED)
        }
    }

    private suspend fun fetchAppName(s: GattSession, cp: BluetoothGattCharacteristic, appId: String): String? {
        if (appId.isEmpty()) return null
        val r = request(s, cp, AncsCommands.getAppAttributes(appId), DataSourceAssembler.forApp())
            as? DataSourceResponse.AppAttributes ?: return null
        val name = r.attributes[Ancs.APP_ATTR_DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: return null
        appNames.put(appId, name)
        return name
    }

    private suspend fun request(
        s: GattSession,
        cp: BluetoothGattCharacteristic,
        command: ByteArray,
        asm: DataSourceAssembler,
    ): DataSourceResponse? {
        val deferred = CompletableDeferred<DataSourceResponse?>()
        assembler = asm
        response = deferred
        try {
            val write = s.write(cp, command)
            if (!write.ok) {
                Log.w(TAG, "ancs: control point status ${write.status}")
                return null
            }
            return withTimeoutOrNull(RESPONSE_TIMEOUT_MS) { deferred.await() }
        } finally {
            if (assembler === asm) assembler = null
            if (response === deferred) response = null
        }
    }

    private fun dropStale(stale: Set<Int>) {
        val gone = stale.filter { it !in live }
        if (gone.isEmpty()) return
        Log.i(TAG, "ancs: dropping ${gone.size} notifications of the previous link")
        _notifications.update { it - gone.toSet() }
        gone.forEach(presenter::remove)
    }

    private companion object {
        const val RETRY_MS = 15_000L
        const val SILENCE_MS = 60_000L
        const val STALE_GRACE_MS = 15_000L
        const val RESPONSE_TIMEOUT_MS = 5_000L
        const val MAX_RESUBSCRIBE = 40
        const val RECONNECT_AFTER = 2

        /** Insufficient authentication, authorization and encryption (plan.md). */
        val AUTH_STATUSES = setOf(5, 8, 15, 137)
    }
}
