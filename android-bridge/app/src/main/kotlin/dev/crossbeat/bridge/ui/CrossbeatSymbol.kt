package dev.crossbeat.bridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.crossbeat.bridge.ui.theme.CrossbeatColors

/**
 * The Crossbeat mark on a rounded tile: two rings (iPhone in blue, Android in orange) crossed by
 * one pulse. Same geometry as the launcher icon, in a 1024-unit square. Decorative: it has no
 * content description.
 */
@Composable
fun CrossbeatSymbol(modifier: Modifier = Modifier) {
    val tile = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val unit = size.minDimension / 1024f
        drawRoundRect(color = tile, cornerRadius = CornerRadius(230f * unit))
        val ring = Stroke(width = 64f * unit)
        drawCircle(CrossbeatColors.Blue, radius = 236f * unit, center = Offset(412f * unit, 512f * unit), style = ring)
        drawCircle(CrossbeatColors.Orange, radius = 236f * unit, center = Offset(612f * unit, 512f * unit), style = ring)
        val pulse = Path().apply {
            moveTo(150f * unit, 512f * unit)
            PULSE_POINTS.forEach { (x, y) -> lineTo(x * unit, y * unit) }
        }
        drawPath(
            path = pulse,
            color = CrossbeatColors.Pulse,
            style = Stroke(width = 56f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private val PULSE_POINTS = listOf(
    392f to 512f,
    436f to 418f,
    494f to 640f,
    548f to 330f,
    596f to 580f,
    628f to 512f,
    874f to 512f,
)
