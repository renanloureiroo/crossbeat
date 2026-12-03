package dev.crossbeat.wear.media

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.RemoteCommand
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.ui.MainActivity
import dev.crossbeat.wear.ui.theme.CrossbeatTileColors
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tile with the iPhone track (spec 002 US4, FR-010): title, artist, play/pause and next. Buttons
 * use a LoadAction: the tap comes back as a tile request with its clickable id, the command is
 * sent and the tile is rebuilt. Tapping elsewhere opens the music screen.
 *
 * The tile always uses the Crossbeat colors (no dynamic theme) and shows the monochrome mark in
 * its title slot (spec 006, FR-003).
 */
class MediaTileService : Material3TileService(false, CrossbeatTileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: RequestBuilders.TileRequest): TileBuilders.Tile {
        when (requestParams.currentState.lastClickableId) {
            ID_PLAY_PAUSE -> command(LinkModule.ams.state.value.toggleCommand())
            ID_NEXT -> command(RemoteCommand.NextTrack)
        }
        val layout = layout(LinkModule.ams.state.value)
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
    }

    private suspend fun command(command: RemoteCommand?) {
        if (command == null) return
        withTimeoutOrNull(COMMAND_TIMEOUT_MS) { LinkModule.ams.send(command) }
    }

    private fun MaterialScope.layout(state: MediaState): LayoutElementBuilders.LayoutElement {
        val ctx = context
        val title = when {
            !state.available -> ctx.getString(R.string.media_unavailable)
            state.nothingPlaying -> ctx.getString(R.string.media_nothing_playing)
            else -> state.title.ifBlank { state.playerName }
        }
        val openApp = clickable(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(
                    ActionBuilders.AndroidActivity.Builder()
                        .setPackageName(ctx.packageName)
                        .setClassName(MainActivity::class.java.name)
                        .addKeyToExtraMapping(MainActivity.EXTRA_ROUTE, ActionBuilders.stringExtra(MainActivity.ROUTE_MEDIA))
                        .build(),
                )
                .build(),
            "open",
        )
        val toggle = state.toggleCommand()
        val showNext = RemoteCommand.NextTrack in state.commands
        return primaryLayout(
            titleSlot = {
                if (toggle == null && !showNext) {
                    icon(
                        imageResource(androidImageResource(R.drawable.ic_stat_crossbeat)),
                        tintColor = colorScheme.primary,
                    )
                } else {
                    // primaryLayout only draws labelForBottomSlot when there is a bottomSlot, so the
                    // track goes in the title slot.
                    text(listOf(title, state.artist).filter { it.isNotBlank() }.joinToString(" · ").layoutString)
                }
            },
            mainSlot = {
                if (toggle == null && !showNext) {
                    text(title.layoutString, maxLines = 3)
                } else {
                    buttonGroup {
                        if (toggle != null) {
                            buttonGroupItem {
                                // Play in orange, as on the music screen.
                                iconButton(
                                    onClick = loadClick(ID_PLAY_PAUSE),
                                    modifier = LayoutModifier.contentDescription(
                                        ctx.getString(if (state.isPlaying) R.string.media_pause else R.string.media_play),
                                    ),
                                    colors = ButtonColors(
                                        containerColor = colorScheme.secondary,
                                        iconColor = colorScheme.onSecondary,
                                    ),
                                    iconContent = {
                                        icon(
                                            imageResource(
                                                androidImageResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                        if (showNext) {
                            buttonGroupItem {
                                iconButton(
                                    onClick = loadClick(ID_NEXT),
                                    modifier = LayoutModifier.contentDescription(ctx.getString(R.string.media_next)),
                                    colors = ButtonColors(
                                        containerColor = colorScheme.surfaceContainer,
                                        iconColor = colorScheme.onSurface,
                                    ),
                                    iconContent = { icon(imageResource(androidImageResource(R.drawable.ic_skip_next))) },
                                )
                            }
                        }
                    }
                }
            },
            onClick = openApp,
        )
    }

    private fun loadClick(id: String): ModifiersBuilders.Clickable =
        clickable(ActionBuilders.LoadAction.Builder().build(), id)

    companion object {
        private const val RESOURCES_VERSION = "2"
        private const val ID_PLAY_PAUSE = "play_pause"
        private const val ID_NEXT = "next"
        private const val COMMAND_TIMEOUT_MS = 3_000L

        /** Asks the system to rebuild the tile (the track or the play state changed). */
        fun requestUpdate(context: Context) {
            TileService.getUpdater(context).requestUpdate(MediaTileService::class.java)
        }
    }
}

private fun MediaState.toggleCommand(): RemoteCommand? = when {
    RemoteCommand.TogglePlayPause in commands -> RemoteCommand.TogglePlayPause
    isPlaying && RemoteCommand.Pause in commands -> RemoteCommand.Pause
    !isPlaying && RemoteCommand.Play in commands -> RemoteCommand.Play
    else -> null
}
