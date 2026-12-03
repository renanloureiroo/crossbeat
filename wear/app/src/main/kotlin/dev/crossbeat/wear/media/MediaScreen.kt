package dev.crossbeat.wear.media

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.RemoteCommand
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.ui.MinTouchTarget
import dev.crossbeat.wear.ui.RoundIconButton
import dev.crossbeat.wear.ui.screenScale
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import dev.crossbeat.wear.ui.touchScaled
import kotlinx.coroutines.launch

/**
 * Music of the iPhone (spec 002 US4, FR-010): title, artist, previous / play-pause / next and
 * volume. Only the commands iOS announced are shown (FR-009).
 */
@Composable
fun MediaScreen() {
    val state by LinkModule.ams.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val send: (RemoteCommand) -> Unit = { command -> scope.launch { LinkModule.ams.send(command) } }
    ScreenScaffold { padding ->
        MediaContent(state, send, Modifier.padding(padding))
    }
}

/** The music screen for a given state; stateless, so the debug demo mode can show it too. */
@Composable
internal fun MediaContent(state: MediaState, send: (RemoteCommand) -> Unit, modifier: Modifier = Modifier) {
    val has: (RemoteCommand) -> Boolean = { it in state.commands }
    val scale = screenScale()
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            !state.available -> InfoText(stringResource(R.string.media_unavailable))
            state.nothingPlaying -> InfoText(stringResource(R.string.media_nothing_playing))
            else -> {
                Text(
                    text = stringResource(if (state.isPlaying) R.string.media_source_playing else R.string.media_source_paused),
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = CrossbeatColors.Text3,
                    maxLines = 1,
                )
                // One line, scrolling when long: a second line would not fit the round screen.
                Text(
                    text = state.title.ifBlank { state.playerName },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.widthIn(max = TEXT_WIDTH * scale).basicMarquee(),
                )
                if (state.artist.isNotBlank()) {
                    Text(
                        text = state.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = TEXT_WIDTH * scale),
                    )
                }
            }
        }
        if (!state.available) return@Column
        Spacer(Modifier.height(8.dp * scale))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (has(RemoteCommand.PreviousTrack)) {
                RoundIconButton(
                    icon = R.drawable.ic_skip_previous,
                    contentDescription = stringResource(R.string.media_previous),
                    onClick = { send(RemoteCommand.PreviousTrack) },
                    size = SKIP_BUTTON.touchScaled(scale),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
            val toggle = when {
                has(RemoteCommand.TogglePlayPause) -> RemoteCommand.TogglePlayPause
                state.isPlaying && has(RemoteCommand.Pause) -> RemoteCommand.Pause
                !state.isPlaying && has(RemoteCommand.Play) -> RemoteCommand.Play
                else -> null
            }
            if (toggle != null) {
                RoundIconButton(
                    icon = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    contentDescription = stringResource(if (state.isPlaying) R.string.media_pause else R.string.media_play),
                    onClick = { send(toggle) },
                    size = PLAY_BUTTON.touchScaled(scale),
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    iconSize = 30.dp,
                )
            }
            if (has(RemoteCommand.NextTrack)) {
                RoundIconButton(
                    icon = R.drawable.ic_skip_next,
                    contentDescription = stringResource(R.string.media_next),
                    onClick = { send(RemoteCommand.NextTrack) },
                    size = SKIP_BUTTON.touchScaled(scale),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (has(RemoteCommand.VolumeDown) || has(RemoteCommand.VolumeUp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (has(RemoteCommand.VolumeDown)) {
                    VolumeButton(R.drawable.ic_volume_down, stringResource(R.string.media_volume_down)) {
                        send(RemoteCommand.VolumeDown)
                    }
                }
                state.volume?.let {
                    Text(
                        text = "${(it * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrossbeatColors.Text3,
                    )
                }
                if (has(RemoteCommand.VolumeUp)) {
                    VolumeButton(R.drawable.ic_volume_up, stringResource(R.string.media_volume_up)) {
                        send(RemoteCommand.VolumeUp)
                    }
                }
            }
        }
    }
}

/** Transparent button: a minus or a plus in the secondary text color. */
@Composable
private fun VolumeButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(MinTouchTarget),
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
    ) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun InfoText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

private val SKIP_BUTTON = 56.dp
private val PLAY_BUTTON = 76.dp

/** Widest text line that stays inside the round screen above the buttons. */
private val TEXT_WIDTH = 150.dp
