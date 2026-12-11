package com.nimrc.piano.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntervalTest {
    private fun n(s: String) = SpelledNote.parse(s)

    @Test
    fun betweenCountsSemitonesEitherWay() {
        assertEquals(Interval.MAJOR_3, Interval.between(60, 64))
        assertEquals(Interval.MAJOR_3, Interval.between(64, 60))
        assertEquals(Interval.PERFECT_5, Interval.between(60, 67))
        assertEquals(Interval.OCTAVE, Interval.between(48, 60))
        assertEquals(Interval.TRITONE, Interval.between(65, 71))
        assertNull(Interval.between(60, 60))
        assertNull(Interval.between(60, 73))
    }

    @Test
    fun beginnerDefaultIsSecondToOctave() {
        assertEquals(12, Interval.BEGINNER.size)
        assertEquals(2, Interval.BEGINNER.minOf { it.number })
        assertEquals(8, Interval.BEGINNER.maxOf { it.number })
    }

    @Test
    fun spellsByIntervalNumber() {
        assertEquals(n("Eb4"), spellInterval(n("C4"), Interval.MINOR_3))
        assertEquals(n("G#4"), spellInterval(n("E4"), Interval.MAJOR_3))
        assertEquals(n("E4"), spellInterval(n("B3"), Interval.PERFECT_4))
        assertEquals(n("B4"), spellInterval(n("F4"), Interval.TRITONE))
        assertEquals(n("C5"), spellInterval(n("C4"), Interval.OCTAVE))
        assertEquals(n("F#5"), spellInterval(n("B4"), Interval.PERFECT_5))
        assertEquals(n("Bb4"), spellInterval(n("C4"), Interval.MINOR_7))
        assertEquals(n("C4"), spellInterval(n("D4"), Interval.MAJOR_2, IntervalDirection.DOWN))
        assertEquals(n("A3"), spellInterval(n("C4"), Interval.MINOR_3, IntervalDirection.DOWN))
        assertEquals(n("Db4"), spellInterval(n("C4"), Interval.MINOR_2))
    }

    @Test
    fun everySpelledIntervalHasTheRightSize() {
        for (root in 48..72) for (iv in Interval.entries) for (dir in IntervalDirection.entries) {
            val r = SpelledNote.fromMidi(root)
            val s = spellInterval(r, iv, dir) ?: continue
            val sign = if (dir == IntervalDirection.UP) 1 else -1
            assertEquals("$r $iv $dir", r.midi + sign * iv.semitones, s.midi)
            assertEquals("$r $iv $dir", sign * (iv.number - 1), s.diatonicStep - r.diatonicStep)
        }
    }

    @Test
    fun namesChords() {
        assertEquals("C 大三和弦", nameChord(listOf(60, 64, 67)))
        assertEquals("Am 小三和弦", nameChord(listOf(57, 60, 64)))
        assertEquals("C 大三和弦（第一转位）", nameChord(listOf(64, 67, 72)))
        assertEquals("G7 属七和弦", nameChord(listOf(55, 59, 62, 65)))
        assertEquals("do 大三和弦", nameChord(listOf(60, 64, 67), NoteNaming.SOLFEGE))
        assertNull(nameChord(listOf(60, 64)))
        assertNull(nameChord(listOf(60, 61, 62)))
    }
}
