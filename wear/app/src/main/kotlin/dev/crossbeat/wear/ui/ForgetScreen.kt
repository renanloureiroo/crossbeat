package dev.crossbeat.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import dev.crossbeat.wear.R
import dev.crossbeat.wear.link.LinkModule

/** "Esquecer iPhone" (US1 scenario 5, FR-014): removes the bond and stops reconnecting. */
@Composable
fun ForgetScreen(onDone: () -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ScreenTitle(stringResource(R.string.forget_title)) }
            item { Notice(stringResource(R.string.forget_explanation)) }
            item {
                Chip(
                    label = stringResource(R.string.action_forget),
                    onClick = {
                        LinkModule.controller.forget()
                        onDone()
                    },
                    style = ChipStyle.Danger,
                    centered = true,
                )
            }
            item { Chip(stringResource(R.string.action_cancel), onClick = onDone, centered = true) }
        }
    }
}
