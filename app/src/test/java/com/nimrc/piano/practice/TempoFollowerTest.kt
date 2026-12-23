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

    @Test
    fun elasticFollowerStallsOnOverdueStepAndResumesSmoothly() {
        val f = ElasticFollower(score, HandSelection.BOTH, msPerWhole = msPerWhole, toleranceMs = 100.0)
        assertEquals(listOf(TempoEvent.Moved(0)), f.advanceBy(0.0))
        assertEquals(false, f.stalled)
        // Advance past step 0's tolerance (100ms = 0.05 whole): clock clamps and stalls without emitting Missed.
        val stallEvents = f.advanceBy(ms(300.0))
        assertTrue(stallEvents.none { it is TempoEvent.Missed })
        assertTrue(f.stalled)
        assertEquals(1, f.hesitations)
        assertEquals(ms(100.0), f.virtualElapsed, 1e-9)
        // Additional ticks while stalled do not increment hesitations again.
        f.advanceBy(ms(200.0))
        assertEquals(1, f.hesitations)
        assertTrue(f.stalled)
        // Wrong key while stalled records Wrong against step 0.
        assertEquals(listOf(TempoEvent.Wrong(0, 70)), f.onNoteOn(70))
        assertEquals(1, f.wrongs)
        // Playing the expected note clears the stall with capped hesitation deviation (85% of toleranceMs).
        val hit = f.onNoteOn(60).single() as TempoEvent.Hit
        assertEquals(0, hit.step)
        assertEquals(85.0, hit.deviationMs, 1e-6)
        assertEquals(false, f.stalled)
        assertEquals(1, f.hits)
        // Clock resumes smoothly and advances to step 1 (at 500ms).
        val resumed = f.advanceBy(ms(420.0))
        assertEquals(listOf(TempoEvent.Moved(1)), resumed)
        assertEquals(ms(520.0), f.virtualElapsed, 1e-9)
        // Playing step 1 on time gives actual signed deviation (+20ms).
        val hit1 = f.onNoteOn(61).single() as TempoEvent.Hit
        assertEquals(1, hit1.step)
        assertEquals(20.0, hit1.deviationMs, 1e-6)
    }

    @Test
    fun elasticFollowerStalledChordCountsOneHesitationAndFinishesAfterRegion() {
        val chordScore = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT), ScoreNote(64, Hand.RIGHT))),
                ScoreStep(1, 0, 0.5, listOf(ScoreNote(67, Hand.RIGHT))),
            ),
            endTime = 1.0,
        )
        val f = ElasticFollower(chordScore, HandSelection.RIGHT, msPerWhole = msPerWhole, toleranceMs = 100.0)
        f.advanceBy(ms(200.0))
        assertTrue(f.stalled)
        assertEquals(1, f.hesitations)
        val h1 = f.onNoteOn(60).single() as TempoEvent.Hit
        assertEquals(85.0, h1.deviationMs, 1e-6)
        assertTrue(f.stalled) // Still waiting for 64
        f.advanceBy(ms(100.0))
        assertEquals(1, f.hesitations)
        val h2 = f.onNoteOn(64).single() as TempoEvent.Hit
        assertEquals(85.0, h2.deviationMs, 1e-6)
        assertEquals(false, f.stalled)
        // Advance to step 1 and play it.
        f.advanceBy(ms(900.0)) // virtualElapsed = 100 + 900 = 1000ms = 0.5 whole
        val h3 = f.onNoteOn(67).single() as TempoEvent.Hit
        assertEquals(0.0, h3.deviationMs, 1e-6)
        assertEquals(false, f.finished)
        // Advance past regionLength + tolerance (2000 + 100 = 2100ms).
        f.advanceBy(ms(1200.0))
        assertTrue(f.finished)
        assertEquals(emptyList<TempoEvent>(), f.onNoteOn(67))
    }

    @Test
    fun holdCheckerEvaluatesLongNotesAndIgnoresShortNotes() {
        val mixed = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))), // quarter: ignored
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.5))), // half: 1000ms
                ScoreStep(2, 1, 1.0, listOf(ScoreNote(64, Hand.RIGHT, duration = 1.0))),  // whole: 2000ms
                ScoreStep(3, 2, 2.0, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.5))),  // half: 1000ms
            ),
            endTime = 2.5,
        )
        val checker = HoldChecker(mixed, HandSelection.RIGHT, region = null, msPerWhole = msPerWhole)
        // Quarter note ignored -> holdAccuracy remains null.
        checker.onNoteOn(0, 60, 0.0)
        assertEquals(null, checker.onNoteOff(60, 100.0))
        assertEquals(null, checker.holdAccuracy)

        // Half note (expected 1000ms) released at 300ms (ratio 0.30 < 0.55) -> EarlyRelease.
        checker.onNoteOn(1, 62, 500.0)
        val early = checker.onNoteOff(62, 800.0)!!
        assertEquals(1, early.step)
        assertEquals(62, early.midi)
        assertEquals(0.30, early.heldRatio, 1e-6)
        assertEquals(0, checker.holdAccuracy)

        // Whole note (expected 2000ms) held 1400ms (ratio 0.70 >= 0.55) -> clean hold.
        checker.onNoteOn(2, 64, 2000.0)
        assertEquals(null, checker.onNoteOff(64, 3400.0))
        assertEquals(50, checker.holdAccuracy)

        // Final half note still held when pass finishes -> evaluated cleanly.
        checker.onNoteOn(3, 65, 4000.0)
        checker.finish(4400.0)
        assertEquals(67, checker.holdAccuracy) // 2 of 3 passed
        // Idempotent finish.
        checker.finish(5000.0)
        assertEquals(67, checker.holdAccuracy)
    }

    @Test
    fun followModeAndTimingToleranceContracts() {
        assertEquals(listOf("等待", "弹性", "按速度"), FollowMode.entries.map { it.zh })
        assertEquals(240.0, TimingTolerance.RELAXED.toleranceMs, 1e-9)
        assertEquals(80.0, TimingTolerance.RELAXED.fullCreditMs, 1e-9)
        assertEquals(180.0, TimingTolerance.STANDARD.toleranceMs, 1e-9)
        assertEquals(60.0, TimingTolerance.STANDARD.fullCreditMs, 1e-9)
        assertEquals(110.0, TimingTolerance.STRICT.toleranceMs, 1e-9)
        assertEquals(40.0, TimingTolerance.STRICT.fullCreditMs, 1e-9)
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
