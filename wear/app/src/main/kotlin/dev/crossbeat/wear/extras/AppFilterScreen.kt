package dev.crossbeat.wear.extras

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import dev.crossbeat.protocol.v1.Capability

/**
 * "Apps": one switch per app seen through ANCS (spec 005, US2). On = notifications shown.
 * The filter is applied on the watch, so it works even with the iPhone out of range.
 */
@Composable
fun AppFilterScreen() {
    val filter by AppFilterStore.state.collectAsStateWithLifecycle()
    val channelState by ExtrasModule.channelState.collectAsStateWithLifecycle()
    val availability = featureAvailability(channelState, Capability.CAPABILITY_NOTIFICATION_FILTER)
    val entries = remember(filter) { filter.entries() }
    val listState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ExtrasHeader(ExtrasText.APPS_TITLE) }
            if (entries.isEmpty()) {
                item { ExtrasNotice(ExtrasText.APPS_EMPTY) }
            }
            items(entries, key = { it.appId }) { entry ->
                SwitchButton(
                    checked = !entry.muted,
                    onCheckedChange = { allowed -> ExtrasModule.setMuted(entry.appId, muted = !allowed) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(entry.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Text(if (entry.muted) ExtrasText.APPS_MUTED else ExtrasText.APPS_ALLOWED)
                    },
                )
            }
            val notice = availability.message()
            if (notice != null && entries.isNotEmpty()) {
                item { ExtrasNotice("$notice. ${ExtrasText.APPS_SYNC_LATER}") }
            }
        }
    }
}
