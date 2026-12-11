package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RhythmTest {
    private val beatMs = Rhythm.beatMs(120.0) // 500 ms

    @Test
    fun earlyAndLateAgainstTheNearestBeat() {
        val late = Rhythm.deviation(4.06, beatMs)
        assertEquals(4L, late.beat)
        assertEquals(30.0, late.deviationMs, 1e-6)
        assertEquals("慢 30 ms", late.verdict)

        val early = Rhythm.deviation(4.9, beatMs)
        assertEquals(5L, early.beat)
        assertEquals(-50.0, early.deviationMs, 1e-6)
        assertEquals("快 50 ms", early.verdict)

        assertEquals("准", Rhythm.deviation(2.02, beatMs).verdict)
    }

    @Test
    fun subdivisionUsesTheFinerGrid() {
        // Half way between beats: way off on quarters, on time on eighths.
        assertEquals(250.0, Math.abs(Rhythm.deviation(1.5, beatMs).deviationMs), 1e-6)
        assertEquals(0.0, Rhythm.deviation(1.5, beatMs, subdivision = 2).deviationMs, 1e-6)
        assertEquals(-25.0, Rhythm.deviation(1.45, beatMs, subdivision = 2).deviationMs, 1e-6)
    }

    @Test
    fun tapTempoAveragesRecentTaps() {
        val t = TapTempo()
        assertNull(t.tap(0))
        assertEquals(120, t.tap(500))
        assertEquals(120, t.tap(1000))
        // Intervals 500, 500, 900: 633 ms on average.
        assertEquals(95, t.tap(1900))
    }

    @Test
    fun tapTempoResetsAfterAPauseAndClamps() {
        val t = TapTempo()
        t.tap(0)
        t.tap(1000)
        assertNull(t.tap(10_000))
        assertEquals(TapTempo.MAX_BPM, t.tap(10_100))
    }
}
