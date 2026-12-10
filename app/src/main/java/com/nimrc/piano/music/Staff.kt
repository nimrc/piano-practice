package com.nimrc.piano.music

import kotlin.math.ceil

/**
 * Grand staff geometry, ported from the minis staff page (staff.js). Units are the
 * page's SVG view box (760 × 332); the Compose renderer scales them to fit.
 */
object StaffMetrics {
    const val WIDTH = 760f
    const val HEIGHT = 332f
    const val LEFT_X = 78f
    const val RIGHT_X = 716f
    const val LINE_SPACING = 16f
    const val HALF_STEP = 8f
    const val TREBLE_TOP_Y = 76f // F5, step 10
    const val TREBLE_BOTTOM_Y = 140f // E4, step 2
    const val BASS_TOP_Y = 192f // A3, step -2
    const val BASS_BOTTOM_Y = 256f // G2, step -10

    /** First x where notes may go, right of the clefs. */
    const val NOTE_AREA_START = 170f
    const val NOTE_AREA_END = 690f
}

object StaffLayout {
    fun stepToY(step: Int, clef: Clef): Float = when (clef) {
        Clef.TREBLE -> StaffMetrics.TREBLE_BOTTOM_Y - (step - 2) * StaffMetrics.HALF_STEP
        Clef.BASS -> StaffMetrics.BASS_TOP_Y - (step + 2) * StaffMetrics.HALF_STEP
    }

    fun autoClef(midi: Int): Clef = if (midi >= 60) Clef.TREBLE else Clef.BASS

    fun autoClef(note: SpelledNote): Clef = if (note.diatonicStep >= 0) Clef.TREBLE else Clef.BASS

    /** The middle line's step: stems go up below it and down from it upwards. */
    fun middleStep(clef: Clef): Int = if (clef == Clef.TREBLE) 6 else -6

    /** Steps that need a ledger line for a note on [step]. */
    fun ledgerSteps(step: Int, clef: Clef): List<Int> {
        val (bottom, top) = staffRange(clef)
        return when {
            step <= bottom - 2 -> (bottom - 2 downTo step).filter { (it - bottom) % 2 == 0 }
            step >= top + 2 -> (top + 2..step).filter { (it - top) % 2 == 0 }
            else -> emptyList()
        }
    }

    /** Steps of the bottom and top lines. */
    fun staffRange(clef: Clef): Pair<Int, Int> = if (clef == Clef.TREBLE) 2 to 10 else -10 to -2

    /**
     * Where a note sits, in words a beginner uses: "高音谱表 · 第 2 线", "低音谱表 · 上加 1 线（中央 C）".
     */
    fun describe(step: Int, clef: Clef): String {
        val clefName = if (clef == Clef.TREBLE) "高音谱表" else "低音谱表"
        val (bottom, top) = staffRange(clef)
        val anchor = landmarkTag(step, clef)
        val position = when {
            step in bottom..top -> {
                val offset = step - bottom
                "第 ${offset / 2 + 1} ${if (offset % 2 == 0) "线" else "间"}"
            }
            step < bottom -> {
                val below = bottom - step
                "下加 ${ceil(below / 2.0).toInt()} ${if (below % 2 == 0) "线" else "间"}"
            }
            else -> {
                val above = step - top
                "上加 ${ceil(above / 2.0).toInt()} ${if (above % 2 == 0) "线" else "间"}"
            }
        }
        return "$clefName · $position$anchor"
    }

    private fun landmarkTag(step: Int, clef: Clef): String = when {
        step == 0 -> "（中央 C）"
        clef == Clef.TREBLE && step == 4 -> "（高音 G 锚点）"
        clef == Clef.TREBLE && step == 7 -> "（高音 C 锚点）"
        clef == Clef.BASS && step == -4 -> "（低音 F 锚点）"
        clef == Clef.BASS && step == -7 -> "（低音 C 锚点）"
        else -> ""
    }

    /** Anchor notes drawn as faint guide lines, as on the web page. */
    val landmarks: List<Pair<SpelledNote, Clef>> = listOf(
        SpelledNote.parse("C5") to Clef.TREBLE,
        SpelledNote.parse("G4") to Clef.TREBLE,
        SpelledNote.parse("C4") to Clef.TREBLE,
        SpelledNote.parse("F3") to Clef.BASS,
        SpelledNote.parse("C3") to Clef.BASS,
    )
}
