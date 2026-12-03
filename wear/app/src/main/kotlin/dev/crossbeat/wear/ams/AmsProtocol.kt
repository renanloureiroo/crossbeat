package dev.crossbeat.wear.ams

/**
 * Wire format of the Apple Media Service (AMS specification, docs/protocolo.md).
 * Pure Kotlin so it is unit tested on the JVM.
 */
object Ams {
    // EntityID
    const val ENTITY_PLAYER = 0
    const val ENTITY_QUEUE = 1
    const val ENTITY_TRACK = 2

    // PlayerAttributeID
    const val PLAYER_NAME = 0
    const val PLAYER_PLAYBACK_INFO = 1
    const val PLAYER_VOLUME = 2

    // TrackAttributeID
    const val TRACK_ARTIST = 0
    const val TRACK_ALBUM = 1
    const val TRACK_TITLE = 2
    const val TRACK_DURATION = 3

    // EntityUpdateFlags
    const val FLAG_TRUNCATED = 1 shl 0

    /** Entity Update registration for the Player: name, playback info and volume (FR-009). */
    val REGISTER_PLAYER: ByteArray = registration(ENTITY_PLAYER, PLAYER_NAME, PLAYER_PLAYBACK_INFO, PLAYER_VOLUME)

    /** Entity Update registration for the Track: artist, album, title and duration (FR-009). */
    val REGISTER_TRACK: ByteArray = registration(ENTITY_TRACK, TRACK_ARTIST, TRACK_ALBUM, TRACK_TITLE, TRACK_DURATION)

    fun registration(entityId: Int, vararg attributeIds: Int): ByteArray =
        ByteArray(1 + attributeIds.size).also { out ->
            out[0] = entityId.toByte()
            attributeIds.forEachIndexed { i, a -> out[i + 1] = a.toByte() }
        }
}

/** AMS RemoteCommandID. */
enum class RemoteCommand(val id: Int) {
    Play(0),
    Pause(1),
    TogglePlayPause(2),
    NextTrack(3),
    PreviousTrack(4),
    VolumeUp(5),
    VolumeDown(6),
    AdvanceRepeatMode(7),
    AdvanceShuffleMode(8),
    SkipForward(9),
    SkipBackward(10),
    LikeTrack(11),
    DislikeTrack(12),
    BookmarkTrack(13),
    ;

    /** Value written to the Remote Command characteristic. */
    fun encode(): ByteArray = byteArrayOf(id.toByte())

    companion object {
        fun of(id: Int): RemoteCommand? = entries.firstOrNull { it.id == id }

        /** Parses a Remote Command notification: the list of commands the iOS media app accepts now. */
        fun parseAvailable(value: ByteArray): Set<RemoteCommand> =
            value.asList().mapNotNullTo(LinkedHashSet()) { of(it.toInt() and 0xFF) }
    }
}

/** One Entity Update notification: `EntityID | AttributeID | EntityUpdateFlags | value (UTF-8)`. */
data class EntityUpdate(
    val entityId: Int,
    val attributeId: Int,
    val flags: Int,
    val value: String,
) {
    val truncated: Boolean get() = flags and Ams.FLAG_TRUNCATED != 0

    companion object {
        fun parse(packet: ByteArray): EntityUpdate? {
            if (packet.size < 3) return null
            return EntityUpdate(
                entityId = packet[0].toInt() and 0xFF,
                attributeId = packet[1].toInt() and 0xFF,
                flags = packet[2].toInt() and 0xFF,
                value = String(packet, 3, packet.size - 3, Charsets.UTF_8),
            )
        }
    }
}

enum class PlaybackState(val id: Int) {
    Paused(0),
    Playing(1),
    Rewinding(2),
    FastForwarding(3),
    ;

    companion object {
        fun of(id: Int): PlaybackState = entries.firstOrNull { it.id == id } ?: Paused
    }
}

/** PlaybackInfo value: `PlaybackState,PlaybackRate,ElapsedTime` (comma-separated, may be empty). */
data class PlaybackInfo(
    val state: PlaybackState,
    val rate: Float,
    val elapsedSeconds: Double,
) {
    companion object {
        fun parse(value: String): PlaybackInfo? {
            if (value.isBlank()) return null
            val parts = value.split(',')
            val state = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
            return PlaybackInfo(
                state = PlaybackState.of(state),
                rate = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: 0f,
                elapsedSeconds = parts.getOrNull(2)?.trim()?.toDoubleOrNull() ?: 0.0,
            )
        }
    }
}
