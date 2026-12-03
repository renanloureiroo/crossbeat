package dev.crossbeat.wear.media

import android.media.session.PlaybackState as SessionState
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.PlaybackState
import dev.crossbeat.wear.ams.RemoteCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionMapperTest {
    private val allCommands = setOf(
        RemoteCommand.Play,
        RemoteCommand.Pause,
        RemoteCommand.TogglePlayPause,
        RemoteCommand.NextTrack,
        RemoteCommand.PreviousTrack,
        RemoteCommand.VolumeUp,
        RemoteCommand.VolumeDown,
    )

    private val playing = MediaState(
        available = true,
        playerName = "Música",
        playback = PlaybackState.Playing,
        rate = 1f,
        elapsedSeconds = 42.5,
        volume = 0.5f,
        artist = "Lia Monteiro",
        album = "Litoral",
        title = "Maré Alta",
        durationSeconds = 215.0,
        commands = allCommands,
    )

    @Test
    fun `no session without a link`() {
        assertNull(MediaSessionMapper.snapshot(MediaState()))
        assertNull(MediaSessionMapper.snapshot(playing.copy(available = false)))
    }

    @Test
    fun `no session when iOS reports no player`() {
        assertNull(MediaSessionMapper.snapshot(MediaState(available = true)))
        // Commands alone are not a player.
        assertNull(MediaSessionMapper.snapshot(MediaState(available = true, commands = allCommands)))
    }

    @Test
    fun `a player name, a title or playback is enough for a session`() {
        assertNotNull(MediaSessionMapper.snapshot(MediaState(available = true, playerName = "Podcasts")))
        assertNotNull(MediaSessionMapper.snapshot(MediaState(available = true, title = "Maré Alta")))
        assertNotNull(MediaSessionMapper.snapshot(MediaState(available = true, playback = PlaybackState.Playing)))
    }

    @Test
    fun `metadata carries the track`() {
        val metadata = MediaSessionMapper.snapshot(playing)!!.metadata
        assertEquals(SessionMetadata("Maré Alta", "Lia Monteiro", "Litoral", 215_000L), metadata)
    }

    @Test
    fun `title falls back to the player name and an unknown duration stays unknown`() {
        val metadata = MediaSessionMapper.snapshot(playing.copy(title = "", durationSeconds = null))!!.metadata
        assertEquals("Música", metadata.title)
        assertNull(metadata.durationMs)
        assertNull(MediaSessionMapper.snapshot(playing.copy(durationSeconds = 0.0))!!.metadata.durationMs)
    }

    @Test
    fun `playing state has position and speed`() {
        val snapshot = MediaSessionMapper.snapshot(playing)!!
        assertEquals(SessionState.STATE_PLAYING, snapshot.playback.state)
        assertEquals(42_500L, snapshot.playback.positionMs)
        assertEquals(1f, snapshot.playback.speed)
        assertTrue(snapshot.isPlaying)
    }

    @Test
    fun `playing without a rate still advances`() {
        assertEquals(1f, MediaSessionMapper.snapshot(playing.copy(rate = 0f))!!.playback.speed)
    }

    @Test
    fun `paused state does not advance`() {
        val snapshot = MediaSessionMapper.snapshot(playing.copy(playback = PlaybackState.Paused, rate = 1f))!!
        assertEquals(SessionState.STATE_PAUSED, snapshot.playback.state)
        assertEquals(0f, snapshot.playback.speed)
        assertFalse(snapshot.isPlaying)
    }

    @Test
    fun `seeking states map to the session ones`() {
        assertEquals(
            SessionState.STATE_REWINDING,
            MediaSessionMapper.snapshot(playing.copy(playback = PlaybackState.Rewinding))!!.playback.state,
        )
        assertEquals(
            SessionState.STATE_FAST_FORWARDING,
            MediaSessionMapper.snapshot(playing.copy(playback = PlaybackState.FastForwarding))!!.playback.state,
        )
    }

    @Test
    fun `position stays within the track`() {
        assertEquals(215_000L, MediaSessionMapper.snapshot(playing.copy(elapsedSeconds = 900.0))!!.playback.positionMs)
        assertEquals(0L, MediaSessionMapper.snapshot(playing.copy(elapsedSeconds = -3.0))!!.playback.positionMs)
    }

    @Test
    fun `only advertised commands become actions`() {
        assertEquals(0L, MediaSessionMapper.actions(emptySet()))
        assertEquals(
            SessionState.ACTION_PLAY_PAUSE or SessionState.ACTION_SKIP_TO_NEXT,
            MediaSessionMapper.actions(setOf(RemoteCommand.TogglePlayPause, RemoteCommand.NextTrack)),
        )
        assertEquals(
            SessionState.ACTION_PLAY or SessionState.ACTION_PAUSE or SessionState.ACTION_PLAY_PAUSE or
                SessionState.ACTION_SKIP_TO_NEXT or SessionState.ACTION_SKIP_TO_PREVIOUS,
            MediaSessionMapper.actions(allCommands),
        )
        // Volume and the commands the watch does not offer are not transport actions.
        assertEquals(0L, MediaSessionMapper.actions(setOf(RemoteCommand.VolumeUp, RemoteCommand.LikeTrack, RemoteCommand.SkipForward)))
    }

    @Test
    fun `transport controls map to the advertised commands`() {
        assertEquals(RemoteCommand.Play, MediaSessionMapper.commandFor(TransportControl.Play, playing))
        assertEquals(RemoteCommand.Pause, MediaSessionMapper.commandFor(TransportControl.Pause, playing))
        assertEquals(RemoteCommand.NextTrack, MediaSessionMapper.commandFor(TransportControl.Next, playing))
        assertEquals(RemoteCommand.PreviousTrack, MediaSessionMapper.commandFor(TransportControl.Previous, playing))
    }

    @Test
    fun `commands iOS did not advertise are not sent`() {
        val none = playing.copy(commands = emptySet())
        TransportControl.entries.forEach { assertNull(MediaSessionMapper.commandFor(it, none)) }
    }

    @Test
    fun `play and pause fall back to the toggle only when it has that effect`() {
        val toggleOnly = playing.copy(commands = setOf(RemoteCommand.TogglePlayPause))
        assertEquals(RemoteCommand.TogglePlayPause, MediaSessionMapper.commandFor(TransportControl.Pause, toggleOnly))
        assertNull(MediaSessionMapper.commandFor(TransportControl.Play, toggleOnly))

        val paused = toggleOnly.copy(playback = PlaybackState.Paused)
        assertEquals(RemoteCommand.TogglePlayPause, MediaSessionMapper.commandFor(TransportControl.Play, paused))
        assertNull(MediaSessionMapper.commandFor(TransportControl.Pause, paused))
    }

    @Test
    fun `the play-pause button follows the playback state`() {
        assertEquals(TransportControl.Pause, MediaSessionMapper.toggleControl(playing))
        assertEquals(TransportControl.Play, MediaSessionMapper.toggleControl(playing.copy(playback = PlaybackState.Paused)))
        assertNull(MediaSessionMapper.toggleControl(playing.copy(commands = setOf(RemoteCommand.NextTrack))))
    }

    @Test
    fun `volume is remote and follows the iPhone`() {
        val volume = MediaSessionMapper.snapshot(playing)!!.volume
        assertTrue(volume.adjustable)
        assertEquals(16, volume.max)
        assertEquals(8, volume.current)
        assertEquals(16, MediaSessionMapper.snapshot(playing.copy(volume = 1.4f))!!.volume.current)
        assertEquals(0, MediaSessionMapper.snapshot(playing.copy(volume = 0f))!!.volume.current)
    }

    @Test
    fun `unknown volume sits in the middle and no volume command means fixed`() {
        val volume = MediaSessionMapper.snapshot(
            playing.copy(volume = null, commands = setOf(RemoteCommand.TogglePlayPause)),
        )!!.volume
        assertFalse(volume.adjustable)
        assertEquals(8, volume.current)
    }

    @Test
    fun `volume keys map to VolumeUp and VolumeDown`() {
        assertEquals(RemoteCommand.VolumeUp, MediaSessionMapper.volumeCommand(1, allCommands))
        assertEquals(RemoteCommand.VolumeDown, MediaSessionMapper.volumeCommand(-1, allCommands))
        assertNull(MediaSessionMapper.volumeCommand(0, allCommands))
        assertNull(MediaSessionMapper.volumeCommand(1, setOf(RemoteCommand.VolumeDown)))
        assertNull(MediaSessionMapper.volumeCommand(-1, setOf(RemoteCommand.VolumeUp)))
    }
}
