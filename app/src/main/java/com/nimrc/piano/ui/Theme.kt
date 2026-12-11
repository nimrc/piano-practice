package com.nimrc.piano.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.nimrc.piano.ui.theme.LocalTokens
import com.nimrc.piano.ui.theme.Tokens
import com.nimrc.piano.ui.theme.tokens
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme

/** True on short screens (a phone in landscape): controls and the on-screen keyboard shrink. */
val LocalCompact = compositionLocalOf { false }

/** The app's tokens, fed into COUITheme so every COUI component draws in them. */
@Composable
fun PianoTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = remember(dark) { tokens(dark) }
    val colors = remember(t) { couiColors(t) }
    CompositionLocalProvider(LocalTokens provides t) {
        COUITheme(colors = colors, content = content)
    }
}

private fun couiColors(t: Tokens) = if (t.dark) {
    darkColorScheme(
        primary = t.accent, onPrimary = t.onAccent, error = t.wrong,
        background = t.canvas, surface = t.canvas, backgroundWithCard = t.canvas, surfaceWithCard = t.canvas,
        backgroundElevated = t.card, card = t.card, cardBackground = t.card, bar = t.canvas, bottomBar = t.canvas,
        labelPrimary = t.ink, labelSecondary = t.secondary, labelTertiary = t.tertiary,
        divider = t.hairline, secondaryButton = t.chip, containerSolid = t.chip, fillSolid = t.chip,
    )
} else {
    lightColorScheme(
        primary = t.accent, onPrimary = t.onAccent, error = t.wrong,
        background = t.canvas, surface = t.canvas, backgroundWithCard = t.canvas, surfaceWithCard = t.canvas,
        backgroundElevated = t.card, card = t.card, cardBackground = t.card, bar = t.canvas, bottomBar = t.canvas,
        labelPrimary = t.ink, labelSecondary = t.secondary, labelTertiary = t.tertiary,
        divider = t.hairline, secondaryButton = t.chip, containerSolid = t.chip, fillSolid = t.chip,
    )
}
