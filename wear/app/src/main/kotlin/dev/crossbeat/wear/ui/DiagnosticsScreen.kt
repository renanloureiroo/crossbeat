package dev.crossbeat.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import dev.crossbeat.wear.BuildConfig
import dev.crossbeat.wear.R
import dev.crossbeat.wear.diag.ErrorLog

/** Shows the local error log (diag/ErrorLog), so a problem on the watch can be read without adb. */
@Composable
fun DiagnosticsScreen() {
    val listState = rememberTransformingLazyColumnState()
    var log by remember { mutableStateOf(ErrorLog.read()) }
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ScreenTitle(stringResource(R.string.diagnostics_title)) }
            item { Notice(stringResource(R.string.diagnostics_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) }
            if (log.isBlank()) {
                item { Notice(stringResource(R.string.diagnostics_empty)) }
            } else {
                item { Notice(stringResource(R.string.diagnostics_explanation)) }
                // One block per entry, trimmed so a long trace stays readable on the round screen.
                log.split("\n[").take(5).forEachIndexed { i, entry ->
                    item { Notice((if (i == 0) entry else "[$entry").lines().take(14).joinToString("\n")) }
                }
                item {
                    Chip(
                        label = stringResource(R.string.diagnostics_clear),
                        onClick = {
                            ErrorLog.clear()
                            log = ""
                        },
                        centered = true,
                    )
                }
            }
        }
    }
}
