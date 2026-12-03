package dev.crossbeat.wear.extras

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ui.Chip
import dev.crossbeat.wear.ui.ChipStyle
import kotlinx.coroutines.launch

/** "Buscar iPhone": makes the iPhone ring until stopped (spec 005, US1). */
@Composable
fun FindPhoneScreen() {
    val channelState by ExtrasModule.channelState.collectAsStateWithLifecycle()
    val ringing by ExtrasModule.findPhone.ringing.collectAsStateWithLifecycle()
    val availability = featureAvailability(channelState, Capability.CAPABILITY_FIND_DEVICE)
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ExtrasHeader(ExtrasText.FIND_PHONE_TITLE) }
            item {
                Chip(
                    label = if (ringing) ExtrasText.FIND_PHONE_STOP else ExtrasText.FIND_PHONE_ACTION,
                    onClick = {
                        error = null
                        scope.launch {
                            if (ringing) {
                                ExtrasModule.findPhone.stop()
                            } else if (!ExtrasModule.findPhone.ring()) {
                                error = ExtrasText.OUT_OF_RANGE
                            }
                        }
                    },
                    modifier = Modifier.height(72.dp),
                    // Orange is the "find" highlight of the identity; red stops the ringing.
                    style = if (ringing) ChipStyle.Danger else ChipStyle.Accent,
                    icon = if (ringing) R.drawable.ic_close else R.drawable.ic_menu_find,
                    enabled = ringing || availability == FeatureAvailability.AVAILABLE,
                )
            }
            val notice = when {
                ringing -> ExtrasText.FIND_PHONE_RINGING
                else -> availability.message() ?: error
            }
            if (notice != null) item { ExtrasNotice(notice) }
        }
    }
}
