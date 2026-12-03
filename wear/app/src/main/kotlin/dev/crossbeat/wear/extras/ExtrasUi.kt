package dev.crossbeat.wear.extras

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.crossbeat.wear.ui.Notice
import dev.crossbeat.wear.ui.ScreenTitle

@Composable
internal fun ExtrasHeader(title: String) {
    ScreenTitle(title)
}

/** Centered small text, for empty states and "iPhone fora de alcance"-like notices. */
@Composable
internal fun ExtrasNotice(text: String, modifier: Modifier = Modifier) {
    Notice(text, modifier)
}
