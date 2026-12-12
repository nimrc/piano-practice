package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals(listOf(TempoEvent.Moved(1), TempoEvent.Missed(1, setOf(61))).toSet(), events.toSet())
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
    fun regionIsOnePassStartingAtItsFirstMeasure() {
        val f = TempoFollower(score, HandSelection.BOTH, region = 1..1, msPerWhole = msPerWhole)
        assertEquals(listOf(TempoEvent.Moved(4)), f.advanceTo(0.0))
        val hit = f.onNoteOn(64, ms(20.0))
        assertEquals(4, (hit as TempoEvent.Hit).step)
        assertEquals(20.0, hit.deviationMs, 1e-6)
        f.advanceTo(ms(1600.0))
        assertEquals(7, f.cursor)
        // Past the region end plus tolerance the pass is over and the rest is missed.
        val end = f.advanceTo(ms(2000.0 + 200))
        assertTrue(f.finished)
        assertEquals(listOf(7), end.filterIsInstance<TempoEvent.Missed>().map { it.step })
        assertEquals(3, f.misses)
        assertEquals(null, f.onNoteOn(64, ms(2300.0)))
    }

    // RH: C4 half tied over beat 2, then a D4 grace before E4 on beat 3, F4 on beat 4.
    private val tieGrace = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.RIGHT, tieContinuation = true))),
            ScoreStep(2, 0, 0.5, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.125, grace = true), ScoreNote(64, Hand.RIGHT))),
            ScoreStep(3, 0, 0.75, listOf(ScoreNote(65, Hand.RIGHT))),
        ),
        endTime = 1.0,
    )

    @Test
    fun tiedNoteIsNotMissedAndGraceNoteIsNotWrong() {
        val f = TempoFollower(tieGrace, HandSelection.BOTH, msPerWhole = msPerWhole, toleranceMs = 100.0)
        f.advanceTo(0.0)
        assertTrue(f.onNoteOn(60, 0.0) is TempoEvent.Hit)
        // the grace is struck a little before beat 3
        assertNull(f.onNoteOn(62, ms(1000.0 - 60)))
        assertTrue(f.onNoteOn(64, ms(1000.0)) is TempoEvent.Hit)
        assertTrue(f.onNoteOn(65, ms(1500.0)) is TempoEvent.Hit)
        val end = f.advanceTo(ms(2200.0))
        assertTrue(end.none { it is TempoEvent.Missed })
        assertEquals(0, f.misses)
        assertEquals(0, f.wrongs)
        assertEquals(3, f.hits)
    }

    @Test
    fun restrikingATiedNoteIsWrong() {
        val f = TempoFollower(tieGrace, HandSelection.BOTH, msPerWhole = msPerWhole, toleranceMs = 100.0)
        f.onNoteOn(60, 0.0)
        assertTrue(f.onNoteOn(60, ms(500.0)) is TempoEvent.Wrong)
    }
}
