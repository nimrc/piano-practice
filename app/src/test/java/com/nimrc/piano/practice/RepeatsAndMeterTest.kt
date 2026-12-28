package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The preparatory-drill shape: drill 1 is two 4/4 bars between repeat signs, drill 2 two 3/4
 * bars between repeat signs. The cursor unrolls repeats, so measure indices go back.
 */
class RepeatsAndMeterTest {
    private val bars = listOf(
        0 to listOf(60, 62, 64, 65),
        1 to listOf(67, 65, 64, 62),
        0 to listOf(60, 62, 64, 65),
        1 to listOf(67, 65, 64, 62),
        2 to listOf(60, 64, 67),
        3 to listOf(60),
        2 to listOf(60, 64, 67),
        3 to listOf(60),
    )
    private val score: Score = run {
        val steps = mutableListOf<ScoreStep>()
        var t = 0.0
        for ((m, notes) in bars) {
            val len = if (m < 2) 0.25 else if (notes.size == 1) 0.75 else 0.25
            for (n in notes) {
                steps += ScoreStep(steps.size, m, t, listOf(ScoreNote(n, Hand.RIGHT, duration = len)))
                t += len
            }
        }
        Score(steps, t, listOf(TimeSignature(4, 4), TimeSignature(4, 4), TimeSignature(3, 4), TimeSignature(3, 4)))
    }

    @Test
    fun theSampleUnrollsToTheExpectedTimeline() {
        assertEquals(24, score.steps.size)
        assertEquals(7.0, score.endTime, 1e-9)
        assertEquals(4, score.measureCount)
    }

    @Test
    fun aRegionCoveringARepeatedDrillIncludesTheRepeat() {
        assertEquals(0..15, score.stepRange(0..1))
        assertEquals(0.0..4.0, score.span(0..1))
        assertEquals(16..23, score.stepRange(2..3))
        assertEquals(4.0..7.0, score.span(2..3))
    }

    @Test
    fun aRegionInsideARepeatUsesItsFirstOccurrence() {
        assertEquals(4..7, score.stepRange(1..1))
        assertEquals(1.0..2.0, score.span(1..1))
    }

    @Test
    fun aRegionAcrossARepeatSignTakesThePassThatReachesTheNextBar() {
        // Bars 2–3: the second time through bar 2 leads on into bar 3.
        assertEquals(12..18, score.stepRange(1..2))
    }

    @Test
    fun countInUsesTheRegionsFirstBar() {
        assertEquals(4, score.beatsIn(score.firstMeasure(null)))
        assertEquals(3, score.beatsIn(score.firstMeasure(2..3)))
        assertEquals(4, score.beatsIn(score.firstMeasure(1..2)))
    }

    @Test
    fun downbeatsFollowMeterChangesAndRepeats() {
        assertEquals(setOf(0L, 4L, 8L, 12L, 16L, 19L, 22L, 25L), score.downbeats(null))
        assertEquals(setOf(0L, 3L, 6L, 9L), score.downbeats(2..3))
    }

    @Test
    fun waitModeLoopsADrillThroughItsRepeat() {
        val f = WaitFollower(score, HandSelection.BOTH, loop = 2..3)
        assertEquals(16, f.position)
        val played = mutableListOf<Int>()
        repeat(8) {
            played += f.position
            // Strike the step's keys and lift them: remaining now excludes keys still
            // physically down, so a repeated note must be struck fresh.
            val keys = f.remaining.sorted()
            assertTrue("step ${f.position} has keys to strike", keys.isNotEmpty())
            val events = mutableListOf<FollowEvent>()
            for (midi in keys) events += f.onNoteOn(midi)
            if (it == 7) assertEquals(listOf(FollowEvent.Advanced(23, 16, wrapped = true)), events)
            for (midi in keys) f.onNoteOff(midi)
        }
        assertEquals((16..23).toList(), played)
    }

    @Test
    fun waitModeWithoutLoopGoesThroughEveryRepeat() {
        val f = WaitFollower(score, HandSelection.BOTH)
        var n = 0
        while (!f.finished && n < 30) {
            val keys = f.remaining.sorted()
            assertTrue("step ${f.position} has keys to strike", keys.isNotEmpty())
            if (keys.isEmpty()) break
            for (midi in keys) f.onNoteOn(midi)
            for (midi in keys) f.onNoteOff(midi)
            n++
        }
        assertEquals(24, n)
    }

    @Test
    fun tempoModeFollowsAThreeFourDrillAndItsRepeat() {
        val ms = 2000.0 // whole note at 120 quarter bpm
        val f = TempoFollower(score, HandSelection.BOTH, region = 2..3, msPerWhole = ms)
        assertEquals(listOf<TempoEvent>(TempoEvent.Moved(16)), f.advanceTo(0.0))
        // The dotted half of bar 3 is at 0.75, the repeat of bar 2 at 1.5.
        assertEquals(19, (f.onNoteOn(60, 0.75) as TempoEvent.Hit).step)
        assertEquals(20, (f.onNoteOn(60, 1.5 + 0.01) as TempoEvent.Hit).step)
        f.advanceTo(3.0 + 0.2)
        assertTrue(f.finished)
        assertEquals(2, f.hits)
        assertEquals(6, f.misses)
    }

    @Test
    fun errorsInBothPassesOfARepeatAddUpInTheirMeasure() {
        val s = PassScorer(score, HandSelection.BOTH, null, timed = false)
        s.wrong(4) // bar 2, first time
        s.missed(12, 1) // bar 2, second time
        s.wrong(20) // bar 3 (index 2), repeat
        assertEquals(listOf(0, 2, 1, 0), s.result().measureErrors)
    }

    @Test
    fun accompanimentForARepeatedRegionRunsThroughTheRepeat() {
        val notes = playNotes(score, HandSelection.LEFT, 2..3, AUTO_CHANNELS)
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.5, 1.75, 2.0, 2.25), notes.map { it.time })
    }

    @Test
    fun oneHandPiecesMoveEveryStudentNoteToThatHand() {
        val left = score.withStudentHand(Hand.LEFT)
        assertTrue(left.steps.all { s -> s.notes.all { it.hand == Hand.LEFT } })
        assertEquals(setOf(60), left.expected(left.steps[0], HandSelection.LEFT))
        assertTrue(left.expected(left.steps[0], HandSelection.RIGHT).isEmpty())
        assertEquals(score.signatures, left.signatures)
    }
}
