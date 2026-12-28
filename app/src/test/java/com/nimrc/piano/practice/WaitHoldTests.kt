package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitHoldTests {
    private val msPerWhole = 2000.0
    private val tol = 180.0

    private fun quarters() = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 0.75,
    )

    private fun follower(score: Score, loop: IntRange? = null) =
        WaitFollower(score, HandSelection.RIGHT, loop, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)

    @Test
    fun fullHoldAdvancesWhenTheGateIsUp() {
        val f = follower(quarters())
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        assertTrue(f.tick(499.0).isEmpty())
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.tick(500.0))
        assertEquals(1, f.position)
    }

    @Test
    fun earlyReleaseIsShortAndTheCursorMovesOn() {
        val f = follower(quarters())
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        assertEquals(
            listOf(FollowEvent.Cut(0), FollowEvent.Short(0, 60), FollowEvent.Advanced(0, 1, wrapped = false)),
            f.onNoteOff(60, at = 100.0),
        )
        assertEquals(1, f.position)
        assertFalse(f.holding)
        assertEquals(listOf(FollowEvent.Holding(1)), f.onNoteOn(62, at = 200.0))
    }

    @Test
    fun nextKeyTooEarlyStartsTheNextStepWithoutAShort() {
        val f = follower(quarters())
        f.onNoteOn(60, at = 0.0)
        // The hold gate accepts the next step's key at any time; nothing was released early.
        assertEquals(
            listOf(
                FollowEvent.Advanced(0, 1, wrapped = false),
                FollowEvent.Holding(1),
            ),
            f.onNoteOn(62, at = 100.0),
        )
        assertTrue(f.mistakes.none { it is FollowEvent.Wrong })
        assertEquals(1, f.position)
        assertTrue(f.holding)
    }

    @Test
    fun nextKeyInTheEarlyWindowCountsForTheNextStep() {
        val f = follower(quarters())
        f.onNoteOn(60, at = 0.0)
        // Gate 500 ms, tolerance 180: the window opens at 320.
        assertEquals(
            listOf(FollowEvent.Advanced(0, 1, wrapped = false), FollowEvent.Holding(1)),
            f.onNoteOn(62, at = 350.0),
        )
        assertEquals(1, f.position)
    }

    @Test
    fun restMustBeWaitedOutAndTheCursorWalksIt() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, emptyList()),
                ScoreStep(2, 0, 0.75, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = follower(score)
        f.onNoteOn(60, at = 0.0)
        assertEquals(
            listOf(
                FollowEvent.Advanced(0, 2, wrapped = false),
                FollowEvent.Holding(2),
            ),
            f.onNoteOn(62, at = 200.0),
        )
        assertEquals(2, f.position)
        val clean = follower(score)
        clean.onNoteOn(60, at = 0.0)
        assertTrue(clean.tick(500.0).contains(FollowEvent.Walked(1)))
        assertTrue(clean.tick(1500.0).contains(FollowEvent.Advanced(0, 2, wrapped = false)))
    }

    @Test
    fun longNoteAcrossStepsMustStayDown() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 1.0), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = WaitFollower(score, HandSelection.BOTH, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)
        f.onNoteOn(48, at = 0.0)
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        f.tick(500.0)
        assertEquals(1, f.position)
        // The early release of the gate key locks it (step 2 is still inside its span);
        // the short is marked on the step that owns the note.
        assertTrue(f.onNoteOff(48, at = 600.0).contains(FollowEvent.Short(0, 48)))
        assertTrue(f.gateLocked)
        assertEquals(1, f.position)
    }

    @Test
    fun wrongKeyDuringAHoldIsAttributedToTheNextStep() {
        val f = follower(quarters())
        f.onNoteOn(60, at = 0.0)
        assertTrue(f.holding)
        assertEquals(listOf(FollowEvent.Wrong(1, 61)), f.onNoteOn(61, at = 100.0))
        assertEquals(0, f.position)
        assertTrue(f.holding)
    }

    @Test
    fun releasingGateAfterAllGovernedStepsPlayedRecordsShortWithoutLocking() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 0.5), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.75,
        )
        val f = WaitFollower(score, HandSelection.BOTH, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)
        f.onNoteOn(48, at = 0.0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(62, at = 500.0)
        // All steps in gate's span (steps 0 and 1) are now played; releasing 48 early marks Short without locking.
        val released = f.onNoteOff(48, at = 550.0)
        assertEquals(listOf(FollowEvent.Short(0, 48)), released)
        assertFalse(f.gateLocked)
        assertTrue(f.holding)
    }

    @Test
    fun staccatoIsExemptFromTheReleaseCheck() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25, staccato = true))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = follower(score)
        f.onNoteOn(60, at = 0.0)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOff(60, at = 40.0))
        assertTrue(f.holding)
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.tick(500.0))
    }

    @Test
    fun tieUsesTheFullTiedLength() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.RIGHT, tieContinuation = true, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.75,
        )
        val f = follower(score)
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        assertEquals(
            listOf(FollowEvent.Cut(0), FollowEvent.Short(0, 60), FollowEvent.Advanced(0, 2, wrapped = false)),
            f.onNoteOff(60, at = 100.0),
        )
        assertEquals(2, f.position)
    }

    @Test
    fun repeatedNoteMayBeRestruckInTheEarlyWindow() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = follower(score)
        f.onNoteOn(60, at = 0.0)
        assertEquals(
            listOf(FollowEvent.Advanced(0, 1, wrapped = false), FollowEvent.Holding(1)),
            f.onNoteOn(60, at = 350.0),
        )
    }

    @Test
    fun loopGateRunsToTheEndOfTheRegion() {
        val f = follower(quarters(), loop = 0..0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(62, at = 500.0)
        f.tick(1000.0)
        assertEquals(listOf(FollowEvent.Holding(2)), f.onNoteOn(64, at = 1000.0))
        assertTrue(f.tick(1499.0).isEmpty())
        assertEquals(listOf(FollowEvent.Advanced(2, 0, wrapped = true)), f.tick(1500.0))
    }

    @Test
    fun lastNoteFinishesAfterItsOwnValueWithoutTrailingRests() {
        val score = Score(
            steps = listOf(ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25)))),
            endTime = 1.0,
        )
        val f = follower(score)
        f.onNoteOn(60, at = 0.0)
        assertTrue(f.tick(499.0).isEmpty())
        assertEquals(listOf(FollowEvent.Finished(0)), f.tick(500.0))
    }

    @Test
    fun tempoChangeMidPassAppliesAtTheNextHold() {
        val f = follower(quarters())
        f.onNoteOn(60, at = 0.0)
        f.setMsPerWhole(1000.0)
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.tick(500.0))
        assertEquals(listOf(FollowEvent.Holding(1)), f.onNoteOn(62, at = 500.0))
        assertTrue(f.tick(749.0).isEmpty())
        assertEquals(listOf(FollowEvent.Advanced(1, 2, wrapped = false)), f.tick(750.0))
    }

    @Test
    fun settingOffAdvancesAsSoonAsTheStepIsStruck() {
        val f = WaitFollower(quarters(), HandSelection.RIGHT, toleranceMs = tol, holdFullBeats = false, msPerWhole = msPerWhole)
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.onNoteOn(60, at = 0.0))
    }

    @Test
    fun elasticStallUsesTheTogetherRule() {
        val chord = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT), ScoreNote(64, Hand.RIGHT))),
                ScoreStep(1, 0, 0.5, listOf(ScoreNote(67, Hand.RIGHT))),
            ),
            endTime = 1.0,
        )
        val f = ElasticFollower(chord, HandSelection.RIGHT, msPerWhole = 2000.0, toleranceMs = 100.0)
        f.advanceBy(0.2)
        assertTrue(f.stalled)
        f.onNoteOn(60, at = 0.0)
        val second = f.onNoteOn(64, at = 150.0)
        assertTrue(second.contains(TempoEvent.Apart(0)))
        assertTrue(second.contains(TempoEvent.Hit(0, 64, 85.0)))
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
        assertEquals(1, f.wrongs)
    }
}
