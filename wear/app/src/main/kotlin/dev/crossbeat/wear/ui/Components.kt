package dev.crossbeat.wear.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.ui.theme.CrossbeatColors

/*
 * Building blocks shared by every screen of the watch app (spec 006, US1), so buttons and text
 * look the same in ui/, call/, media/, extras/ and health/ui/.
 */

/** Smallest touch target (spec 006, US1 scenario 4). */
val MinTouchTarget: Dp = 48.dp

/** Screen width the fixed-size layouts (call, music) were designed for: the large round watch. */
private const val REFERENCE_SCREEN_DP = 227f

/**
 * Factor applied to the fixed-size layouts so they also fit the small round watch (192 dp):
 * 1 on large screens, down to 0.82 on small ones.
 */
@Composable
fun screenScale(): Float =
    (LocalConfiguration.current.screenWidthDp / REFERENCE_SCREEN_DP).coerceIn(0.82f, 1f)

/** [this] scaled by [scale], never under the minimum touch target. */
fun Dp.touchScaled(scale: Float): Dp = (this * scale).coerceAtLeast(MinTouchTarget)

// The mark in its 1024 design space (the same numbers as the launcher icon).
private const val MARK_LEFT = 141f
private const val MARK_TOP = 241f
private const val MARK_WIDTH = 742f
private const val MARK_HEIGHT = 542f
private const val RING_RADIUS = 236f
private const val RING_STROKE = 70f
private const val PULSE_STROKE = 60f
private val IPHONE_RING = Offset(412f, 512f)
private val ANDROID_RING = Offset(612f, 512f)

private val pulsePath = Path().apply {
    moveTo(150f, 512f)
    lineTo(392f, 512f)
    lineTo(436f, 418f)
    lineTo(494f, 640f)
    lineTo(548f, 330f)
    lineTo(596f, 580f)
    lineTo(628f, 512f)
    lineTo(874f, 512f)
}

/**
 * The Crossbeat mark: the iPhone ring, the Android ring and the pulse across both. With
 * [active] false (no link) the rings lose their colors.
 */
@Composable
fun CrossbeatMark(modifier: Modifier = Modifier, width: Dp = 40.dp, active: Boolean = true) {
    val iphone = if (active) CrossbeatColors.Blue else CrossbeatColors.Text3
    val android = if (active) CrossbeatColors.Orange else CrossbeatColors.Text3
    val pulse = if (active) CrossbeatColors.White else CrossbeatColors.Text2
    Canvas(modifier.size(width, width * (MARK_HEIGHT / MARK_WIDTH)).clearAndSetSemantics {}) {
        val factor = size.width / MARK_WIDTH
        scale(factor, factor, pivot = Offset.Zero) {
            translate(-MARK_LEFT, -MARK_TOP) {
                drawCircle(iphone, RING_RADIUS, IPHONE_RING, style = Stroke(RING_STROKE))
                drawCircle(android, RING_RADIUS, ANDROID_RING, style = Stroke(RING_STROKE))
                drawPath(pulsePath, pulse, style = Stroke(PULSE_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** Title of a list screen, in Space Grotesk. */
@Composable
fun ScreenTitle(text: String) {
    ListHeader {
        Text(text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Centered secondary text: explanations, empty states and notices. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = color,
    )
}

/** Centered text that asks the user to act (missing permission, Bluetooth off). */
@Composable
fun Warning(text: String) {
    Notice(text, color = MaterialTheme.colorScheme.error)
}

/** A label over its value, both centered: the rows of status screens. */
@Composable
fun LabeledValue(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyExtraSmall,
            color = CrossbeatColors.Text3,
            textAlign = TextAlign.Center,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            textAlign = TextAlign.Center,
        )
    }
}

/** How much a button stands out. */
enum class ChipStyle {
    /** Surface 2: menu entries and secondary actions. */
    Neutral,

    /** Blue: the main action of the screen. */
    Primary,

    /** Orange: play and find. */
    Accent,

    /** Red: destructive or stopping actions. */
    Danger,
}

@Composable
private fun ChipStyle.colors(): ButtonColors = when (this) {
    ChipStyle.Neutral -> ButtonDefaults.filledTonalButtonColors()
    ChipStyle.Primary -> ButtonDefaults.buttonColors()
    ChipStyle.Accent -> ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
        secondaryContentColor = MaterialTheme.colorScheme.onSecondary,
        iconColor = MaterialTheme.colorScheme.onSecondary,
    )
    ChipStyle.Danger -> ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.error,
        contentColor = MaterialTheme.colorScheme.onError,
        secondaryContentColor = MaterialTheme.colorScheme.onError,
        iconColor = MaterialTheme.colorScheme.onError,
    )
}

/**
 * The full-width button of the app (52 dp tall, the Wear default). [icon] is tinted with
 * [iconTint]; [centered] centers the label (big single-action buttons).
 */
@Composable
fun Chip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ChipStyle = ChipStyle.Neutral,
    @DrawableRes icon: Int? = null,
    iconTint: Color = Color.Unspecified,
    secondaryLabel: String? = null,
    enabled: Boolean = true,
    centered: Boolean = false,
    labelMaxLines: Int = 2,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        colors = style.colors(),
        icon = icon?.let { res ->
            {
                if (iconTint == Color.Unspecified) {
                    Icon(painterResource(res), contentDescription = null)
                } else {
                    Icon(painterResource(res), contentDescription = null, tint = iconTint)
                }
            }
        },
        secondaryLabel = secondaryLabel?.let { text ->
            { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        label = {
            Text(
                text = label,
                modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                maxLines = labelMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

/** Round button with one icon (call and music controls). */
@Composable
fun RoundIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Icon(painterResource(icon), contentDescription = contentDescription, modifier = Modifier.size(iconSize))
    }
}
