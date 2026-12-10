package com.nimrc.piano.music

import org.junit.Assert.assertEquals
import org.junit.Test

class StaffLayoutTest {
    private fun n(s: String) = SpelledNote.parse(s)

    @Test
    fun diatonicStepsCountFromMiddleC() {
        assertEquals(0, n("C4").diatonicStep)
        assertEquals(1, n("D4").diatonicStep)
        assertEquals(-1, n("B3").diatonicStep)
        assertEquals(7, n("C5").diatonicStep)
        assertEquals(-7, n("C3").diatonicStep)
        // Accidentals keep the letter's position.
        assertEquals(n("C4").diatonicStep, n("C#4").diatonicStep)
        assertEquals(n("D4").diatonicStep, n("Db4").diatonicStep)
        // B#3 sounds as C4 but sits on the B line.
        assertEquals(60, n("B#3").midi)
        assertEquals(-1, n("B#3").diatonicStep)
    }

    @Test
    fun midiSpelling() {
        assertEquals(n("C#4"), SpelledNote.fromMidi(61))
        assertEquals(n("Db4"), SpelledNote.fromMidi(61, preferFlat = true))
        assertEquals(n("A0"), SpelledNote.fromMidi(21))
        assertEquals(n("C8"), SpelledNote.fromMidi(108))
        for (m in 21..108) {
            assertEquals(m, SpelledNote.fromMidi(m).midi)
            assertEquals(m, SpelledNote.fromMidi(m, true).midi)
        }
    }

    @Test
    fun staffLinesLandWhereTheWebPageDrewThem() {
        // Treble lines E4 G4 B4 D5 F5, bass lines G2 B2 D3 F3 A3, 16 units apart.
        assertEquals(StaffMetrics.TREBLE_BOTTOM_Y, StaffLayout.stepToY(n("E4").diatonicStep, Clef.TREBLE))
        assertEquals(124f, StaffLayout.stepToY(n("G4").diatonicStep, Clef.TREBLE))
        assertEquals(StaffMetrics.TREBLE_TOP_Y, StaffLayout.stepToY(n("F5").diatonicStep, Clef.TREBLE))
        assertEquals(StaffMetrics.BASS_TOP_Y, StaffLayout.stepToY(n("A3").diatonicStep, Clef.BASS))
        assertEquals(208f, StaffLayout.stepToY(n("F3").diatonicStep, Clef.BASS))
        assertEquals(StaffMetrics.BASS_BOTTOM_Y, StaffLayout.stepToY(n("G2").diatonicStep, Clef.BASS))
        // Middle C: one ledger line below treble, one above bass.
        assertEquals(156f, StaffLayout.stepToY(0, Clef.TREBLE))
        assertEquals(176f, StaffLayout.stepToY(0, Clef.BASS))
    }

    @Test
    fun ledgerLines() {
        assertEquals(listOf(0), StaffLayout.ledgerSteps(n("C4").diatonicStep, Clef.TREBLE))
        assertEquals(emptyList<Int>(), StaffLayout.ledgerSteps(n("D4").diatonicStep, Clef.TREBLE))
        assertEquals(listOf(0), StaffLayout.ledgerSteps(n("B3").diatonicStep, Clef.TREBLE))
        assertEquals(listOf(0, -2), StaffLayout.ledgerSteps(n("A3").diatonicStep, Clef.TREBLE))
        assertEquals(listOf(12), StaffLayout.ledgerSteps(n("A5").diatonicStep, Clef.TREBLE))
        assertEquals(emptyList<Int>(), StaffLayout.ledgerSteps(n("G5").diatonicStep, Clef.TREBLE))
        assertEquals(listOf(12, 14), StaffLayout.ledgerSteps(n("C6").diatonicStep, Clef.TREBLE))
        assertEquals(listOf(0), StaffLayout.ledgerSteps(n("C4").diatonicStep, Clef.BASS))
        assertEquals(emptyList<Int>(), StaffLayout.ledgerSteps(n("B3").diatonicStep, Clef.BASS))
        assertEquals(listOf(-12), StaffLayout.ledgerSteps(n("E2").diatonicStep, Clef.BASS))
        assertEquals(listOf(-12, -14), StaffLayout.ledgerSteps(n("C2").diatonicStep, Clef.BASS))
    }

    @Test
    fun autoClefSplitsAtMiddleC() {
        assertEquals(Clef.TREBLE, StaffLayout.autoClef(60))
        assertEquals(Clef.BASS, StaffLayout.autoClef(59))
    }

    @Test
    fun describesPositionsInWords() {
        assertEquals("高音谱表 · 第 1 线", StaffLayout.describe(n("E4").diatonicStep, Clef.TREBLE))
        assertEquals("高音谱表 · 第 2 线（高音 G 锚点）", StaffLayout.describe(n("G4").diatonicStep, Clef.TREBLE))
        assertEquals("高音谱表 · 第 1 间", StaffLayout.describe(n("F4").diatonicStep, Clef.TREBLE))
        assertEquals("高音谱表 · 下加 1 线（中央 C）", StaffLayout.describe(0, Clef.TREBLE))
        assertEquals("高音谱表 · 下加 1 间", StaffLayout.describe(n("D4").diatonicStep, Clef.TREBLE))
        assertEquals("高音谱表 · 上加 1 线", StaffLayout.describe(n("A5").diatonicStep, Clef.TREBLE))
        assertEquals("低音谱表 · 第 4 线（低音 F 锚点）", StaffLayout.describe(n("F3").diatonicStep, Clef.BASS))
        assertEquals("低音谱表 · 上加 1 线（中央 C）", StaffLayout.describe(0, Clef.BASS))
        assertEquals("低音谱表 · 下加 1 线", StaffLayout.describe(n("E2").diatonicStep, Clef.BASS))
    }

    @Test
    fun labels() {
        assertEquals("C♯4", n("C#4").label(NoteNaming.LETTER))
        assertEquals("♭mi4", n("Eb4").label(NoteNaming.SOLFEGE))
        assertEquals("sol", n("G3").label(NoteNaming.SOLFEGE, withOctave = false))
    }
}
