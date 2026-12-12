package com.nimrc.piano.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.nimrc.piano.ui.theme.LocalTokens
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.music.isWhiteKey
import com.nimrc.piano.music.midiLabel

private data class KeyRect(val midi: Int, val left: Float, val width: Float, val black: Boolean)

private fun layoutKeys(low: Int, high: Int, width: Float): List<KeyRect> {
    val whites = (low..high).filter(::isWhiteKey)
    val w = width / whites.size
    val out = mutableListOf<KeyRect>()
    var wi = -1
    for (m in low..high) {
        if (isWhiteKey(m)) {
            wi++
            out += KeyRect(m, wi * w, w, false)
        } else {
            val bw = w * 0.62f
            out += KeyRect(m, (wi + 1) * w - bw / 2, bw, true)
        }
    }
    return out
}

/**
 * Multi-touch keyboard; each finger is tracked so chords and slides work.
 * [marks] tints keys, e.g. the target in green or a wrong key in red.
 */
@Composable
fun PianoKeyboard(
    low: Int,
    high: Int,
    sounding: Set<Int>,
    onDown: (Int) -> Unit,
    onUp: (Int) -> Unit,
    modifier: Modifier = Modifier,
    marks: Map<Int, Color> = emptyMap(),
    naming: NoteNaming = NoteNaming.LETTER,
    glyphs: Map<Int, String> = emptyMap(),
) {
    val down by rememberUpdatedState(onDown)
    val up by rememberUpdatedState(onUp)
    val active = remember { HashMap<PointerId, Int>() }
    val measurer = rememberTextMeasurer()
    val t = LocalTokens.current
    val press = t.accent
    // Dimmed ivory at night so the keys do not glare.
    val ivory = if (t.dark) Color(0xFFCFC9BE) else Color.White
    val ebony = if (t.dark) Color(0xFF111214) else Color(0xFF1F232A)
    Canvas(
        modifier
            .testTag(TestTags.KEYBOARD)
            .semantics {
                keyboardRange = low..high
                keyboardSounding = sounding
                keyboardMarked = marks.keys
                keyboardGlyphs = glyphs
            }
            .pointerInput(low, high) {
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    val keys = layoutKeys(low, high, size.width.toFloat())
                    val blackH = size.height * 0.62f
                    for (ch in ev.changes) {
                        val key = if (ch.pressed) {
                            val p = ch.position
                            if (p.x < 0 || p.x > size.width || p.y < 0 || p.y > size.height) null
                            else keys.firstOrNull { it.black && p.y <= blackH && p.x in it.left..(it.left + it.width) }?.midi
                                ?: keys.firstOrNull { !it.black && p.x in it.left..(it.left + it.width) }?.midi
                        } else {
                            null
                        }
                        val prev = active[ch.id]
                        if (key != prev) {
                            prev?.let(up)
                            if (key != null) {
                                active[ch.id] = key
                                down(key)
                            } else {
                                active.remove(ch.id)
                            }
                        }
                        ch.consume()
                    }
                }
            }
        },
    ) {
        val keys = layoutKeys(low, high, size.width)
        val blackH = size.height * 0.62f
        val labelStyle = TextStyle(fontSize = 11.sp, color = Color(0xFF555B66))
        val glyphStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
        val showAll = keys.first { !it.black }.width > 30f * density
        for (k in keys.filter { !it.black }) {
            val fill = marks[k.midi] ?: if (k.midi in sounding) press.copy(alpha = 0.55f) else ivory
            drawRoundRect(fill, Offset(k.left + 1, 0f), Size(k.width - 2, size.height), CornerRadius(6f, 6f))
            drawRoundRect(Color(0x33000000), Offset(k.left + 1, 0f), Size(k.width - 2, size.height), CornerRadius(6f, 6f), style = Stroke(1f))
            val isC = k.midi % 12 == 0
            if (isC || showAll) {
                val label = midiLabel(k.midi, naming, withOctave = isC)
                val layout = measurer.measure(label, if (isC) labelStyle.copy(color = Color(0xFF222831)) else labelStyle)
                drawText(layout, topLeft = Offset(k.left + (k.width - layout.size.width) / 2, size.height - layout.size.height - 6))
            }
            glyphs[k.midi]?.let { g ->
                val layout = measurer.measure(g, glyphStyle)
                drawText(layout, topLeft = Offset(k.left + (k.width - layout.size.width) / 2, blackH + (size.height - blackH - layout.size.height) / 2 - 8))
            }
        }
        for (k in keys.filter { it.black }) {
            val fill = marks[k.midi] ?: if (k.midi in sounding) press else ebony
            drawRoundRect(fill, Offset(k.left, 0f), Size(k.width, blackH), CornerRadius(4f, 4f))
            glyphs[k.midi]?.let { g ->
                val layout = measurer.measure(g, glyphStyle.copy(fontSize = 14.sp))
                drawText(layout, topLeft = Offset(k.left + (k.width - layout.size.width) / 2, blackH - layout.size.height - 6))
            }
        }
    }
}
