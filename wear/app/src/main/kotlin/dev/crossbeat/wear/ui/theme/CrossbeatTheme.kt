package dev.crossbeat.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography
import dev.crossbeat.wear.R

/**
 * Visual identity of Crossbeat on the watch (spec 006, FR-001): every color, the color scheme,
 * the typography and the theme wrapper live in this file. Screens take colors from here (or from
 * `MaterialTheme.colorScheme`) and never declare their own.
 */
object CrossbeatColors {
    /** App background on phones. The watch uses [Black] to save the OLED panel. */
    val Night = Color(0xFF0B0F1A)
    val Black = Color(0xFF000000)

    /** Cards. */
    val Surface = Color(0xFF141A2B)

    /** Neutral buttons and chips. */
    val Surface2 = Color(0xFF1C2438)

    /** Dividers. */
    val Outline = Color(0xFF2A3247)

    /** iPhone, main action. */
    val Blue = Color(0xFF4F8CFF)

    /** Highlighted text over dark backgrounds. */
    val BlueLight = Color(0xFF8DB4FF)

    /** Android, highlight (play, find). */
    val Orange = Color(0xFFFF7A45)

    /** Main text. */
    val Pulse = Color(0xFFF2F4F8)

    /** Secondary text. */
    val Text2 = Color(0xFFB4BCCB)

    /** Labels. */
    val Text3 = Color(0xFF8F98AA)

    /** Answer, allowed, active. */
    val Success = Color(0xFF3DD68C)

    /** Decline, error. */
    val Danger = Color(0xFFE5484D)

    /** Pulse line of the mark and glyphs over [Danger]. */
    val White = Color(0xFFFFFFFF)

    // Containers derived from the tokens (selected switches, tonal variants).
    val BlueContainer = Blue.copy(alpha = 0.28f).compositeOver(Surface)
    val OrangeContainer = Orange.copy(alpha = 0.28f).compositeOver(Surface)
    val DangerContainer = Danger.copy(alpha = 0.28f).compositeOver(Surface)

    // ARGB ints for the non-Compose surfaces (notifications, tile).
    val BlueArgb: Int = Blue.toArgb()
    val OrangeArgb: Int = Orange.toArgb()
    val DangerArgb: Int = Danger.toArgb()
}

/** Dark-only scheme: Crossbeat has no light theme. */
val CrossbeatColorScheme = ColorScheme(
    primary = CrossbeatColors.Blue,
    primaryDim = CrossbeatColors.Blue,
    primaryContainer = CrossbeatColors.BlueContainer,
    onPrimary = CrossbeatColors.Night,
    onPrimaryContainer = CrossbeatColors.Pulse,
    secondary = CrossbeatColors.Orange,
    secondaryDim = CrossbeatColors.Orange,
    secondaryContainer = CrossbeatColors.OrangeContainer,
    onSecondary = CrossbeatColors.Night,
    onSecondaryContainer = CrossbeatColors.Pulse,
    tertiary = CrossbeatColors.Orange,
    tertiaryDim = CrossbeatColors.Orange,
    tertiaryContainer = CrossbeatColors.OrangeContainer,
    onTertiary = CrossbeatColors.Night,
    onTertiaryContainer = CrossbeatColors.Pulse,
    surfaceContainerLow = CrossbeatColors.Surface,
    surfaceContainer = CrossbeatColors.Surface2,
    surfaceContainerHigh = CrossbeatColors.Outline,
    onSurface = CrossbeatColors.Pulse,
    onSurfaceVariant = CrossbeatColors.Text2,
    outline = CrossbeatColors.Text3,
    outlineVariant = CrossbeatColors.Outline,
    background = CrossbeatColors.Black,
    onBackground = CrossbeatColors.Pulse,
    error = CrossbeatColors.Danger,
    errorDim = CrossbeatColors.Danger,
    errorContainer = CrossbeatColors.DangerContainer,
    // Dark text: white over Danger stays under 4.5:1.
    onError = CrossbeatColors.Night,
    onErrorContainer = CrossbeatColors.Pulse,
)

@OptIn(ExperimentalTextApi::class)
private fun spaceGrotesk(weight: FontWeight) = Font(
    resId = R.font.space_grotesk,
    weight = weight,
    // OptionalLocal: if the embedded file cannot be loaded, text falls back to the system font.
    loadingStrategy = FontLoadingStrategy.OptionalLocal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Space Grotesk (OFL, `licenses/SpaceGrotesk-OFL.txt`): one variable file, three weights. */
val SpaceGrotesk = FontFamily(
    spaceGrotesk(FontWeight.Medium),
    spaceGrotesk(FontWeight.SemiBold),
    spaceGrotesk(FontWeight.Bold),
)

private fun TextStyle.grotesk(weight: FontWeight = FontWeight.Bold) =
    copy(fontFamily = SpaceGrotesk, fontWeight = weight)

/** Titles, display and numerals in Space Grotesk; body and labels in the system font. */
val CrossbeatTypography: Typography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.grotesk(),
        displayMedium = base.displayMedium.grotesk(),
        displaySmall = base.displaySmall.grotesk(),
        titleLarge = base.titleLarge.grotesk(),
        titleMedium = base.titleMedium.grotesk(),
        titleSmall = base.titleSmall.grotesk(),
        numeralExtraLarge = base.numeralExtraLarge.grotesk(FontWeight.Medium),
        numeralLarge = base.numeralLarge.grotesk(FontWeight.Medium),
        numeralMedium = base.numeralMedium.grotesk(FontWeight.Medium),
        numeralSmall = base.numeralSmall.grotesk(FontWeight.Medium),
        numeralExtraSmall = base.numeralExtraSmall.grotesk(FontWeight.Medium),
    )
}

/** Wraps every activity and screen of the watch app. */
@Composable
fun CrossbeatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CrossbeatColorScheme,
        typography = CrossbeatTypography,
        content = content,
    )
}
