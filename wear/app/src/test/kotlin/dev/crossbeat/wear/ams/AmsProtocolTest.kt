package dev.crossbeat.wear.ams

import dev.crossbeat.wear.bytes
import dev.crossbeat.wear.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmsProtocolTest {
    private fun update(entity: Int, attr: Int, value: String, flags: Int = 0) =
        bytes(entity, attr, flags) + value.toByteArray(Charsets.UTF_8)

    @Test
    fun parsesEntityUpdate() {
        val u = EntityUpdate.parse(update(Ams.ENTITY_TRACK, Ams.TRACK_TITLE, "Águas de Março", flags = 1))!!
        assertEquals(Ams.ENTITY_TRACK, u.entityId)
        assertEquals(Ams.TRACK_TITLE, u.attributeId)
        assertEquals("Águas de Março", u.value)
        assertTrue(u.truncated)
    }

    @Test
    fun emptyValueIsAllowed() {
        assertEquals("", EntityUpdate.parse(bytes(0, 0, 0))!!.value)
        assertNull(EntityUpdate.parse(bytes(0, 0)))
    }

    @Test
    fun parsesPlaybackInfo() {
        val p = PlaybackInfo.parse("1,1.0,12.345")!!
        assertEquals(PlaybackState.Playing, p.state)
        assertEquals(1.0f, p.rate)
        assertEquals(12.345, p.elapsedSeconds, 1e-9)
        assertEquals(PlaybackState.Paused, PlaybackInfo.parse("0,0.0,")!!.state)
        assertNull(PlaybackInfo.parse(""))
    }

    @Test
    fun mediaStateAppliesUpdates() {
        var s = MediaState(available = true)
        assertTrue(s.nothingPlaying)
        listOf(
            update(Ams.ENTITY_PLAYER, Ams.PLAYER_NAME, "Spotify"),
            update(Ams.ENTITY_PLAYER, Ams.PLAYER_PLAYBACK_INFO, "1,1.0,3.5"),
            update(Ams.ENTITY_PLAYER, Ams.PLAYER_VOLUME, "0.75"),
            update(Ams.ENTITY_TRACK, Ams.TRACK_ARTIST, "Elis Regina"),
            update(Ams.ENTITY_TRACK, Ams.TRACK_ALBUM, "Elis & Tom"),
            update(Ams.ENTITY_TRACK, Ams.TRACK_TITLE, "Águas de Março"),
            update(Ams.ENTITY_TRACK, Ams.TRACK_DURATION, "212.4"),
        ).forEach { s = s.apply(EntityUpdate.parse(it)!!) }
        assertEquals("Spotify", s.playerName)
        assertTrue(s.isPlaying)
        assertEquals(0.75f, s.volume)
        assertEquals("Elis Regina", s.artist)
        assertEquals("Elis & Tom", s.album)
        assertEquals("Águas de Março", s.title)
        assertEquals(212.4, s.durationSeconds!!, 1e-9)
        assertFalse(s.nothingPlaying)

        // The player goes away: empty name and playback info.
        s = s.apply(EntityUpdate.parse(update(Ams.ENTITY_PLAYER, Ams.PLAYER_PLAYBACK_INFO, ""))!!)
        assertFalse(s.isPlaying)
    }

    @Test
    fun encodesRegistrationsAndCommands() {
        assertEquals("00000102", Ams.REGISTER_PLAYER.toHex())
        assertEquals("0200010203", Ams.REGISTER_TRACK.toHex())
        assertEquals("02", RemoteCommand.TogglePlayPause.encode().toHex())
        assertEquals("06", RemoteCommand.VolumeDown.encode().toHex())
    }

    @Test
    fun parsesAvailableCommands() {
        assertEquals(
            setOf(RemoteCommand.Play, RemoteCommand.TogglePlayPause, RemoteCommand.NextTrack),
            RemoteCommand.parseAvailable(bytes(0, 2, 3, 99)),
        )
        assertTrue(RemoteCommand.parseAvailable(ByteArray(0)).isEmpty())
    }
}
