package dev.crossbeat.bridge.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Corner radii of the reference: cards 24, buttons 20, small tiles 12. */
val CrossbeatShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Crossbeat theme. Dark only: the system light/dark setting is ignored on purpose. */
@Composable
fun CrossbeatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CrossbeatColorScheme,
        typography = CrossbeatTypography,
        shapes = CrossbeatShapes,
        content = content,
    )
}
