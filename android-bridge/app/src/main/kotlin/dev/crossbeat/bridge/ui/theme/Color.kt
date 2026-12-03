package dev.crossbeat.bridge.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Crossbeat identity tokens (spec 006, "Identidade"). This is the only place where colors are
 * written as hex; screens use these constants or the [CrossbeatColorScheme] roles.
 *
 * Text contrast on [Surface]: [Pulse] 15.7:1, [Text2] 9.1:1, [Text3] 6.0:1, [Success] 9.2:1,
 * [Orange] 6.7:1, [BlueLight] 8.3:1. [Danger] reaches only 4.4:1 there, so it is used for marks
 * (3:1 is enough), never for body text. [Night] on [Orange] is 7.4:1.
 */
object CrossbeatColors {
    /** Background. */
    val Night = Color(0xFF0B0F1A)

    /** Cards. */
    val Surface = Color(0xFF141A2B)

    /** Neutral buttons and chips. */
    val Surface2 = Color(0xFF1C2438)

    /** Dividers. */
    val Outline = Color(0xFF2A3247)

    /** iPhone, main action. */
    val Blue = Color(0xFF4F8CFF)

    /** Highlighted text and links on dark backgrounds. */
    val BlueLight = Color(0xFF8DB4FF)

    /** Android, highlight (the bridge's primary button). */
    val Orange = Color(0xFFFF7A45)

    /** Main text. */
    val Pulse = Color(0xFFF2F4F8)

    /** Secondary text. */
    val Text2 = Color(0xFFB4BCCB)

    /** Labels. */
    val Text3 = Color(0xFF8F98AA)

    /** Allowed, active. */
    val Success = Color(0xFF3DD68C)

    /** Error. */
    val Danger = Color(0xFFE5484D)
}

/** The app is dark only; every Material role is mapped so no default (purple) color leaks in. */
val CrossbeatColorScheme: ColorScheme = darkColorScheme(
    primary = CrossbeatColors.Blue,
    onPrimary = CrossbeatColors.Night,
    primaryContainer = CrossbeatColors.Surface2,
    onPrimaryContainer = CrossbeatColors.BlueLight,
    inversePrimary = CrossbeatColors.Blue,
    secondary = CrossbeatColors.Orange,
    onSecondary = CrossbeatColors.Night,
    secondaryContainer = CrossbeatColors.Surface2,
    onSecondaryContainer = CrossbeatColors.Pulse,
    tertiary = CrossbeatColors.Success,
    onTertiary = CrossbeatColors.Night,
    tertiaryContainer = CrossbeatColors.Surface2,
    onTertiaryContainer = CrossbeatColors.Success,
    background = CrossbeatColors.Night,
    onBackground = CrossbeatColors.Pulse,
    surface = CrossbeatColors.Surface,
    onSurface = CrossbeatColors.Pulse,
    surfaceVariant = CrossbeatColors.Surface2,
    onSurfaceVariant = CrossbeatColors.Text2,
    surfaceTint = CrossbeatColors.Surface,
    inverseSurface = CrossbeatColors.Pulse,
    inverseOnSurface = CrossbeatColors.Night,
    error = CrossbeatColors.Danger,
    onError = CrossbeatColors.Night,
    errorContainer = CrossbeatColors.Surface2,
    onErrorContainer = CrossbeatColors.Pulse,
    outline = CrossbeatColors.Outline,
    outlineVariant = CrossbeatColors.Outline,
    scrim = CrossbeatColors.Night,
    surfaceBright = CrossbeatColors.Surface2,
    surfaceDim = CrossbeatColors.Night,
    surfaceContainerLowest = CrossbeatColors.Night,
    surfaceContainerLow = CrossbeatColors.Surface,
    surfaceContainer = CrossbeatColors.Surface,
    surfaceContainerHigh = CrossbeatColors.Surface2,
    surfaceContainerHighest = CrossbeatColors.Surface2,
)
