package dev.crossbeat.wear.media

import android.media.session.PlaybackState as SessionState
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.PlaybackState
import dev.crossbeat.wear.ams.RemoteCommand
import kotlin.math.roundToInt

/** A transport control asked through the system media session. */
enum class TransportControl { Play, Pause, Next, Previous }

/** Track metadata published on the session. [durationMs] is null when iOS did not report it. */
data class SessionMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long?,
)

/**
 * Playback state published on the session. [state] is an `android.media.session.PlaybackState`
 * state, [actions] a mask of its `ACTION_*` flags and [positionMs] the position iOS reported
 * with its last playback update.
 */
data class SessionPlayback(
    val state: Int,
    val positionMs: Long,
    val speed: Float,
    val actions: Long,
)

/** Remote volume of the session: the watch only nudges the iPhone volume up or down. */
data class SessionVolume(
    /** False when iOS advertised neither volume command: the system volume UI is fixed. */
    val adjustable: Boolean,
    val max: Int,
    val current: Int,
)

/** Everything the system media session shows for one [MediaState]. */
data class MediaSessionSnapshot(
    val metadata: SessionMetadata,
    val playback: SessionPlayback,
    val volume: SessionVolume,
) {
    val isPlaying: Boolean get() = playback.state == SessionState.STATE_PLAYING
}

/**
 * Maps the AMS [MediaState] to the system media session (spec 006, FR-009) and the session's
 * transport controls back to AMS commands. Pure: no session, no notification, no clock.
 */
object MediaSessionMapper {
    /** iOS moves its volume in sixteenths, so the watch volume UI shows the same steps. */
    const val VOLUME_STEPS = 16

    /**
     * What the session shows for [state], or null when there must be no session: the link is
     * down (AMS not subscribed) or iOS reports no player (no player name, no title, not playing).
     */
    fun snapshot(state: MediaState): MediaSessionSnapshot? {
        if (!hasPlayer(state)) return null
        return MediaSessionSnapshot(metadata(state), playback(state), volume(state))
    }

    fun hasPlayer(state: MediaState): Boolean =
        state.available && (!state.nothingPlaying || state.playback != PlaybackState.Paused)

    private fun metadata(state: MediaState) = SessionMetadata(
        title = state.title.ifBlank { state.playerName },
        artist = state.artist,
        album = state.album,
        durationMs = state.durationSeconds?.takeIf { it > 0 }?.let { (it * 1000).toLong() },
    )

    private fun playback(state: MediaState): SessionPlayback {
        val durationMs = state.durationSeconds?.takeIf { it > 0 }?.let { (it * 1000).toLong() }
        val position = (state.elapsedSeconds * 1000).toLong().coerceAtLeast(0)
        return SessionPlayback(
            state = when (state.playback) {
                PlaybackState.Playing -> SessionState.STATE_PLAYING
                PlaybackState.Paused -> SessionState.STATE_PAUSED
                PlaybackState.Rewinding -> SessionState.STATE_REWINDING
                PlaybackState.FastForwarding -> SessionState.STATE_FAST_FORWARDING
            },
            positionMs = if (durationMs != null) position.coerceAtMost(durationMs) else position,
            speed = when (state.playback) {
                PlaybackState.Paused -> 0f
                // A playing track always advances: iOS may send the state before the rate.
                PlaybackState.Playing -> if (state.rate > 0f) state.rate else 1f
                PlaybackState.Rewinding, PlaybackState.FastForwarding -> state.rate
            },
            actions = actions(state.commands),
        )
    }

    /** Only what iOS advertised becomes a session action (spec 002, FR-009). */
    fun actions(commands: Set<RemoteCommand>): Long {
        var actions = 0L
        if (RemoteCommand.Play in commands) actions = actions or SessionState.ACTION_PLAY
        if (RemoteCommand.Pause in commands) actions = actions or SessionState.ACTION_PAUSE
        if (RemoteCommand.TogglePlayPause in commands) actions = actions or SessionState.ACTION_PLAY_PAUSE
        if (RemoteCommand.NextTrack in commands) actions = actions or SessionState.ACTION_SKIP_TO_NEXT
        if (RemoteCommand.PreviousTrack in commands) actions = actions or SessionState.ACTION_SKIP_TO_PREVIOUS
        return actions
    }

    private fun volume(state: MediaState) = SessionVolume(
        adjustable = RemoteCommand.VolumeUp in state.commands || RemoteCommand.VolumeDown in state.commands,
        max = VOLUME_STEPS,
        // Unknown volume: the middle, so the system UI offers both directions.
        current = state.volume?.let { (it.coerceIn(0f, 1f) * VOLUME_STEPS).roundToInt() } ?: (VOLUME_STEPS / 2),
    )

    /**
     * The AMS command for [control], or null when iOS does not accept one now. The system sends
     * a play/pause media button as Play or Pause, so each falls back to TogglePlayPause when the
     * toggle would have that effect.
     */
    fun commandFor(control: TransportControl, state: MediaState): RemoteCommand? {
        val commands = state.commands
        return when (control) {
            TransportControl.Play -> when {
                RemoteCommand.Play in commands -> RemoteCommand.Play
                !state.isPlaying && RemoteCommand.TogglePlayPause in commands -> RemoteCommand.TogglePlayPause
                else -> null
            }
            TransportControl.Pause -> when {
                RemoteCommand.Pause in commands -> RemoteCommand.Pause
                state.isPlaying && RemoteCommand.TogglePlayPause in commands -> RemoteCommand.TogglePlayPause
                else -> null
            }
            TransportControl.Next -> RemoteCommand.NextTrack.takeIf { it in commands }
            TransportControl.Previous -> RemoteCommand.PreviousTrack.takeIf { it in commands }
        }
    }

    /**
     * The AMS command for a relative volume change ([direction] > 0 raises, < 0 lowers, as in
     * `AudioManager.ADJUST_*`), or null when iOS does not accept it or nothing changes.
     */
    fun volumeCommand(direction: Int, commands: Set<RemoteCommand>): RemoteCommand? = when {
        direction > 0 -> RemoteCommand.VolumeUp.takeIf { it in commands }
        direction < 0 -> RemoteCommand.VolumeDown.takeIf { it in commands }
        else -> null
    }

    /** The control of the play/pause button for [state], or null when iOS accepts neither. */
    fun toggleControl(state: MediaState): TransportControl? {
        val control = if (state.isPlaying) TransportControl.Pause else TransportControl.Play
        return control.takeIf { commandFor(it, state) != null }
    }
}
