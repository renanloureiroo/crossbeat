package dev.crossbeat.wear.link

import android.annotation.SuppressLint
import android.content.Context
import dev.crossbeat.wear.ams.AmsClient
import dev.crossbeat.wear.ancs.AncsClient
import dev.crossbeat.wear.ancs.AppNameStore
import dev.crossbeat.wear.channel.GattCrossbeatChannel
import dev.crossbeat.wear.media.IphoneMediaSession
import dev.crossbeat.wear.media.MediaTileService
import dev.crossbeat.wear.notify.IphoneNotificationPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Process-wide objects of the iPhone link (spec 002). They hold only the application context. Built by [dev.crossbeat.wear.channel.ChannelFactory]
 * during `AppGraph.init`, so everything here exists before any component runs.
 */
@SuppressLint("StaticFieldLeak")
object LinkModule {
    lateinit var store: PairingStore
        private set
    lateinit var scanner: IphoneScanner
        private set
    lateinit var controller: LinkController
        private set
    lateinit var ancs: AncsClient
        private set
    lateinit var ams: AmsClient
        private set
    lateinit var channel: GattCrossbeatChannel
        private set
    lateinit var presenter: IphoneNotificationPresenter
        private set

    /** The iPhone music as a system media session (spec 006, FR-009). */
    lateinit var mediaSession: IphoneMediaSession
        private set

    @Volatile
    private var initialized = false

    @OptIn(FlowPreview::class)
    @Synchronized
    fun init(context: Context, scope: CoroutineScope) {
        if (initialized) return
        val app = context.applicationContext
        store = PairingStore(app)
        scanner = IphoneScanner(app, scope)
        presenter = IphoneNotificationPresenter(app)
        ancs = AncsClient(store, AppNameStore(app, scope), presenter)
        ams = AmsClient()
        mediaSession = IphoneMediaSession(app, scope) { ams.send(it) }
        channel = GattCrossbeatChannel(app)
        controller = LinkController(app, store, listOf(ancs, ams, channel))
        ancs.onReconnectRequested = { controller.reconnect() }
        controller.onUnpaired = { ancs.clearAll() }
        // UIDs are only valid within one ANCS session: notifications left by a previous process
        // cannot be acted on. iOS sends them again (PreExisting, silently) when the link is up.
        presenter.cancelAll()
        initialized = true

        // The tile shows the track and play/pause: refresh it when they change.
        scope.launch {
            ams.state
                .map { Triple(it.title, it.artist, it.isPlaying) }
                .distinctUntilChanged()
                .drop(1)
                .debounce(TILE_DEBOUNCE_MS)
                .collect { MediaTileService.requestUpdate(app) }
        }

        // The system media controls follow the AMS state; it resets when the link drops, which
        // releases the session. The session is only touched on the main thread.
        scope.launch(Dispatchers.Main) { ams.state.collect { mediaSession.render(it) } }
    }

    private const val TILE_DEBOUNCE_MS = 500L
}
