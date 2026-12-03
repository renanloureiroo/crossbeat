package dev.crossbeat.wear.ams

/** What the iPhone media player is doing (memory only, spec 002 "Estado da mídia"). */
data class MediaState(
    /** True while AMS is subscribed on the current link. */
    val available: Boolean = false,
    val playerName: String = "",
    val playback: PlaybackState = PlaybackState.Paused,
    val rate: Float = 0f,
    val elapsedSeconds: Double = 0.0,
    /** Volume 0..1, or null when unknown. */
    val volume: Float? = null,
    val artist: String = "",
    val album: String = "",
    val title: String = "",
    val durationSeconds: Double? = null,
    /** Commands the iOS currently accepts (Remote Command notification). */
    val commands: Set<RemoteCommand> = emptySet(),
) {
    val isPlaying: Boolean get() = playback == PlaybackState.Playing

    /** No active player or nothing loaded: the UI shows "Nada tocando". */
    val nothingPlaying: Boolean get() = playerName.isEmpty() && title.isEmpty()

    /** Applies one Entity Update; unknown attributes leave the state unchanged. */
    fun apply(update: EntityUpdate): MediaState = when (update.entityId) {
        Ams.ENTITY_PLAYER -> when (update.attributeId) {
            Ams.PLAYER_NAME -> copy(playerName = update.value)
            Ams.PLAYER_PLAYBACK_INFO -> PlaybackInfo.parse(update.value)
                ?.let { copy(playback = it.state, rate = it.rate, elapsedSeconds = it.elapsedSeconds) }
                ?: copy(playback = PlaybackState.Paused, rate = 0f, elapsedSeconds = 0.0)
            Ams.PLAYER_VOLUME -> copy(volume = update.value.trim().toFloatOrNull())
            else -> this
        }
        Ams.ENTITY_TRACK -> when (update.attributeId) {
            Ams.TRACK_ARTIST -> copy(artist = update.value)
            Ams.TRACK_ALBUM -> copy(album = update.value)
            Ams.TRACK_TITLE -> copy(title = update.value)
            Ams.TRACK_DURATION -> copy(durationSeconds = update.value.trim().toDoubleOrNull())
            else -> this
        }
        else -> this
    }
}
