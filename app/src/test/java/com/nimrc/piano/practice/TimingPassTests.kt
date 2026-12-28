package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Timing mistakes are counted and shown, but they never hold the student back. */
class TimingPassWaitTests {
    private val msPerWhole = 2000.0
    private val tol = 180.0

    private fun chord() = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 0.5,
    )

    private fun dotted() = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.75))),
            ScoreStep(1, 0, 0.75, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 1.0,
    )

    private fun dottedOverTeacher() = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.75), ScoreNote(48, Hand.TEACHER, duration = 0.25))),
            ScoreStep(1, 0, 0.25, listOf(ScoreNote(50, Hand.TEACHER, duration = 0.25))),
            ScoreStep(2, 0, 0.5, listOf(ScoreNote(52, Hand.TEACHER, duration = 0.25))),
            ScoreStep(3, 0, 0.75, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
        ),
        endTime = 1.0,
    )

    private fun hold(score: Score, hands: HandSelection = HandSelection.RIGHT, loop: IntRange? = null) =
        WaitFollower(score, hands, loop, toleranceMs = tol, holdFullBeats = true, msPerWhole = msPerWhole)

    private fun isApart(events: List<FollowEvent>) = events.any { it is FollowEvent.Apart }
    private fun isShort(events: List<FollowEvent>) = events.any { it is FollowEvent.Short }

    @Test
    fun chordThreeHundredMsApartAllDownCountsApartThenHoldsAndAdvancesOnTime() {
        val f = hold(chord())
        f.onNoteOn(60, at = 0.0)
        val done = f.onNoteOn(64, at = 300.0)
        assertTrue(isApart(done))
        assertTrue(done.contains(FollowEvent.Holding(0)))
        assertTrue(f.holding)
        assertEquals(0, f.position)
        assertEquals(1, f.mistakes.count { it is FollowEvent.Apart })
        assertTrue(f.tick(300.0 + 499).isEmpty())
        assertTrue(f.tick(300.0 + 500).contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertEquals(1, f.position)
        assertEquals(0, f.correctSteps)
    }

    @Test
    fun chordWithTheFirstKeyAlreadyUpWaitsForIt() {
        val f = hold(chord())
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60, at = 20.0)
        val done = f.onNoteOn(64, at = 300.0)
        // A released key no longer counts: the chord waits for it instead of going apart.
        assertTrue(done.contains(FollowEvent.Partial(0, setOf(60))))
        assertFalse(done.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertFalse(f.holding)
        assertEquals(0, f.position)
        assertTrue(f.mistakes.isEmpty())
    }

    @Test
    fun threeBeatNoteReleasedAfterOneBeatIsShortAndTheNextKeyCounts() {
        val f = hold(dotted())
        assertEquals(listOf(FollowEvent.Holding(0)), f.onNoteOn(60, at = 0.0))
        val released = f.onNoteOff(60, at = 500.0)
        assertTrue(isShort(released))
        assertTrue(released.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertEquals(1, f.position)
        assertFalse(f.holding)
        assertTrue(f.onNoteOn(62, at = 520.0).contains(FollowEvent.Holding(1)))
        assertEquals(1, f.position)
        assertEquals(1, f.mistakes.count { it is FollowEvent.Short })
    }

    @Test
    fun shortReleaseInAPieceWithTeacherOnlyStepsGoesToTheNextStudentStep() {
        val f = hold(dottedOverTeacher())
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        val released = f.onNoteOff(60, at = 500.0)
        assertTrue(isShort(released))
        assertTrue(released.contains(FollowEvent.Advanced(0, 3, wrapped = false)))
        assertEquals(3, f.position)
        assertTrue(f.onNoteOn(62, at = 520.0).contains(FollowEvent.Holding(3)))
    }

    @Test
    fun nextKeyAtOneBeatOfThreeStartsTheNextHoldWithoutAShort() {
        val f = hold(dotted())
        f.onNoteOn(60, at = 0.0)
        val events = f.onNoteOn(62, at = 500.0)
        assertFalse(isShort(events))
        assertTrue(events.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertTrue(events.contains(FollowEvent.Holding(1)))
        assertEquals(1, f.position)
        assertTrue(f.holding)
        assertTrue(f.mistakes.none { it is FollowEvent.Wrong })
        assertTrue(f.tick(500.0 + 499).isEmpty())
        assertTrue(f.tick(500.0 + 500).contains(FollowEvent.Finished(1)))
        assertTrue(f.finished)
    }

    @Test
    fun apartThenReleasedAtWrittenDurationCountsOneMistakeAndHolds() {
        val f = hold(chord())
        f.onNoteOn(60, at = 0.0)
        val done = f.onNoteOn(64, at = 300.0)
        assertTrue(isApart(done))
        assertTrue(done.contains(FollowEvent.Holding(0)))
        assertTrue(f.holding)
        val released = f.onNoteOff(60, at = 820.0)
        assertFalse(isShort(released))
        assertFalse(released.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertEquals(0, f.position)
        assertEquals(1, f.mistakes.size)
        assertTrue(f.mistakes.any { it is FollowEvent.Apart })
    }

    @Test
    fun twoKeyChordBothReleasedEarlyAtDifferentTimesCountsOneMistake() {
        val f = hold(chord())
        f.onNoteOn(60, at = 0.0)
        f.onNoteOn(64, at = 20.0)
        assertTrue(f.holding)
        val first = f.onNoteOff(60, at = 40.0)
        assertTrue(isShort(first))
        assertEquals(1, f.position)
        val second = f.onNoteOff(64, at = 80.0)
        assertFalse(isShort(second))
        assertEquals(1, f.mistakes.count { it is FollowEvent.Short })
        assertEquals(1, f.mistakes.size)
    }

    @Test
    fun releasedFirstKeyWaitsUntilPressedAgain() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = hold(score)
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60, at = 10.0)
        assertTrue(f.onNoteOn(64, at = 100.0).contains(FollowEvent.Partial(0, setOf(60))))
        assertEquals(0, f.position)
        val again = f.onNoteOn(60, at = 120.0)
        assertTrue(again.contains(FollowEvent.Holding(0)))
        assertTrue(f.mistakes.isEmpty())
        assertTrue(f.holding)
        assertEquals(0, f.position)
    }

    @Test
    fun releasedFirstKeyWaitsEvenWhenTheNextStepHasTheSameKeys() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = hold(score)
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60, at = 10.0)
        assertTrue(f.onNoteOn(64, at = 100.0).contains(FollowEvent.Partial(0, setOf(60))))
        assertEquals(0, f.position)
        val again = f.onNoteOn(60, at = 120.0)
        assertTrue(again.contains(FollowEvent.Holding(0)))
        assertEquals(0, f.position)
        assertTrue(f.holding)
    }

    @Test
    fun shortLastStepOfAPieceFinishesByReleaseAndByEarlyKey() {
        val score = Score(
            steps = listOf(ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.75)))),
            endTime = 0.75,
        )
        val byRelease = hold(score)
        byRelease.onNoteOn(60, at = 0.0)
        val released = byRelease.onNoteOff(60, at = 200.0)
        assertTrue(isShort(released))
        assertTrue(released.contains(FollowEvent.Finished(0)))
        assertTrue(byRelease.finished)

        val two = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.75))),
            ),
            endTime = 1.0,
        )
        val byKey = hold(two)
        byKey.onNoteOn(60, at = 0.0)
        byKey.tick(500.0)
        byKey.onNoteOn(62, at = 500.0)
        val early = byKey.onNoteOff(62, at = 700.0)
        assertTrue(isShort(early))
        assertTrue(early.contains(FollowEvent.Finished(1)))
        assertTrue(byKey.finished)
    }

    @Test
    fun apartLastStepOfAPieceFinishes() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.25,
        )
        val down = hold(score)
        down.onNoteOn(60, at = 0.0)
        val held = down.onNoteOn(64, at = 300.0)
        assertTrue(isApart(held))
        assertTrue(held.contains(FollowEvent.Holding(0)))
        assertTrue(down.tick(300.0 + 500).contains(FollowEvent.Finished(0)))

        val up = hold(score)
        up.onNoteOn(60, at = 0.0)
        up.onNoteOff(60, at = 10.0)
        val gone = up.onNoteOn(64, at = 300.0)
        assertTrue(gone.contains(FollowEvent.Partial(0, setOf(60))))
        assertFalse(gone.contains(FollowEvent.Finished(0)))
        assertFalse(up.finished)
        assertEquals(0, up.position)
    }

    @Test
    fun shortAndApartLastStepOfALoopWrapByReleaseAndByEarlyKey() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25), ScoreNote(65, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val looped = hold(score, loop = 0..0)
        looped.onNoteOn(60, at = 0.0)
        looped.tick(500.0)
        looped.onNoteOn(62, at = 500.0)
        looped.onNoteOn(65, at = 520.0)
        assertTrue(looped.holding)
        val released = looped.onNoteOff(62, at = 540.0)
        assertTrue(isShort(released))
        assertTrue(released.contains(FollowEvent.Advanced(1, 0, wrapped = true)))
        assertEquals(0, looped.position)

        val early = hold(score, loop = 0..0)
        early.onNoteOn(60, at = 0.0)
        early.tick(500.0)
        early.onNoteOn(62, at = 500.0)
        early.onNoteOn(65, at = 520.0)
        // The wrap key at any time finishes the hold and starts the new pass.
        val wrap = early.onNoteOn(60, at = 600.0)
        assertFalse(isShort(wrap))
        assertTrue(wrap.contains(FollowEvent.Advanced(1, 0, wrapped = true)))
        assertEquals(0, early.position)
        assertTrue(wrap.contains(FollowEvent.Holding(0)))

        val apart = hold(score, loop = 0..0)
        apart.onNoteOn(60, at = 0.0)
        apart.tick(500.0)
        apart.onNoteOn(62, at = 500.0)
        apart.onNoteOff(62, at = 510.0)
        val stayed = apart.onNoteOn(65, at = 800.0)
        assertTrue(stayed.contains(FollowEvent.Partial(1, setOf(62))))
        assertFalse(stayed.contains(FollowEvent.Advanced(1, 0, wrapped = true)))
        assertEquals(1, apart.position)
        apart.onNoteOff(65, at = 810.0)
        apart.onNoteOn(62, at = 820.0)
        assertTrue(apart.onNoteOn(65, at = 830.0).contains(FollowEvent.Holding(1)))
        assertTrue(apart.tick(830.0 + 500).contains(FollowEvent.Advanced(1, 0, wrapped = true)))
        assertEquals(0, apart.position)
    }

    @Test
    fun holdOffApartAdvancesAndWouldPlayAccompaniment() {
        val f = WaitFollower(chord(), HandSelection.RIGHT, toleranceMs = tol, holdFullBeats = false, msPerWhole = msPerWhole)
        f.onNoteOn(60, at = 0.0)
        val done = f.onNoteOn(64, at = 300.0)
        assertTrue(isApart(done))
        assertTrue(done.contains(FollowEvent.Advanced(0, 1, wrapped = false)))
        assertFalse(f.holding)
        assertEquals(1, f.position)
    }

    @Test
    fun skipDoesNotCountAsACorrectStep() {
        val f = hold(
            Score(
                steps = listOf(
                    ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                    ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25))),
                    ScoreStep(2, 0, 0.5, listOf(ScoreNote(64, Hand.RIGHT, duration = 0.25))),
                ),
                endTime = 0.75,
            ),
        )
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        assertEquals(1, f.position)
        f.skip()
        assertEquals(2, f.position)
        f.onNoteOn(64, at = 600.0)
        f.tick(1100.0)
        assertTrue(f.finished)
        assertEquals(2, f.correctSteps)
    }

    @Test
    fun releasedKeyOnLoopLastStepWaitsUntilPressedAgain() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.25), ScoreNote(65, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.5,
        )
        val f = hold(score, loop = 0..0)
        f.onNoteOn(60, at = 0.0)
        f.tick(500.0)
        f.onNoteOn(62, at = 500.0)
        f.onNoteOff(62, at = 510.0)
        assertTrue(f.onNoteOn(65, at = 800.0).contains(FollowEvent.Partial(1, setOf(62))))
        assertEquals(1, f.position)
        val again = f.onNoteOn(62, at = 820.0)
        assertTrue(again != listOf(FollowEvent.Ignored))
        assertEquals(1, f.position)
    }

    @Test
    fun skipAdvancesPastAPartialChord() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(69, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 0.75,
        )
        val f = hold(score)
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60, at = 10.0)
        assertTrue(f.onNoteOn(64, at = 100.0).contains(FollowEvent.Partial(0, setOf(60))))
        assertEquals(0, f.position)
        f.skip()
        assertEquals(1, f.position)
        assertEquals(listOf(FollowEvent.Wrong(1, 60)), f.onNoteOn(60, at = 120.0))
    }

    @Test
    fun wrongPitchStillWaits() {
        val f = hold(chord())
        assertEquals(listOf(FollowEvent.Wrong(0, 61)), f.onNoteOn(61, at = 0.0))
        assertEquals(0, f.position)
        assertFalse(f.holding)
        f.onNoteOn(60, at = 10.0)
        assertEquals(0, f.position)
        assertTrue(f.onNoteOn(64, at = 20.0).contains(FollowEvent.Holding(0)))
    }

    @Test
    fun randomPlayContainingEveryStepsRightKeysAlwaysReachesTheEnd() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.25), ScoreNote(64, Hand.RIGHT, duration = 0.25))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(62, Hand.RIGHT, duration = 0.5))),
                ScoreStep(2, 0, 0.75, listOf(ScoreNote(65, Hand.RIGHT, duration = 0.25), ScoreNote(69, Hand.RIGHT, duration = 0.25))),
                ScoreStep(3, 1, 1.0, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.25))),
            ),
            endTime = 1.25,
        )
        val rng = Random(22)
        for (trial in 0 until 40) {
            val f = hold(score)
            var t = 0.0
            var guardCount = 0
            while (!f.finished) {
                guardCount++
                assertTrue("trial $trial stuck at ${f.position}", guardCount < 80)
                if (guardCount >= 80) break
                if (f.holding) {
                    when (rng.nextInt(3)) {
                        0 -> {
                            t += 20
                            val key = score.expected(score.steps[f.position], HandSelection.RIGHT).sorted().first()
                            val before = f.position
                            val events = f.onNoteOff(key, at = t)
                            if (isShort(events)) {
                                assertTrue(
                                    "a timing mistake must not leave the cursor on the same step",
                                    f.finished || f.position != before,
                                )
                            }
                        }
                        1 -> {
                            val next = f.nextStudentStep()
                            if (next != null) {
                                t += 30
                                val key = score.expected(score.steps[next], HandSelection.RIGHT).sorted().first()
                                val before = f.position
                                val events = f.onNoteOn(key, at = t)
                                if (isShort(events)) assertTrue(f.position != before)
                            } else {
                                t += 2000
                                f.tick(t)
                            }
                        }
                        else -> {
                            t += 2000
                            f.tick(t)
                        }
                    }
                    assertAtMostOneTimingMistakePerStep(f, trial)
                    continue
                }
                val want = (if (f.remaining.isEmpty()) score.expected(score.steps[f.position], HandSelection.RIGHT) else f.remaining).toList()
                val midi = want.shuffled(rng).firstOrNull() ?: break
                t += (rng.nextInt(400) + 1).toDouble()
                val before = f.position
                val events = f.onNoteOn(midi, at = t)
                if (isApart(events)) {
                    assertTrue("trial $trial apart holds its step and starts its hold", f.position == before && f.holding)
                    t += 5
                    for (key in score.expected(score.steps[f.position], HandSelection.RIGHT)) {
                        f.onNoteOff(key, at = t)
                    }
                    assertAtMostOneTimingMistakePerStep(f, trial)
                    continue
                }
                if (isShort(events)) {
                    assertTrue(
                        "trial $trial timing mistake left the cursor on $before",
                        f.finished || f.position != before || f.holding,
                    )
                }
                if (rng.nextInt(2) == 0) {
                    t += 5
                    f.onNoteOff(midi, at = t)
                }
                assertAtMostOneTimingMistakePerStep(f, trial)
            }
            assertTrue("trial $trial", f.finished)
            assertAtMostOneTimingMistakePerStep(f, trial)
        }
    }

    private fun assertAtMostOneTimingMistakePerStep(f: WaitFollower, trial: Int) {
        val steps = f.mistakes.mapNotNull {
            when (it) {
                is FollowEvent.Apart -> it.step
                is FollowEvent.Short -> it.step
                is FollowEvent.SpanShort -> it.step
                else -> null
            }
        }
        assertEquals("trial $trial two timing mistakes on one step: $steps", steps.size, steps.toSet().size)
    }
}

class TimingPassElasticTests {
    private val chord = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5), ScoreNote(64, Hand.RIGHT, duration = 0.5))),
            ScoreStep(1, 0, 0.5, listOf(ScoreNote(67, Hand.RIGHT, duration = 0.5))),
        ),
        endTime = 1.0,
    )

    @Test
    fun elasticStallPressReleasePressTheOtherCountsOneApartPassesAndCountsBothHits() {
        val f = ElasticFollower(chord, HandSelection.RIGHT, msPerWhole = 2000.0, toleranceMs = 100.0)
        f.advanceBy(0.2)
        assertTrue(f.stalled)
        f.onNoteOn(60, at = 0.0)
        assertEquals(1, f.hits)
        f.onNoteOff(60)
        val second = f.onNoteOn(64, at = 400.0)
        assertTrue(second.any { it is TempoEvent.Apart })
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
        assertEquals(1, f.wrongs)
        val stalledAt = f.virtualElapsed
        val moved = f.advanceBy(0.1)
        assertTrue(moved.isNotEmpty() || f.virtualElapsed > stalledAt)
        assertFalse(f.stalled)
    }

    @Test
    fun elasticOnTimeChordIsNotJudgedForTogetherness() {
        val f = ElasticFollower(chord, HandSelection.RIGHT, msPerWhole = 2000.0, toleranceMs = 100.0)
        f.advanceBy(0.0)
        f.onNoteOn(60, at = 0.0)
        f.onNoteOff(60)
        f.onNoteOn(64, at = 20.0)
        assertFalse(f.stalled)
        assertEquals(2, f.hits)
        assertEquals(0, f.wrongs)
    }
}
