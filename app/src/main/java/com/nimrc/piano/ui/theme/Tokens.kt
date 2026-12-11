package com.nimrc.piano.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Every colour, radius and face the UI uses. Feedback colours sit on a blue / vermilion / amber axis
 * (safe for red-green colour blindness) and always travel with a shape: ✓ ✗ ○.
 */
@Immutable
data class Tokens(
    val dark: Boolean,
    val canvas: Color,
    val card: Color,
    val chip: Color,
    val hairline: Color,
    val ink: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    /** The one "now" accent: score cursor, current lesson, selected tab. */
    val accent: Color,
    val onAccent: Color,
    /** Primary action fill (ink pill). */
    val action: Color,
    val onAction: Color,
    /** Glass tint laid over the blurred backdrop, and its rim. */
    val glass: Color,
    val glassRim: Color,
    /** Ambient light behind the page: up to three soft discs. */
    val haze: List<Color>,
    /** Score paper and music ink (the OSMD page). */
    val paper: Color,
    val music: Color,
    val correct: Color,
    val wrong: Color,
    val missed: Color,
    val serif: FontFamily,
    val figureWeight: FontWeight,
    val titleWeight: FontWeight,
    val radiusCard: Dp,
    val radiusControl: Dp,
)

private val Serif = FontFamily.Serif

/**
 * 夜色玻璃 (stringers slate-halo): night slate opened by a petrol wash, charcoal glass with a bright rim, light serif
 * figures. Steel blue marks "now"; state colours follow the card: sage = correct, clay = wrong, gold = missed.
 */
fun tokens(dark: Boolean): Tokens = if (dark) {
    Tokens(
        dark = true,
        canvas = Color(0xFF18171C), card = Color(0xFF212025), chip = Color(0xFF2C2B2F), hairline = Color(0x1FFFFFFF),
        ink = Color(0xFFF4F3F1), text = Color(0xFFD6D5D9), secondary = Color(0xFFA9A8AD), tertiary = Color(0xFF86858B),
        accent = Color(0xFF6FB4D4), onAccent = Color(0xFF0E1A21),
        action = Color(0xFFF4F3F1), onAction = Color(0xFF18171C),
        glass = Color(0x8C2C2B2F), glassRim = Color(0x33FFFFFF),
        haze = listOf(Color(0xFF1A749D), Color(0xFF1F4D63), Color(0xFF26313F)),
        paper = Color(0xFF1D1C21), music = Color(0xFFE8E7EA),
        correct = Color(0xFF62B9A1), wrong = Color(0xFFE8875F), missed = Color(0xFFD2B56B),
        serif = Serif, figureWeight = FontWeight.Light, titleWeight = FontWeight.Light,
        radiusCard = 22.dp, radiusControl = 999.dp,
    )
} else {
    Tokens(
        dark = false,
        canvas = Color(0xFFF4F2ED), card = Color(0xFFFBFAF7), chip = Color(0xFFECEAE5), hairline = Color(0x141B1A1E),
        ink = Color(0xFF1B1A1E), text = Color(0xFF3A393E), secondary = Color(0xFF6A696F), tertiary = Color(0xFF8A898F),
        accent = Color(0xFF2F7FA3), onAccent = Color(0xFFFFFFFF),
        action = Color(0xFF1B1A1E), onAction = Color(0xFFF4F2ED),
        glass = Color(0xA6FBFAF7), glassRim = Color(0xB3FFFFFF),
        haze = listOf(Color(0xFFBFDCE8), Color(0xFFDCE4EA), Color(0xFFE2E6EE)),
        paper = Color(0xFFFBFAF7), music = Color(0xFF1B1A1E),
        correct = Color(0xFF2F8A71), wrong = Color(0xFFB4532A), missed = Color(0xFF9A7418),
        serif = Serif, figureWeight = FontWeight.Light, titleWeight = FontWeight.Light,
        radiusCard = 22.dp, radiusControl = 999.dp,
    )
}

val LocalTokens = staticCompositionLocalOf { tokens(true) }

fun Color.hex(): String = "#%06X".format(0xFFFFFF and (value shr 32).toInt())
