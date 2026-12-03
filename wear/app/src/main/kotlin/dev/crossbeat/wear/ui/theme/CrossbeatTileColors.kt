package dev.crossbeat.wear.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.types.LayoutColor

private fun Color.layout() = LayoutColor(toArgb())

/** The watch color scheme in the tiles' own types: every Crossbeat tile uses it (no dynamic theme). */
internal val CrossbeatTileColors = with(CrossbeatColorScheme) {
    ColorScheme(
        primary = primary.layout(),
        primaryDim = primaryDim.layout(),
        primaryContainer = primaryContainer.layout(),
        onPrimary = onPrimary.layout(),
        onPrimaryContainer = onPrimaryContainer.layout(),
        secondary = secondary.layout(),
        secondaryDim = secondaryDim.layout(),
        secondaryContainer = secondaryContainer.layout(),
        onSecondary = onSecondary.layout(),
        onSecondaryContainer = onSecondaryContainer.layout(),
        tertiary = tertiary.layout(),
        tertiaryDim = tertiaryDim.layout(),
        tertiaryContainer = tertiaryContainer.layout(),
        onTertiary = onTertiary.layout(),
        onTertiaryContainer = onTertiaryContainer.layout(),
        surfaceContainerLow = surfaceContainerLow.layout(),
        surfaceContainer = surfaceContainer.layout(),
        surfaceContainerHigh = surfaceContainerHigh.layout(),
        onSurface = onSurface.layout(),
        onSurfaceVariant = onSurfaceVariant.layout(),
        outline = outline.layout(),
        outlineVariant = outlineVariant.layout(),
        background = background.layout(),
        onBackground = onBackground.layout(),
        error = error.layout(),
        errorDim = errorDim.layout(),
        errorContainer = errorContainer.layout(),
        onError = onError.layout(),
        onErrorContainer = onErrorContainer.layout(),
    )
}
