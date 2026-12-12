package com.nimrc.piano.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.PianoKeyboard


fun isKeyboardHidden(compact: Boolean, midiConnected: Boolean): Boolean = compact && midiConnected

@Composable
fun Keyboard(
    state: AppState,
    modifier: Modifier = Modifier,
    low: Int = 36,
    high: Int = 84,
    marks: Map<Int, Color> = emptyMap(),
    height: Dp = 132.dp,
    glyphs: Map<Int, String> = emptyMap(),
) {
    val sounding by state.input.sounding.collectAsStateWithLifecycle()
    val settings by state.settings.collectAsStateWithLifecycle()
    val midi by state.midi.state.collectAsStateWithLifecycle()
    val compact = LocalCompact.current
    // On a phone with a keyboard plugged in, the score needs the room more than the on-screen keys.
    if (isKeyboardHidden(compact, midi.connected != null)) return
    PianoKeyboard(
        low = low,
        high = high,
        sounding = sounding,
        onDown = state::screenKeyDown,
        onUp = state::screenKeyUp,
        marks = marks,
        naming = settings.naming,
        glyphs = glyphs,
        modifier = modifier.fillMaxWidth().height(if (compact) minOf(height, 84.dp) else height).padding(horizontal = 8.dp, vertical = if (compact) 2.dp else 6.dp),
    )
}

/** Runs [onEvent] on the main thread for every key and pedal event while on screen. */
@Composable
fun OnInput(state: AppState, onEvent: (InputEvent) -> Unit) {
    val handler by rememberUpdatedState(onEvent)
    LaunchedEffect(state) {
        state.input.events.collect { handler(it) }
    }
}

fun percent(v: Double?): String = v?.let { "${(it * 100).toInt()}%" } ?: "--"
