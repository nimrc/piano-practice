package com.nimrc.piano.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF2F5BD3),
    secondary = Color(0xFF5B6378),
    tertiary = Color(0xFFB0721A),
    surface = Color(0xFFFCFBF8),
    background = Color(0xFFFCFBF8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9DB4FF),
    secondary = Color(0xFFC0C6DA),
    tertiary = Color(0xFFF0B45A),
)

/** True on short screens (a phone in landscape): controls and the on-screen keyboard shrink. */
val LocalCompact = compositionLocalOf { false }

@Composable
fun PianoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
