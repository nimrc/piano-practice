package com.nimrc.piano.music

import kotlin.math.ceil

enum class KeySignature(val zh: String, val fifths: Int) {
    C("C 大调", 0),
    G("G 大调", 1),
    D("D 大调", 2),
    A("A 大调", 3),
    F("F 大调", -1),
    BB("B♭ 大调", -2),
    EB("E♭ 大调", -3);

    val preferFlat: Boolean get() = fifths < 0

    fun diatonicPitchClasses(): Set<Int> {
        val tonic = Math.floorMod(fifths * 7, 12)
        return MAJOR_INTERVALS.mapTo(mutableSetOf()) { (tonic + it) % 12 }
    }

    fun spell(midi: Int): SpelledNote = SpelledNote.fromMidi(midi, preferFlat = preferFlat)

    /** The accidental implied by this key signature for [letter] (C = 0 .. B = 6): +1, -1, or 0. */
    fun accidentalForLetter(letter: Int): Int = when {
        fifths > 0 && letter in SHARP_LETTERS.take(fifths) -> 1
        fifths < 0 && letter in FLAT_LETTERS.take(-fifths) -> -1
        else -> 0
    }

    /** Diatonic steps where the key signature's sharps (F C G) or flats (B E A) are engraved on [clef]. */
    fun accidentalSteps(clef: Clef): List<Int> = when {
        fifths > 0 -> (if (clef == Clef.TREBLE) TREBLE_SHARP_STEPS else BASS_SHARP_STEPS).take(fifths)
        fifths < 0 -> (if (clef == Clef.TREBLE) TREBLE_FLAT_STEPS else BASS_FLAT_STEPS).take(-fifths)
        else -> emptyList()
    }

    companion object {
        private val MAJOR_INTERVALS = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        private val SHARP_LETTERS = listOf(3, 0, 4, 1, 5, 2, 6) // F C G D A E B
        private val FLAT_LETTERS = listOf(6, 2, 5, 1, 4, 0, 3)  // B E A D G C F
        private val TREBLE_SHARP_STEPS = listOf(10, 7, 11, 8, 5, 9, 6)      // F5 C5 G5 D5 A4 E5 B4
        private val TREBLE_FLAT_STEPS = listOf(6, 9, 5, 8, 4, 7, 3)         // B4 E5 A4 D5 G4 C5 F4
        private val BASS_SHARP_STEPS = listOf(-4, -7, -3, -6, -9, -5, -8)   // F3 C3 G3 D3 A2 E3 B2
        private val BASS_FLAT_STEPS = listOf(-8, -5, -9, -6, -10, -7, -11)  // B2 E3 A2 D3 G2 C3 F2
    }
}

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

    enum class StaffZone { ON_STAFF, BELOW, ABOVE }

    enum class StaffLandmark { MIDDLE_C, TREBLE_G, TREBLE_C, BASS_F, BASS_C }

    data class StaffPosition(
        val clef: Clef,
        val zone: StaffZone,
        val number: Int,
        val isLine: Boolean,
        val landmark: StaffLandmark?,
    )

    fun position(step: Int, clef: Clef): StaffPosition {
        val (bottom, top) = staffRange(clef)
        val landmark = when {
            step == 0 -> StaffLandmark.MIDDLE_C
            clef == Clef.TREBLE && step == 4 -> StaffLandmark.TREBLE_G
            clef == Clef.TREBLE && step == 7 -> StaffLandmark.TREBLE_C
            clef == Clef.BASS && step == -4 -> StaffLandmark.BASS_F
            clef == Clef.BASS && step == -7 -> StaffLandmark.BASS_C
            else -> null
        }
        return when {
            step in bottom..top -> {
                val offset = step - bottom
                StaffPosition(clef, StaffZone.ON_STAFF, offset / 2 + 1, offset % 2 == 0, landmark)
            }
            step < bottom -> {
                val below = bottom - step
                StaffPosition(clef, StaffZone.BELOW, ceil(below / 2.0).toInt(), below % 2 == 0, landmark)
            }
            else -> {
                val above = step - top
                StaffPosition(clef, StaffZone.ABOVE, ceil(above / 2.0).toInt(), above % 2 == 0, landmark)
            }
        }
    }

    /**
     * Where a note sits, in words a beginner uses: "高音谱表 · 第 2 线", "低音谱表 · 上加 1 线（中央 C）".
     */
    fun describe(step: Int, clef: Clef): String {
        val pos = position(step, clef)
        val clefName = if (pos.clef == Clef.TREBLE) "高音谱表" else "低音谱表"
        val anchor = when (pos.landmark) {
            StaffLandmark.MIDDLE_C -> "（中央 C）"
            StaffLandmark.TREBLE_G -> "（高音 G 锚点）"
            StaffLandmark.TREBLE_C -> "（高音 C 锚点）"
            StaffLandmark.BASS_F -> "（低音 F 锚点）"
            StaffLandmark.BASS_C -> "（低音 C 锚点）"
            null -> ""
        }
        val kind = if (pos.isLine) "线" else "间"
        val positionText = when (pos.zone) {
            StaffZone.ON_STAFF -> "第 ${pos.number} $kind"
            StaffZone.BELOW -> "下加 ${pos.number} $kind"
            StaffZone.ABOVE -> "上加 ${pos.number} $kind"
        }
        return "$clefName · $positionText$anchor"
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
