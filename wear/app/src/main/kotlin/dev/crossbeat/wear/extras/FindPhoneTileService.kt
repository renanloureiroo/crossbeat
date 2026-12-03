package dev.crossbeat.wear.extras

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.ButtonStyle
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.icon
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
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ui.MainActivity
import dev.crossbeat.wear.ui.Routes
import dev.crossbeat.wear.ui.theme.CrossbeatTileColors
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tile "Buscar iPhone" (spec 006, FR-011): one big button that makes the iPhone ring and, while
 * it rings, stops it, with the same [FindPhoneController] as the screen. Without a session with
 * the iPhone the button turns neutral, says so and opens the screen when tapped.
 *
 * The button uses a LoadAction: the tap comes back as a tile request with its clickable id, the
 * request is sent to the iPhone and the tile is rebuilt. Colors and mark as on the media tile.
 */
class FindPhoneTileService : Material3TileService(false, CrossbeatTileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: RequestBuilders.TileRequest): TileBuilders.Tile {
        var sendFailed = false
        when (requestParams.currentState.lastClickableId) {
            ID_RING -> sendFailed = withTimeoutOrNull(SEND_TIMEOUT_MS) { ExtrasModule.findPhone.ring() } != true
            ID_STOP -> withTimeoutOrNull(SEND_TIMEOUT_MS) { ExtrasModule.findPhone.stop() }
        }
        val state = stateOverride ?: findPhoneTileState(
            availability = featureAvailability(ExtrasModule.channelState.value, Capability.CAPABILITY_FIND_DEVICE),
            ringing = ExtrasModule.findPhone.ringing.value,
            sendFailed = sendFailed,
        )
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(state)))
            .build()
    }

    private fun MaterialScope.layout(state: FindPhoneTileState): LayoutElementBuilders.LayoutElement {
        val ctx = context
        val find = ctx.getString(R.string.tile_find_phone)
        return primaryLayout(
            titleSlot = {
                icon(
                    imageResource(androidImageResource(R.drawable.ic_stat_crossbeat)),
                    tintColor = colorScheme.primary,
                )
            },
            mainSlot = {
                when (state) {
                    // Orange is the "find" highlight of the identity, as on the screen.
                    FindPhoneTileState.Idle -> bigButton(
                        onClick = loadClick(ID_RING),
                        label = find,
                        icon = R.drawable.ic_menu_find,
                        colors = ButtonColors(
                            containerColor = colorScheme.secondary,
                            iconColor = colorScheme.onSecondary,
                            labelColor = colorScheme.onSecondary,
                        ),
                    )
                    // Red stops the ringing.
                    FindPhoneTileState.Ringing -> bigButton(
                        onClick = loadClick(ID_STOP),
                        label = ctx.getString(R.string.find_phone_stop),
                        secondaryLabel = ctx.getString(R.string.find_phone_ringing),
                        icon = R.drawable.ic_close,
                        colors = ButtonColors(
                            containerColor = colorScheme.error,
                            iconColor = colorScheme.onError,
                            labelColor = colorScheme.onError,
                            secondaryLabelColor = colorScheme.onError,
                        ),
                    )
                    // Nothing to send to: a neutral button that says why and opens the screen.
                    FindPhoneTileState.OutOfRange, FindPhoneTileState.NeedsUpdate -> bigButton(
                        onClick = openScreen(ctx),
                        label = find,
                        secondaryLabel = ctx.getString(
                            if (state == FindPhoneTileState.NeedsUpdate) R.string.find_phone_needs_update else R.string.find_phone_out_of_range,
                        ),
                        icon = R.drawable.ic_menu_find,
                        colors = ButtonColors(
                            containerColor = colorScheme.surfaceContainer,
                            iconColor = colorScheme.onSurfaceVariant,
                            labelColor = colorScheme.onSurface,
                            secondaryLabelColor = colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            },
        )
    }

    /** One button over the whole main slot. Labels take two lines: the round screen is narrow. */
    private fun MaterialScope.bigButton(
        onClick: ModifiersBuilders.Clickable,
        label: String,
        icon: Int,
        colors: ButtonColors,
        secondaryLabel: String? = null,
    ): LayoutElementBuilders.LayoutElement = button(
        onClick = onClick,
        modifier = LayoutModifier.contentDescription(listOfNotNull(label, secondaryLabel).joinToString(". ")),
        labelContent = { text(label.layoutString, maxLines = 2) },
        secondaryLabelContent = secondaryLabel?.let { { text(it.layoutString, maxLines = 2) } },
        iconContent = { icon(imageResource(androidImageResource(icon))) },
        width = expand(),
        height = expand(),
        colors = colors,
        style = ButtonStyle.largeButtonStyle(),
    )

    private fun loadClick(id: String): ModifiersBuilders.Clickable =
        clickable(ActionBuilders.LoadAction.Builder().build(), id)

    private fun openScreen(context: Context): ModifiersBuilders.Clickable = clickable(
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping(MainActivity.EXTRA_ROUTE, ActionBuilders.stringExtra(Routes.FIND))
                    .build(),
            )
            .build(),
        "open",
    )

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val ID_RING = "ring"
        private const val ID_STOP = "stop"
        private const val SEND_TIMEOUT_MS = 5_000L

        /**
         * A fixed state instead of the real one. Only the debug source set assigns it (store
         * screenshots without an iPhone); it is always null in release builds.
         */
        @Volatile
        internal var stateOverride: FindPhoneTileState? = null

        /** Asks the system to rebuild the tile (the ringing or the session state changed). */
        fun requestUpdate(context: Context) {
            TileService.getUpdater(context).requestUpdate(FindPhoneTileService::class.java)
        }
    }
}
