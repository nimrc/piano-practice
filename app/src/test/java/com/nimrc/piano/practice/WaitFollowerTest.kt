package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitFollowerTest {
    private fun r(vararg m: Int) = m.map { ScoreNote(it, Hand.RIGHT) }
    private fun l(vararg m: Int) = m.map { ScoreNote(it, Hand.LEFT) }

    // 4/4, two measures:
    // m0: RH C4 | E4 | G4+C5 (chord) | rest ;  LH C3 whole (with C4)
    // m1: RH D4 (tied on into next step) | D4 tie continuation | LH G2 on beat 3 only
    private val score = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, r(60) + l(48)),
            ScoreStep(1, 0, 0.25, r(64)),
            ScoreStep(2, 0, 0.5, r(67, 72)),
            ScoreStep(3, 0, 0.75, emptyList()),
            ScoreStep(4, 1, 1.0, r(62)),
            ScoreStep(5, 1, 1.25, listOf(ScoreNote(62, Hand.RIGHT, tieContinuation = true))),
            ScoreStep(6, 1, 1.5, l(43)),
        ),
        endTime = 2.0,
    )

    @Test
    fun advancesOnlyWhenEveryKeyOfTheStepIsPlayed() {
        val f = WaitFollower(score, HandSelection.BOTH)
        assertEquals(0, f.position)
        assertEquals(listOf(FollowEvent.Partial(0, setOf(48))), f.onNoteOn(60))
        assertEquals(0, f.position)
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.onNoteOn(48))
        assertEquals(listOf(FollowEvent.Advanced(1, 2, wrapped = false)), f.onNoteOn(64))
    }

    @Test
    fun chordsMustLandTogetherAndStayDown() {
        val f = WaitFollower(score, HandSelection.RIGHT, toleranceMs = 180.0)
        f.onNoteOn(60)
        f.onNoteOn(64)
        assertEquals(listOf(FollowEvent.Partial(2, setOf(67))), f.onNoteOn(72, at = 0.0))
        assertEquals(listOf(FollowEvent.Partial(2, setOf(67))), f.onNoteOn(72, at = 10.0))
        assertEquals(listOf(FollowEvent.Advanced(2, 4, wrapped = false)), f.onNoteOn(67, at = 50.0))
    }

    @Test
    fun chordOutsideToleranceIsApartAndTheStepGoesOn() {
        val f = WaitFollower(score, HandSelection.RIGHT, toleranceMs = 180.0)
        f.onNoteOn(60)
        f.onNoteOn(64)
        assertEquals(listOf(FollowEvent.Partial(2, setOf(67))), f.onNoteOn(72, at = 0.0))
        assertEquals(
            listOf(FollowEvent.Apart(2), FollowEvent.Advanced(2, 4, wrapped = false)),
            f.onNoteOn(67, at = 200.0),
        )
        assertEquals(4, f.position)
        assertEquals(1, f.mistakes.size)
    }

    @Test
    fun firstChordKeyReleasedBeforeTheSecondSimplyWaitsForIt() {
        val f = WaitFollower(score, HandSelection.RIGHT, toleranceMs = 180.0)
        f.onNoteOn(60)
        f.onNoteOn(64)
        f.onNoteOn(72, at = 0.0)
        f.onNoteOff(72, at = 20.0)
        // A released key no longer counts: the chord waits for it instead of going apart.
        assertEquals(listOf(FollowEvent.Partial(2, setOf(72))), f.onNoteOn(67, at = 40.0))
        assertEquals(2, f.position)
        assertTrue(f.mistakes.isEmpty())
        assertEquals(listOf(FollowEvent.Advanced(2, 4, wrapped = false)), f.onNoteOn(72, at = 50.0))
        assertEquals(4, f.position)
    }

    @Test
    fun wrongKeysAreRecordedAndDoNotAdvance() {
        val f = WaitFollower(score, HandSelection.RIGHT)
        assertEquals(listOf(FollowEvent.Wrong(0, 62)), f.onNoteOn(62))
        assertEquals(0, f.position)
        assertEquals(1, f.mistakes.size)
        f.onNoteOn(60)
        assertEquals(1, f.position)
        f.onNoteOn(64)
        // Step 0 had a mistake, step 1 did not.
        assertEquals(1, f.correctSteps)
    }

    @Test
    fun handSelectionSkipsTheOtherHand() {
        val f = WaitFollower(score, HandSelection.LEFT)
        assertEquals(0, f.position)
        assertEquals(setOf(48), f.remaining)
        // The right hand's C4 is not wanted now.
        assertTrue(f.onNoteOn(60).contains(FollowEvent.Wrong(0, 60)))
        assertEquals(listOf(FollowEvent.Advanced(0, 6, wrapped = false)), f.onNoteOn(48))
        assertEquals(listOf(FollowEvent.Finished(6)), f.onNoteOn(43))
        assertTrue(f.finished)
    }

    @Test
    fun tieContinuationsAreNotReplayed() {
        val f = WaitFollower(score, HandSelection.RIGHT)
        listOf(60, 64, 67, 72).forEach(f::onNoteOn)
        assertEquals(4, f.position)
        // Step 5 only continues the tied D4, so the right hand is done after step 4.
        assertEquals(listOf(FollowEvent.Finished(4)), f.onNoteOn(62))
    }

    @Test
    fun loopWrapsToTheFirstMeasureOfTheRange() {
        val f = WaitFollower(score, HandSelection.RIGHT, loop = 0..0)
        listOf(60, 64, 67).forEach(f::onNoteOn)
        assertEquals(listOf(FollowEvent.Advanced(2, 0, wrapped = true)), f.onNoteOn(72))
        assertEquals(0, f.position)
    }

    @Test
    fun loopStartingMidScore() {
        val f = WaitFollower(score, HandSelection.BOTH, loop = 1..1)
        assertEquals(4, f.position)
        assertEquals(listOf(FollowEvent.Advanced(4, 6, wrapped = false)), f.onNoteOn(62))
        assertEquals(listOf(FollowEvent.Advanced(6, 4, wrapped = true)), f.onNoteOn(43))
    }

    @Test
    fun skipMovesOn() {
        val f = WaitFollower(score, HandSelection.RIGHT)
        assertEquals(FollowEvent.Advanced(0, 1, wrapped = false), f.skip())
    }

    @Test
    fun slurMetadataDefaultsFalseAndPreservesThroughWithStudentHand() {
        val slurred = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, slur = true))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT))),
            ),
            endTime = 0.5,
        )
        assertTrue(slurred.steps[0].notes.single().slur)
        assertEquals(false, slurred.steps[1].notes.single().slur)
        val left = slurred.withStudentHand(Hand.LEFT)
        assertTrue(left.steps[0].notes.single().slur)
        assertEquals(Hand.LEFT, left.steps[0].notes.single().hand)
        val f = WaitFollower(left, HandSelection.LEFT)
        assertEquals(listOf(FollowEvent.Advanced(0, 1, wrapped = false)), f.onNoteOn(60))
        assertEquals(listOf(FollowEvent.Finished(1)), f.onNoteOn(62))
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
    fun tiedNoteIsHeldAndGraceNoteIsNeitherRequiredNorAMistake() {
        val f = WaitFollower(tieGrace, HandSelection.BOTH)
        // the tie continuation (step 1) is not waited on
        assertEquals(listOf(FollowEvent.Advanced(0, 2, wrapped = false)), f.onNoteOn(60))
        assertEquals(setOf(64), f.remaining)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOn(62))
        assertEquals(listOf(FollowEvent.Advanced(2, 3, wrapped = false)), f.onNoteOn(64))
        assertTrue(f.mistakes.isEmpty())
        assertEquals(2, f.correctSteps)
    }

    @Test
    fun graceNoteMayBeLeftOut() {
        val f = WaitFollower(tieGrace, HandSelection.BOTH)
        f.onNoteOn(60)
        assertEquals(listOf(FollowEvent.Advanced(2, 3, wrapped = false)), f.onNoteOn(64))
        assertTrue(f.mistakes.isEmpty())
    }
}
