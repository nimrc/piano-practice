package com.nimrc.piano.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import com.nimrc.piano.music.isWhiteKey

object TestTags {
    const val RAIL = "nav_rail"
    const val TOP_BAR = "top_bar"
    const val MIDI_STATUS = "midi_status"
    const val SETTINGS_BTN = "settings_btn"
    const val KEYBOARD = "piano_keyboard"
    const val GRAND_STAFF = "grand_staff"
    const val HEATMAP = "score_heatmap"
    const val RULER = "course_ruler"
    const val DEVIATION_STRIP = "metronome_deviation"
    const val SPEED_READOUT = "speed_readout"
    const val SPEED_DOWN = "speed_down"
    const val SPEED_UP = "speed_up"
    const val LOOP_PILL = "loop_pill"
    const val NEXT_PIECE_PILL = "next_piece_pill"
    const val SCORE_WEB = "score_web"
    const val SCORE_PROGRESS = "score_progress"
    const val ROBOT_HANDS = "robot_hands"
    const val FEEDBACK_LINE = "feedback_line"
    const val LIVE_NOTE_TITLE = "live_note_title"
    const val LIVE_PEDAL = "live_pedal"
    const val COURSE_CONTINUE = "course_continue"
    const val COURSE_JUMP = "course_jump"
    const val METRONOME_BPM = "metronome_bpm"

    fun railTab(name: String) = "tab_$name"

    fun heatmapCell(measure: Int) = "heat_$measure"
}

val KeyboardRangeKey = SemanticsPropertyKey<IntRange>("KeyboardRange")
val KeyboardSoundingKey = SemanticsPropertyKey<Set<Int>>("KeyboardSounding")
val KeyboardMarkedKey = SemanticsPropertyKey<Set<Int>>("KeyboardMarked")
val KeyboardGlyphsKey = SemanticsPropertyKey<Map<Int, String>>("KeyboardGlyphs")

var SemanticsPropertyReceiver.keyboardRange by KeyboardRangeKey
var SemanticsPropertyReceiver.keyboardSounding by KeyboardSoundingKey
var SemanticsPropertyReceiver.keyboardMarked by KeyboardMarkedKey
var SemanticsPropertyReceiver.keyboardGlyphs by KeyboardGlyphsKey

/**
 * Returns the tap target [Offset] for [midi] within a [PianoKeyboard] spanning `[low, high]`
 * of size [widthPx] x [heightPx], matching [PianoKeyboard]'s key layout geometry.
 */
fun pianoKeyCenterOffset(low: Int, high: Int, midi: Int, widthPx: Float, heightPx: Float): Offset {
    require(midi in low..high) { "midi $midi outside [$low, $high]" }
    val whiteCount = (low..high).count(::isWhiteKey)
    require(whiteCount > 0) { "range [$low, $high] has no white keys" }
    val w = widthPx / whiteCount
    var wi = -1
    for (m in low..high) {
        if (isWhiteKey(m)) {
            wi++
            if (m == midi) {
                val left = wi * w
                return Offset(left + w / 2f, heightPx * 0.82f)
            }
        } else {
            if (m == midi) {
                val bw = w * 0.62f
                val left = (wi + 1) * w - bw / 2f
                return Offset(left + bw / 2f, heightPx * 0.30f)
            }
        }
    }
    error("unreachable")
}
