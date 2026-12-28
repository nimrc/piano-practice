package com.nimrc.piano.music

enum class ChordQuality(val intervals: Set<Int>, val suffix: String, val zh: String) {
    MAJOR(setOf(0, 4, 7), "", "大三和弦"),
    MINOR(setOf(0, 3, 7), "m", "小三和弦"),
    DIMINISHED(setOf(0, 3, 6), "dim", "减三和弦"),
    AUGMENTED(setOf(0, 4, 8), "aug", "增三和弦"),
    DOMINANT_7(setOf(0, 4, 7, 10), "7", "属七和弦"),
    MAJOR_7(setOf(0, 4, 7, 11), "maj7", "大七和弦"),
    MINOR_7(setOf(0, 3, 7, 10), "m7", "小七和弦"),
    HALF_DIMINISHED_7(setOf(0, 3, 6, 10), "m7♭5", "半减七和弦"),
    DIMINISHED_7(setOf(0, 3, 6, 9), "dim7", "减七和弦"),
    SUS2(setOf(0, 2, 7), "sus2", "挂二和弦"),
    SUS4(setOf(0, 5, 7), "sus4", "挂四和弦"),
}

/** Recognized chord from a set of sounding pitches: root pitch class (0..11), quality, and inversion (0..3). */
data class ChordMatch(val rootPitchClass: Int, val quality: ChordQuality, val inversion: Int) {
    fun symbol(naming: NoteNaming = NoteNaming.LETTER, preferFlat: Boolean = false): String {
        val rootName = SpelledNote.fromMidi(60 + rootPitchClass, preferFlat).label(naming, withOctave = false)
        return if (naming == NoteNaming.LETTER) "$rootName${quality.suffix}" else rootName
    }
}

/** Identifies a chord from the sounding keys, or null for fewer than three pitch classes or an unknown shape. */
fun identifyChord(midis: Collection<Int>): ChordMatch? {
    val classes = midis.map { Math.floorMod(it, 12) }.toSet()
    if (classes.size < 3) return null
    val bass = Math.floorMod(midis.min(), 12)
    for (root in classes.sortedBy { Math.floorMod(it - bass, 12) }) {
        val rel = classes.map { Math.floorMod(it - root, 12) }.toSet()
        val quality = ChordQuality.entries.firstOrNull { it.intervals == rel } ?: continue
        val inversion = when (Math.floorMod(bass - root, 12)) {
            0 -> 0
            3, 4 -> 1
            6, 7, 8 -> 2
            else -> 3
        }
        return ChordMatch(root, quality, inversion)
    }
    return null
}

/**
 * Names a chord from the sounding keys, e.g. "C 大三和弦" or "G7 属七和弦（第一转位）".
 * Null for fewer than three pitch classes or an unknown shape.
 */
fun nameChord(midis: Collection<Int>, naming: NoteNaming = NoteNaming.LETTER, preferFlat: Boolean = false): String? {
    val match = identifyChord(midis) ?: return null
    val inversion = when (match.inversion) {
        0 -> ""
        1 -> "（第一转位）"
        2 -> "（第二转位）"
        else -> "（第三转位）"
    }
    return "${match.symbol(naming, preferFlat)} ${match.quality.zh}$inversion"
}
