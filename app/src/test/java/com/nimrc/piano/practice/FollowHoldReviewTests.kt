package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cases for wait-mode holds, the together rule, elastic stalls, and recording cuts. */
class FollowHoldReviewTests {
    private val msPerWhole = 2000.0
    private val tol = 180.0

    private fun hold(score: Score, hands: HandSelection = HandSelection.RIGHT, loop: IntRange? = null) =
        WaitFollower(score, hands, loop, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)

    private val dottedHalfOverTeacher = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.75), ScoreNote(48, Hand.TEACHER, duration = 0.25))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(50, Hand.TEACHER, duration = 0.25))),
            ScoreStep(2, 0, 0.5, listOf(ScoreNote(52, Hand.TEACHER, duration = 0.25))),
            ScoreStep(3, 0, 0.75, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 1.0,
    )

    private val quarters = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 0.75,
    )

    @Test
    fun shortReleaseKeepsPositionOnTheStruckStepWhenTeacherQuartersWereWalked() {
        val f = hold(dottedHalfOverTeacher)
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        f.tick(600.0)
        assertEquals(0, f.position)
        assertTrue(f.onNoteOff(60, at = 600.0).contains(FollowEvent.Short(0, 60)))
        assertEquals(3, f.position)
        assertFalse(f.holding)
        assertTrue(f.onNoteOn(62, at = 700.0).contains(FollowEvent.Holding(3)))
        assertTrue(f.mistakes.none { it is FollowEvent.Wrong })
    }

    @Test
    fun earlyNextKeyWhileARestIsWalkedAdvancesWithoutAShort() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, emptyList()),
                ScoreStep(2, 0, 0.75, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = hold(score)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        assertEquals(0, f.position)
        val early = f.onNoteOn(62, at = 500.0)
        // The hold gate accepts the next step's key at any time while the held key is
        // still down; nothing was released early, so no 短了 is recorded.
        assertTrue(early.contains(FollowEvent.Advanced(0, 2, wrapped = false)))
        assertTrue(early.contains(FollowEvent.Holding(2)))
        assertEquals(2, f.position)
        assertTrue(early.none { it is FollowEvent.Short })
    }

    @Test
    fun fullHoldAdvancesFromTheStruckStepNotTheWalkedOne() {
        val f = hold(dottedHalfOverTeacher)
        f.onNoteOn(60, at = 0.0)
        val walked = f.tick(600.0)
        assertTrue(walked.contains(FollowEvent.Walked(1)))
        assertEquals(0, f.position)
        val done = f.tick(1500.0)
        assertTrue(done.contains(FollowEvent.Advanced(0, 3, wrapped = false)))
        assertFalse(done.contains(FollowEvent.Advanced(2, 3, wrapped = false)))
        assertEquals(setOf(60), f.expected(0))
    }

    @Test
    fun legatoEarlyWindowReportsAdvancedThenHolding() {
        val f = hold(quarters)
        f.onNoteOn(60, at = 0.0)
        assertEquals(
            listOf(FollowEvent.Advanced(0, 1, wrapped = false), FollowEvent.Holding(1)),
            f.onNoteOn(62, at = 350.0),
        )
        assertEquals(1, f.position)
    }

    @Test
    fun legatoOverALoopEndReportsTheWrap() {
        val f = hold(quarters, loop = 0..0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(62, at = 500.0)
        f.tick(1000.0)
        f.onNoteOn(64, at = 1000.0)
        val events = f.onNoteOn(60, at = 1000.0 + 350)
        assertTrue(events.contains(FollowEvent.Advanced(2, 0, wrapped = true)))
        assertEquals(0, f.position)
    }

    @Test
    fun earlyNextKeyIsAcceptedAtAnyTimeWhileTheGateKeyIsDown() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.125))),
                ScoreStep(1, 0, 0.125, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.125))),
            ),
            endTime = 0.25,
        )
        val f = WaitFollower(score, HandSelection.RIGHT, toleranceMs = 180.0, holdFullBeats = true, msPerWhole = 2000.0)
        f.onNoteOn(60, at = 0.0)
        val early = f.onNoteOn(62, at = 70.0)
        assertTrue(early.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertTrue(early.contains(FollowEvent.Holding(1)))
        assertEquals(1, f.position)
        assertTrue(early.none { it is FollowEvent.Short })
    }

    @Test
    fun graceOfTheNextStepDuringAHoldIsIgnored() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5))),
                ScoreStep(
                    1, 0, 0.5,
                    listOf(
                        ScoreNote(62, Hand.RIGHT, duration = 0.125, grace = true),
                        ScoreNote(64, Hand.RIGHT, duration = 0.25),
                    ),
                ),
            ),
            endTime = 0.75,
        )
        val f = hold(score)
        f.onNoteOn(60, at = 0.0)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOn(62, at = 200.0))
        assertTrue(f.mistakes.isEmpty())
        assertTrue(f.holding)
        assertEquals(0, f.position)
    }

    @Test
    fun releasingASpanningNoteAfterThePassFinishesIsNotShort() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 0.5), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = hold(score, hands = HandSelection.BOTH)
        f.onNoteOn(48, at = 0.0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(62, at = 500.0)
        f.tick(1000.0)
        assertTrue(f.finished)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOff(48, at = 1000.0))
        assertTrue(f.mistakes.isEmpty())
    }

    @Test
    fun wrapAndSkipClearSpanningNotes() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 0.5), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val looped = hold(score, hands = HandSelection.BOTH, loop = 0..0)
        looped.onNoteOn(48, at = 0.0)
        looped.onNoteOn(60, at = 0.0)
        looped.tick(500.0)
        looped.onNoteOn(62, at = 500.0)
        assertTrue(looped.tick(1000.0).contains(FollowEvent.Advanced(1, 0, wrapped = true)))
        assertEquals(listOf(FollowEvent.Ignored), looped.onNoteOff(48, at = 1000.0))

        val skipped = hold(score, hands = HandSelection.BOTH)
        skipped.onNoteOn(48, at = 0.0)
        skipped.onNoteOn(60, at = 0.0)
        skipped.skip()
        assertEquals(listOf(FollowEvent.Ignored), skipped.onNoteOff(48, at = 100.0))
    }

    @Test
    fun shortFailureDropsSpanningNotesOfThatStepSoTheOtherHandIsNotASecondShort() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 1.0), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = hold(score, hands = HandSelection.BOTH)
        f.onNoteOn(48, at = 0.0)
        f.onNoteOn(60, at = 0.0)
        assertTrue(f.onNoteOff(60, at = 50.0).contains(FollowEvent.Short(0, 60)))
        assertEquals(1, f.position)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOff(48, at = 60.0))
        assertEquals(1, f.mistakes.size)
    }

    @Test
    fun twoNotesOnTheSameKeyHoldForTheLongerOne() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.75), ScoreNote(65, Hand.RIGHT, duration = 0.375))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.LEFT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(69, Hand.RIGHT, duration = 0.125))),
                ScoreStep(3, 0, 0.75, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = hold(score, hands = HandSelection.BOTH)
        f.onNoteOn(65, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(60, at = 500.0)
        f.tick(1000.0)
        assertEquals(2, f.position)
        f.onNoteOn(69, at = 1000.0)
        assertTrue(f.onNoteOff(65, at = 1100.0).contains(FollowEvent.Short(0, 65)))
        val again = hold(score, hands = HandSelection.BOTH)
        again.onNoteOn(65, at = 0.0)
        again.tick(500.0)
        again.onNoteOn(60, at = 500.0)
        again.tick(1000.0)
        again.onNoteOn(69, at = 1000.0)
        again.tick(1500.0)
        assertEquals(listOf(FollowEvent.Ignored), again.onNoteOff(65, at = 1500.0))
        assertTrue(again.mistakes.isEmpty())
    }

    @Test
    fun releasingASpanningKeyToStrikeItAgainIsNotShort() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.75))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.75,
        )
        val f = hold(score)
        f.onNoteOn(65, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(67, at = 500.0)
        f.tick(1000.0)
        assertEquals(2, f.position)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOff(65, at = 1000.0))
        assertTrue(f.onNoteOn(65, at = 1010.0).contains(FollowEvent.Holding(2)))
        assertTrue(f.mistakes.isEmpty())
    }

    @Test
    fun releasingASpanningKeyInTheEarlyWindowToStrikeItAgainIsNotShort() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.75))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.75,
        )
        val f = hold(score)
        f.onNoteOn(65, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(67, at = 500.0)
        assertEquals(listOf(FollowEvent.Ignored), f.onNoteOff(65, at = 500.0 + 350))
        val events = f.onNoteOn(65, at = 500.0 + 350)
        assertTrue(events.contains(FollowEvent.Holding(2)))
        assertTrue(f.mistakes.isEmpty())
    }

    @Test
    fun earlyReleaseOfAGateKeyLocksUntilTheGatedBeatsArePlayed() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 1.0), ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.0,
        )
        val f = hold(score, hands = HandSelection.BOTH)
        f.onNoteOn(48, at = 0.0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        assertEquals(1, f.position)
        f.onNoteOn(62, at = 500.0)
        assertTrue(f.holding)
        // Step 2 still sits inside the gate's written span: an early release locks the
        // follower; re-pressing resumes.
        val released = f.onNoteOff(48, at = 600.0)
        assertTrue(released.contains(FollowEvent.Cut(1)))
        assertTrue(released.contains(FollowEvent.Short(0, 48)))
        assertTrue(f.gateLocked)
        assertFalse(f.holding)
        assertEquals(1, f.position)
        val resumed = f.onNoteOn(48, at = 700.0)
        assertEquals(listOf(FollowEvent.Ignored), resumed)
        assertFalse(f.gateLocked)
    }

    @Test
    fun aReleasedKeyWaitsAndTheFreshPairHolds() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(48, Hand.LEFT, duration = 0.25))),
            ),
            endTime = 0.25,
        )
        val f = WaitFollower(score, HandSelection.BOTH, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60, at = 10.0)
        // A released key no longer counts: the chord waits for it instead of going apart.
        val done = f.onNoteOn(48, at = 100.0)
        assertTrue(done.contains(FollowEvent.Partial(0, setOf(60))))
        assertFalse(done.contains(FollowEvent.Finished(0)))
        assertFalse(f.finished)
        assertEquals(0, f.position)
        assertTrue(f.mistakes.isEmpty())
        assertFalse(f.holding)
        f.onNoteOff(48, at = 110.0)
        f.onNoteOn(60, at = 120.0)
        assertTrue(f.onNoteOn(48, at = 130.0).contains(FollowEvent.Holding(0)))
        assertTrue(f.holding)
    }

    @Test
    fun aStaleSecondKeyIsMarkedApartOnceAndTheStepGoesOn() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25), ScoreNote(72, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = WaitFollower(score, HandSelection.RIGHT, toleranceMs = tol)
        f.onNoteOn(72, at = 0.0)
        assertTrue(f.onNoteOn(67, at = 200.0).contains(FollowEvent.Apart(0)))
        assertEquals(1, f.mistakes.size)
        assertEquals(1, f.position)
        f.onNoteOff(72, at = 210.0)
        f.onNoteOff(67, at = 210.0)
        val stale = f.onNoteOn(72, at = 220.0)
        assertTrue(stale.contains(FollowEvent.Wrong(1, 72)))
        assertTrue(stale.none { it is FollowEvent.Apart })
        assertEquals(2, f.mistakes.size)
        assertTrue(f.onNoteOn(64, at = 230.0).contains(FollowEvent.Finished(1)))
        assertTrue(f.finished)
    }

    @Test
    fun cancelHoldPutsTheFollowerBackToWaitingOnTheStruckStep() {
        val f = hold(quarters)
        f.onNoteOn(60, at = 0.0)
        assertTrue(f.holding)
        f.cancelHold()
        assertFalse(f.holding)
        assertEquals(0, f.position)
        // The struck key is still physically down, so remaining lists it again only
        // once it is released.
        assertTrue(f.remaining.isEmpty())
        f.onNoteOff(60, at = 10.0)
        assertEquals(setOf(60), f.remaining)
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 50.0))
    }

    @Test
    fun elasticStallUsesStrikeTimesFromBeforeTheStall() {
        val chord = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT), ScoreNote(64, Hand.RIGHT))),
                ScoreStep(1, 0, 0.5, listOf(ScoreNote(67, Hand.RIGHT))),
            ),
            endTime = 1.0,
        )
        val f = ElasticFollower(chord, HandSelection.RIGHT, msPerWhole = 2000.0, toleranceMs = 100.0)
        f.advanceBy(0.0)
        f.onNoteOn(60, at = 0.0)
        assertEquals(1, f.hits)
        f.advanceBy(0.2)
        assertTrue(f.stalled)
        val second = f.onNoteOn(64, at = 1000.0)
        assertTrue(second.contains(TempoEvent.Apart(0)))
        assertTrue(second.contains(TempoEvent.Hit(0, 64, 85.0)))
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
        assertEquals(1, f.wrongs)
    }

    @Test
    fun elasticApartKeepsHitsAndARepressDuringTheStallIsNotANewHit() {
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
        assertEquals(1, f.hits)
        f.onNoteOn(60, at = 10.0)
        assertEquals(1, f.hits)
        val second = f.onNoteOn(64, at = 150.0)
        assertTrue(second.contains(TempoEvent.Hit(0, 64, 85.0)))
        assertTrue(second.contains(TempoEvent.Apart(0)))
        assertEquals(2, f.hits)
        assertFalse(f.stalled)
        assertEquals(1, f.wrongs)
    }
}

class ElasticTogetherTests {
    private val chord = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5), ScoreNote(48, Hand.LEFT, duration = 0.5))),
            ScoreStep(1, 0, 0.5, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.5))),
        ),
        endTime = 1.0,
    )
    private val oneKey = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5))),
            ScoreStep(1, 0, 0.5, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.5))),
        ),
        endTime = 1.0,
    )

    private fun stalled(score: Score, hands: HandSelection = HandSelection.BOTH): ElasticFollower {
        val f = ElasticFollower(score, hands, msPerWhole = 2000.0, toleranceMs = 100.0)
        f.advanceBy(0.2)
        assertTrue(f.stalled)
        return f
    }

    @Test
    fun sequentialKeysDuringAStallPassApartEitherOrder() {
        for (order in listOf(listOf(60, 48), listOf(48, 60))) {
            val f = stalled(chord)
            f.onNoteOn(order[0], at = 0.0)
            assertEquals(1, f.hits)
            assertTrue(f.stalled)
            val second = f.onNoteOn(order[1], at = 1000.0)
            assertTrue(second.contains(TempoEvent.Apart(0)))
            assertTrue(second.contains(TempoEvent.Hit(0, order[1], 85.0)))
            assertFalse(f.stalled)
            assertEquals(2, f.hits)
            assertEquals(1, f.wrongs)
        }
    }

    @Test
    fun releasedThenTheOtherKeyPassesApartEitherOrder() {
        for (order in listOf(listOf(60, 48), listOf(48, 60))) {
            val f = stalled(chord)
            f.onNoteOn(order[0], at = 0.0)
            f.onNoteOff(order[0])
            val second = f.onNoteOn(order[1], at = 1000.0)
            assertTrue(second.contains(TempoEvent.Apart(0)))
            assertTrue(second.contains(TempoEvent.Hit(0, order[1], 85.0)))
            assertFalse(f.stalled)
            assertEquals(2, f.hits)
            assertEquals(1, f.wrongs)
        }
    }

    @Test
    fun onTimeThenReleasedThenTheOtherKeyLatePassesApart() {
        for (order in listOf(listOf(60, 48), listOf(48, 60))) {
            val f = ElasticFollower(chord, HandSelection.BOTH, msPerWhole = 2000.0, toleranceMs = 100.0)
            f.advanceBy(0.0)
            f.onNoteOn(order[0], at = 0.0)
            assertEquals(1, f.hits)
            f.onNoteOff(order[0])
            f.advanceBy(0.2)
            assertTrue(f.stalled)
            val second = f.onNoteOn(order[1], at = 1000.0)
            assertTrue(second.contains(TempoEvent.Apart(0)))
            assertTrue(second.contains(TempoEvent.Hit(0, order[1], 85.0)))
            assertFalse(f.stalled)
            assertEquals(2, f.hits)
            assertEquals(1, f.wrongs)
        }
    }

    @Test
    fun anApartStallCountsOneMistakeAndDoesNotNeedARetry() {
        val f = stalled(chord)
        f.onNoteOn(60, at = 0.0)
        val second = f.onNoteOn(48, at = 1000.0)
        assertTrue(second.contains(TempoEvent.Apart(0)))
        assertTrue(second.contains(TempoEvent.Hit(0, 48, 85.0)))
        assertEquals(1, f.wrongs)
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
    }

    @Test
    fun aOneKeyStepAndPlayingOnTimeAreUnchanged() {
        val one = ElasticFollower(oneKey, HandSelection.RIGHT, msPerWhole = 2000.0, toleranceMs = 100.0)
        one.advanceBy(0.2)
        assertTrue(one.stalled)
        assertTrue(one.onNoteOn(60, at = 0.0).isNotEmpty())
        assertFalse(one.stalled)
        assertEquals(1, one.hits)

        val timed = ElasticFollower(chord, HandSelection.BOTH, msPerWhole = 2000.0, toleranceMs = 100.0)
        timed.advanceBy(0.0)
        timed.onNoteOn(60, at = 0.0)
        timed.onNoteOn(48, at = 10.0)
        assertFalse(timed.stalled)
        assertEquals(2, timed.hits)
        assertEquals(0, timed.wrongs)
    }

    @Test
    fun stallIgnoresAReleasedKeyThatBelongedToAnotherStep() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(48, Hand.LEFT, duration = 0.125))),
                ScoreStep(1, 0, 0.125, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.125), ScoreNote(64, Hand.RIGHT, duration = 0.125))),
            ),
            endTime = 0.5,
        )
        val f = ElasticFollower(score, HandSelection.BOTH, msPerWhole = 2000.0, toleranceMs = 180.0)
        f.advanceBy(0.0)
        f.advanceBy(0.05)
        assertEquals(listOf(TempoEvent.Hit(1, 62, (0.05 - 0.125) * 2000)), f.onNoteOn(62, at = 100.0))
        f.onNoteOff(62)
        f.advanceBy(0.05)
        assertTrue(f.stalled)
        val stalledHit = f.onNoteOn(48, at = 200.0)
        assertFalse(stalledHit.contains(TempoEvent.Apart(0)))
        assertEquals(0, f.wrongs)
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
        f.advanceBy(0.2)
        assertTrue(f.stalled)
        val last = f.onNoteOn(64, at = 2000.0)
        assertTrue(last.contains(TempoEvent.Apart(1)))
        assertTrue(last.any { it is TempoEvent.Hit && it.step == 1 && it.midi == 64 })
        assertFalse(f.stalled)
        assertEquals(3, f.hits)
        assertEquals(1, f.wrongs)
    }
}
