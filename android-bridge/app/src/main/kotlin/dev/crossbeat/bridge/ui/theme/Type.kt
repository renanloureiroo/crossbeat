package dev.crossbeat.bridge.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.crossbeat.bridge.R

/**
 * Space Grotesk (variable font, OFL; see android-bridge/licenses/SpaceGrotesk-OFL.txt), used for
 * titles only. `OptionalLocal` makes Compose fall back to the system font if the embedded file
 * cannot be loaded, instead of crashing (spec 006, edge cases).
 */
private fun spaceGrotesk(weight: FontWeight) = Font(
    resId = R.font.space_grotesk,
    weight = weight,
    loadingStrategy = FontLoadingStrategy.OptionalLocal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val SpaceGrotesk: FontFamily = FontFamily(
    spaceGrotesk(FontWeight.Medium),
    spaceGrotesk(FontWeight.Bold),
)

private val Default = Typography()

private fun TextStyle.title(weight: FontWeight = FontWeight.Bold) =
    copy(fontFamily = SpaceGrotesk, fontWeight = weight)

/** Titles in Space Grotesk; body and labels stay in the system font. */
val CrossbeatTypography: Typography = Default.copy(
    displayLarge = Default.displayLarge.title(),
    displayMedium = Default.displayMedium.title(),
    displaySmall = Default.displaySmall.title(),
    headlineLarge = Default.headlineLarge.title().copy(fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = Default.headlineMedium.title(),
    headlineSmall = Default.headlineSmall.title(),
    titleLarge = Default.titleLarge.title(),
    // Card titles: system font, like the reference.
    titleMedium = Default.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = Default.titleSmall.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = Default.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    bodyMedium = Default.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    bodySmall = Default.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    labelLarge = Default.labelLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    // Section labels ("ÚLTIMA LEITURA").
    labelMedium = Default.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
)
