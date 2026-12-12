package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccompanimentTest {
    private fun r(vararg m: Int) = m.map { ScoreNote(it, Hand.RIGHT, duration = 0.25) }
    private fun l(vararg m: Int) = m.map { ScoreNote(it, Hand.LEFT, duration = 0.5) }
    private fun t(vararg m: Int) = m.map { ScoreNote(it, Hand.TEACHER, duration = 1.0) }

    // 4/4, two measures. Left hand on beats 1 and 3, right hand on every beat, teacher chord per bar.
    // Step 3 has only a left-hand note (an off-beat entry) and step 5 a tie continuation.
    private val score = Score(
        steps = listOf(
            ScoreStep(0, 0, 0.0, r(72) + l(48) + t(36, 43)),
            ScoreStep(1, 0, 0.25, r(74)),
            ScoreStep(2, 0, 0.5, r(76) + l(55)),
            ScoreStep(3, 0, 0.625, l(52)),
            ScoreStep(4, 1, 1.0, r(77) + t(41)),
            ScoreStep(5, 1, 1.5, listOf(ScoreNote(77, Hand.RIGHT, tieContinuation = true)) + l(53)),
        ),
        endTime = 2.0,
    )

    @Test
    fun channelsFollowTheHandSelection() {
        assertEquals(Channel.STUDENT, channelOf(Hand.LEFT, HandSelection.BOTH))
        assertEquals(Channel.OTHER_HAND, channelOf(Hand.LEFT, HandSelection.RIGHT))
        assertEquals(Channel.STUDENT, channelOf(Hand.RIGHT, HandSelection.RIGHT))
        assertEquals(Channel.TEACHER, channelOf(Hand.TEACHER, HandSelection.BOTH))
    }

    @Test
    fun teacherNotesAreNeverExpectedFromTheStudent() {
        assertEquals(setOf(72, 48), score.expected(score.steps[0], HandSelection.BOTH))
        assertTrue(score.hasTeacher)
    }

    @Test
    fun practisingRightHandTheAppPlaysLeftHandAndTeacherInTime() {
        val notes = playNotes(score, HandSelection.RIGHT, null, AUTO_CHANNELS)
        assertEquals(
            listOf(
                PlayNote(0.0, 48, 0.5, Channel.OTHER_HAND, 0),
                PlayNote(0.0, 36, 1.0, Channel.TEACHER, 0),
                PlayNote(0.0, 43, 1.0, Channel.TEACHER, 0),
                PlayNote(0.5, 55, 0.5, Channel.OTHER_HAND, 2),
                PlayNote(0.625, 52, 0.5, Channel.OTHER_HAND, 3),
                PlayNote(1.0, 41, 1.0, Channel.TEACHER, 4),
                PlayNote(1.5, 53, 0.5, Channel.OTHER_HAND, 5),
            ),
            notes,
        )
    }

    @Test
    fun bothHandsLeavesOnlyTheTeacherAndRegionTimesStartAtZero() {
        val notes = playNotes(score, HandSelection.BOTH, 1..1, AUTO_CHANNELS)
        assertEquals(listOf(PlayNote(0.0, 41, 1.0, Channel.TEACHER, 4)), notes)
    }

    @Test
    fun demoPlaysEverythingButTieContinuations() {
        val all = playNotes(score, HandSelection.BOTH, null, Channel.entries.toSet())
        assertEquals(1, all.count { it.midi == 77 })
        assertEquals(11, all.size)
    }

    @Test
    fun noteQueueHandsOutEachNoteOnceInTimeOrder() {
        val q = NoteQueue(playNotes(score, HandSelection.RIGHT, null, AUTO_CHANNELS))
        assertEquals(3, q.due(0.1).size)
        assertTrue(q.due(0.1).isEmpty())
        assertEquals(listOf(55, 52), q.due(0.7).map { it.midi })
        assertEquals(listOf(41, 53), q.due(5.0).map { it.midi })
        assertTrue(q.done)
    }

    @Test
    fun waitModePlaysTheSameStepAtOnceAndSkippedStepsAtTempo() {
        // Right hand completes step 2; the cursor jumps to 4, skipping the left-hand-only step 3.
        val notes = waitAccompaniment(score, HandSelection.RIGHT, null, from = 2, to = 4, msPerWhole = 2000.0)
        assertEquals(
            listOf(
                TimedNote(0.0, 55, 1000.0, Channel.OTHER_HAND),
                TimedNote(250.0, 52, 1000.0, Channel.OTHER_HAND),
            ),
            notes,
        )
    }

    @Test
    fun waitModeAtTheEndRunsToTheRegionEnd() {
        val notes = waitAccompaniment(score, HandSelection.RIGHT, 0..0, from = 2, to = null, msPerWhole = 2000.0)
        assertEquals(listOf(55, 52), notes.map { it.midi })
        val last = waitAccompaniment(score, HandSelection.RIGHT, null, from = 4, to = null, msPerWhole = 2000.0)
        assertEquals(listOf(TimedNote(0.0, 41, 2000.0, Channel.TEACHER), TimedNote(1000.0, 53, 1000.0, Channel.OTHER_HAND)), last)
    }

    @Test
    fun mixScalesVelocityAndMutesAtZero() {
        val mix = Mix(student = 1f, otherHand = 0.5f, teacher = 0f)
        assertEquals(80, mix.velocity(Channel.STUDENT))
        assertEquals(40, mix.velocity(Channel.OTHER_HAND))
        assertNull(mix.velocity(Channel.TEACHER))
    }

    @Test
    fun demoPlaysGraceNotesJustBeforeTheirMainNoteButWaitModeLeavesThemOut() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, r(72)),
                ScoreStep(1, 0, 0.5, listOf(ScoreNote(47, Hand.LEFT, duration = 0.125, grace = true)) + l(48)),
            ),
            endTime = 1.0,
        )
        val demo = playNotes(score, HandSelection.BOTH, null, Channel.entries.toSet())
        val grace = demo.single { it.midi == 47 }
        assertEquals(0.5 - GRACE_LENGTH, grace.time, 1e-9)
        assertEquals(GRACE_LENGTH, grace.duration, 1e-9)
        assertEquals(0.5, demo.single { it.midi == 48 }.time, 1e-9)
        val wait = waitAccompaniment(score, HandSelection.RIGHT, null, 0, null, 2000.0)
        assertEquals(listOf(48), wait.map { it.midi })
    }
}
