package dev.crossbeat.wear.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.MainThread
import androidx.annotation.StringRes
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.RemoteCommand
import dev.crossbeat.wear.link.TAG
import dev.crossbeat.wear.ui.MainActivity
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The iPhone music as a system media session (spec 006, FR-009), so the media controls of
 * Wear OS itself (media app, ongoing media, hardware and system volume) drive the iPhone.
 *
 * While the link is up and iOS reports a player ([MediaSessionMapper.snapshot] is not null), an
 * active [MediaSession] carries the track, the playback state with only the actions iOS
 * advertised, and a remote volume that sends VolumeUp / VolumeDown. A `MediaStyle` notification
 * bound to the session token goes with it. Both go away when the link drops or the player ends.
 *
 * It lives in the app process, which the link foreground service (`connectedDevice`) keeps
 * alive. The watch plays no audio, so there is no `mediaPlayback` foreground service: a media
 * session and its notification need none.
 *
 * Nothing here is written to disk and no track data is logged.
 */
class IphoneMediaSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val send: suspend (RemoteCommand) -> Boolean,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private var session: MediaSession? = null
    private var volumeProvider: VolumeProvider? = null
    private var volumeAdjustable = false
    private var receiverRegistered = false

    /** Last state given to [render]; the callbacks map their controls against it. */
    private var current = MediaState()

    /** Last playback update of iOS and when it arrived, so the position keeps advancing right. */
    private var playbackKey: Triple<Any, Float, Double>? = null
    private var playbackAt = 0L

    private var applyPending = false
    private val applyLater = Runnable {
        applyPending = false
        apply()
    }

    init {
        createChannel()
        // A notification left by a previous process has no session behind it.
        notifications.cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
    }

    /**
     * Shows [state]: creates, updates or releases the session and its notification. AMS sends
     * one update per attribute, so updates to a live session are coalesced for [COALESCE_MS].
     */
    @MainThread
    fun render(state: MediaState) {
        val key = Triple<Any, Float, Double>(state.playback, state.rate, state.elapsedSeconds)
        if (key != playbackKey) {
            playbackKey = key
            playbackAt = SystemClock.elapsedRealtime()
        }
        current = state
        when {
            !MediaSessionMapper.hasPlayer(state) -> release()
            session == null -> apply()
            !applyPending -> {
                applyPending = true
                handler.postDelayed(applyLater, COALESCE_MS)
            }
        }
    }

    private fun apply() {
        val snapshot = MediaSessionMapper.snapshot(current) ?: return release()
        val session = session ?: open()
        session.setMetadata(metadata(snapshot.metadata))
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(snapshot.playback.actions)
                .setState(snapshot.playback.state, snapshot.playback.positionMs, snapshot.playback.speed, playbackAt)
                .build(),
        )
        applyVolume(session, snapshot.volume)
        if (!session.isActive) session.isActive = true
        postNotification(session, snapshot)
    }

    private fun open(): MediaSession {
        val session = MediaSession(context, SESSION_TAG)
        session.setCallback(callback, handler)
        session.setSessionActivity(openMediaScreen())
        if (!receiverRegistered) {
            val filter = IntentFilter().apply { TransportControl.entries.forEach { addAction(actionOf(it)) } }
            context.registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        this.session = session
        return session
    }

    private fun release() {
        handler.removeCallbacks(applyLater)
        applyPending = false
        notifications.cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
        val session = session ?: return
        this.session = null
        volumeProvider = null
        session.isActive = false
        session.release()
        if (receiverRegistered) {
            context.unregisterReceiver(actionReceiver)
            receiverRegistered = false
        }
    }

    private fun metadata(m: SessionMetadata): MediaMetadata {
        val b = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, m.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, m.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, m.album)
        m.durationMs?.let { b.putLong(MediaMetadata.METADATA_KEY_DURATION, it) }
        return b.build()
    }

    /**
     * Remote playback: the system volume UI and the hardware keys reach [onAdjust] instead of
     * changing the watch volume. A new provider is needed only when the control type changes.
     */
    private fun applyVolume(session: MediaSession, volume: SessionVolume) {
        val provider = volumeProvider
        if (provider != null && volumeAdjustable == volume.adjustable) {
            provider.currentVolume = volume.current
            return
        }
        val control = if (volume.adjustable) VolumeProvider.VOLUME_CONTROL_RELATIVE else VolumeProvider.VOLUME_CONTROL_FIXED
        val created = object : VolumeProvider(control, volume.max, volume.current) {
            override fun onAdjustVolume(direction: Int) = onAdjust(direction)
        }
        volumeProvider = created
        volumeAdjustable = volume.adjustable
        session.setPlaybackToRemote(created)
    }

    private fun onAdjust(direction: Int) {
        sendCommand(MediaSessionMapper.volumeCommand(direction, current.commands))
    }

    private fun onControl(control: TransportControl) {
        sendCommand(MediaSessionMapper.commandFor(control, current))
    }

    private fun sendCommand(command: RemoteCommand?) {
        if (command == null) return
        scope.launch {
            val sent = withTimeoutOrNull(COMMAND_TIMEOUT_MS) { send(command) } ?: false
            if (!sent) Log.w(TAG, "media session: command $command not sent")
        }
    }

    private val callback = object : MediaSession.Callback() {
        override fun onPlay() = onControl(TransportControl.Play)
        override fun onPause() = onControl(TransportControl.Pause)
        override fun onSkipToNext() = onControl(TransportControl.Next)
        override fun onSkipToPrevious() = onControl(TransportControl.Previous)
    }

    /** Buttons of the notification itself; the system media controls use the session callback. */
    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            TransportControl.entries.firstOrNull { actionOf(it) == intent.action }?.let(::onControl)
        }
    }

    private fun postNotification(session: MediaSession, snapshot: MediaSessionSnapshot) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val state = current
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_crossbeat)
            .setColor(CrossbeatColors.BlueArgb)
            .setContentTitle(snapshot.metadata.title)
            .setContentText(snapshot.metadata.artist)
            .setSubText(snapshot.metadata.album.ifBlank { null })
            .setContentIntent(openMediaScreen())
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(snapshot.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        val compact = ArrayList<Int>()
        var count = 0
        fun add(control: TransportControl, @DrawableRes icon: Int, @StringRes label: Int, inCompact: Boolean) {
            if (MediaSessionMapper.commandFor(control, state) == null) return
            if (inCompact) compact += count
            builder.addAction(
                Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(label), actionIntent(control)).build(),
            )
            count++
        }
        add(TransportControl.Previous, R.drawable.ic_skip_previous, R.string.media_previous, inCompact = false)
        when (MediaSessionMapper.toggleControl(state)) {
            TransportControl.Pause -> add(TransportControl.Pause, R.drawable.ic_pause, R.string.media_pause, inCompact = true)
            TransportControl.Play -> add(TransportControl.Play, R.drawable.ic_play, R.string.media_play, inCompact = true)
            else -> Unit
        }
        add(TransportControl.Next, R.drawable.ic_skip_next, R.string.media_next, inCompact = true)
        builder.setStyle(
            Notification.MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(*compact.toIntArray()),
        )
        notifications.notify(NOTIFICATION_TAG, NOTIFICATION_ID, builder.build())
    }

    private fun actionIntent(control: TransportControl): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(actionOf(control)).setPackage(context.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Opens the Crossbeat music screen (volume, and what the system controls do not show). */
    private fun openMediaScreen(): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_iphone_media),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notifications.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "iphone_media"
        private const val SESSION_TAG = "CrossbeatIphoneMedia"

        // Tagged, so it never meets an iPhone notification (their id is the ANCS UID, untagged).
        private const val NOTIFICATION_TAG = "media"
        private const val NOTIFICATION_ID = 1

        /** Distinct from the other PendingIntents to MainActivity, which differ only in extras. */
        private const val REQUEST_OPEN = 2
        private const val COALESCE_MS = 150L
        private const val COMMAND_TIMEOUT_MS = 3_000L

        private fun actionOf(control: TransportControl) = "dev.crossbeat.action.MEDIA_${control.name.uppercase()}"
    }
}
