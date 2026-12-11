package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoFollowerTest {
    // Four quarter notes per 4/4 measure, two measures; at 120 bpm a whole note is 2000 ms.
    private val score = Score(
        steps = (0 until 8).map { i -> ScoreStep(i, i / 4, i * 0.25, listOf(ScoreNote(60 + i, Hand.RIGHT))) },
        endTime = 2.0,
    )
    private val msPerWhole = 2000.0

    private fun ms(t: Double) = t / msPerWhole

    @Test
    fun keyNearItsStepIsAHitWithSignedDeviation() {
        val f = TempoFollower(score, HandSelection.BOTH, msPerWhole = msPerWhole)
        f.advanceTo(0.0)
        val early = f.onNoteOn(61, ms(500.0 - 40))
        assertEquals(1, (early as TempoEvent.Hit).step)
        assertEquals(-40.0, early.deviationMs, 1e-6)
        val late = f.onNoteOn(62, ms(1000.0 + 25))
        assertEquals(25.0, (late as TempoEvent.Hit).deviationMs, 1e-6)
    }

    @Test
    fun keyFarFromAnyStepIsWrong() {
        val f = TempoFollower(score, HandSelection.BOTH, msPerWhole = msPerWhole)
        assertTrue(f.onNoteOn(61, ms(250.0)) is TempoEvent.Wrong)
        assertTrue(f.onNoteOn(70, ms(500.0)) is TempoEvent.Wrong)
        assertEquals(2, f.wrongs)
    }

    @Test
    fun unplayedStepsAreMissedOnceTheClockPassesThem() {
        val f = TempoFollower(score, HandSelection.BOTH, msPerWhole = msPerWhole, toleranceMs = 100.0)
        f.onNoteOn(60, 0.0)
        val events = f.advanceTo(ms(650.0))
        assertEquals(listOf(TempoEvent.Moved(1, wrapped = false), TempoEvent.Missed(1, setOf(61))).toSet(), events.toSet())
        assertEquals(1, f.misses)
        assertEquals(1, f.hits)
    }

    @Test
    fun cursorFollowsTheClock() {
        val f = TempoFollower(score, HandSelection.BOTH, msPerWhole = msPerWhole)
        f.advanceTo(0.0)
        assertEquals(0, f.cursor)
        f.advanceTo(ms(1100.0))
        assertEquals(2, f.cursor)
        f.advanceTo(ms(4000.0 + 500))
        assertTrue(f.finished)
    }

    @Test
    fun loopRestartsTheRegion() {
        val f = TempoFollower(score, HandSelection.BOTH, loop = 1..1, msPerWhole = msPerWhole)
        val first = f.advanceTo(0.0)
        assertEquals(listOf(TempoEvent.Moved(4, wrapped = false)), first)
        f.onNoteOn(64, 0.0)
        f.advanceTo(ms(1600.0))
        assertEquals(7, f.cursor)
        // Second lap starts again at step 4; the remainder of lap one is missed.
        val wrap = f.advanceTo(ms(2000.0 + 10))
        assertTrue(wrap.contains(TempoEvent.Moved(4, wrapped = true)))
        assertTrue(wrap.any { it is TempoEvent.Missed && it.step == 7 })
        val hit = f.onNoteOn(64, ms(2000.0 + 20))
        assertEquals(4, (hit as TempoEvent.Hit).step)
        assertEquals(20.0, hit.deviationMs, 1e-6)
    }
}
