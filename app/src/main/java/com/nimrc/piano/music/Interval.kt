package com.nimrc.piano.music

import kotlin.math.abs

/** Simple intervals up to the octave, named the way Chinese beginner books do. */
enum class Interval(val number: Int, val semitones: Int, val zh: String, val short: String) {
    MINOR_2(2, 1, "小二度", "m2"),
    MAJOR_2(2, 2, "大二度", "M2"),
    MINOR_3(3, 3, "小三度", "m3"),
    MAJOR_3(3, 4, "大三度", "M3"),
    PERFECT_4(4, 5, "纯四度", "P4"),
    TRITONE(4, 6, "增四度", "A4"),
    PERFECT_5(5, 7, "纯五度", "P5"),
    MINOR_6(6, 8, "小六度", "m6"),
    MAJOR_6(6, 9, "大六度", "M6"),
    MINOR_7(7, 10, "小七度", "m7"),
    MAJOR_7(7, 11, "大七度", "M7"),
    OCTAVE(8, 12, "纯八度", "P8");

    companion object {
        /** Second through octave: the beginner default. */
        val BEGINNER: Set<Interval> = entries.toSet()

        fun ofSemitones(semitones: Int): Interval? = entries.firstOrNull { it.semitones == semitones }

        /** The interval between two keys regardless of order, or null when not in 1..12 semitones. */
        fun between(a: Int, b: Int): Interval? = ofSemitones(abs(a - b))
    }
}

enum class IntervalDirection(val zh: String) { UP("上行"), DOWN("下行") }

/**
 * Spells the note [interval] above (or below) [root] with the letter the interval number
 * implies: C4 + 小三度 = E♭4, not D♯4. Returns null when that needs more than a double accidental.
 */
fun spellInterval(root: SpelledNote, interval: Interval, direction: IntervalDirection = IntervalDirection.UP): SpelledNote? {
    val sign = if (direction == IntervalDirection.UP) 1 else -1
    val natural = SpelledNote.fromStep(root.diatonicStep + sign * (interval.number - 1))
    val wantedMidi = root.midi + sign * interval.semitones
    val accidental = wantedMidi - natural.midi
    if (accidental !in -2..2) return null
    return natural.copy(accidental = accidental)
}
