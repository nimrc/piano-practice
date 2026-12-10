package com.nimrc.piano.music

enum class Clef { TREBLE, BASS }

enum class NoteNaming { LETTER, SOLFEGE }

private val LETTERS = charArrayOf('C', 'D', 'E', 'F', 'G', 'A', 'B')
private val SOLFEGE = arrayOf("do", "re", "mi", "fa", "sol", "la", "si")
private val LETTER_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)

// Pitch classes spelled for each preference; letter index plus accidental.
private val SHARP_SPELLING = arrayOf(0 to 0, 0 to 1, 1 to 0, 1 to 1, 2 to 0, 3 to 0, 3 to 1, 4 to 0, 4 to 1, 5 to 0, 5 to 1, 6 to 0)
private val FLAT_SPELLING = arrayOf(0 to 0, 1 to -1, 1 to 0, 2 to -1, 2 to 0, 3 to 0, 4 to -1, 4 to 0, 5 to -1, 5 to 0, 6 to -1, 6 to 0)

/**
 * A note spelled with a letter, so it has a definite line or space on the staff
 * (C♯4 and D♭4 share a key but not a staff position).
 */
data class SpelledNote(val letter: Int, val accidental: Int, val octave: Int) {
    init {
        require(letter in 0..6) { "letter $letter" }
        require(accidental in -2..2) { "accidental $accidental" }
    }

    val midi: Int get() = (octave + 1) * 12 + LETTER_SEMITONES[letter] + accidental

    /** Diatonic steps from middle C: C4 = 0, D4 = 1, B3 = -1. */
    val diatonicStep: Int get() = (octave - 4) * 7 + letter

    val accidentalSymbol: String
        get() = when (accidental) {
            -2 -> "𝄫"
            -1 -> "♭"
            1 -> "♯"
            2 -> "𝄪"
            else -> ""
        }

    fun label(naming: NoteNaming, withOctave: Boolean = true): String = when (naming) {
        NoteNaming.LETTER -> "${LETTERS[letter]}$accidentalSymbol${if (withOctave) octave else ""}"
        NoteNaming.SOLFEGE -> "$accidentalSymbol${SOLFEGE[letter]}${if (withOctave) octave else ""}"
    }

    companion object {
        fun fromMidi(midi: Int, preferFlat: Boolean = false): SpelledNote {
            val pc = Math.floorMod(midi, 12)
            val (letter, acc) = (if (preferFlat) FLAT_SPELLING else SHARP_SPELLING)[pc]
            return SpelledNote(letter, acc, Math.floorDiv(midi, 12) - 1)
        }

        /** The note on [step] (C4 = 0) raised or lowered by [accidental]. */
        fun fromStep(step: Int, accidental: Int = 0): SpelledNote =
            SpelledNote(Math.floorMod(step, 7), accidental, 4 + Math.floorDiv(step, 7))

        fun parse(text: String): SpelledNote {
            val letter = LETTERS.indexOf(text[0].uppercaseChar())
            require(letter >= 0) { "bad note $text" }
            var i = 1
            var acc = 0
            while (i < text.length && text[i] in "#b♯♭") {
                acc += if (text[i] == '#' || text[i] == '♯') 1 else -1
                i++
            }
            return SpelledNote(letter, acc, text.substring(i).toInt())
        }
    }
}

fun isWhiteKey(midi: Int): Boolean = Math.floorMod(midi, 12) in intArrayOf(0, 2, 4, 5, 7, 9, 11)

fun midiLabel(midi: Int, naming: NoteNaming, preferFlat: Boolean = false, withOctave: Boolean = true): String =
    SpelledNote.fromMidi(midi, preferFlat).label(naming, withOctave)
