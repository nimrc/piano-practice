package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScoringTest {
    // Three measures of four quarter notes, right hand only: 12 expected notes.
    private val score = Score(
        steps = (0 until 12).map { i -> ScoreStep(i, i / 4, i * 0.25, listOf(ScoreNote(60 + i, Hand.RIGHT))) },
        endTime = 3.0,
    )

    private fun result(hits: Int, deviation: Double = 0.0, timed: Boolean = true, wrongAt: List<Int> = emptyList(), missedAt: List<Int> = emptyList()): PassResult {
        val s = PassScorer(score, HandSelection.BOTH, null, timed)
        repeat(hits) { s.hit(deviation) }
        wrongAt.forEach(s::wrong)
        missedAt.forEach { s.missed(it, 1) }
        return s.result()
    }

    @Test
    fun cleanPassScoresFull() {
        val r = result(12)
        assertEquals(100, r.pitch)
        assertEquals(100, r.rhythm)
        assertEquals(100, r.overall)
        assertEquals(listOf(0, 0, 0), r.measureErrors)
    }

    @Test
    fun missedAndWrongNotesLowerThePitchScoreAndLandInTheirMeasure() {
        val r = result(10, missedAt = listOf(5, 6), wrongAt = listOf(9))
        // 10 / (12 + 1)
        assertEquals(77, r.pitch)
        assertEquals(2, r.misses)
        assertEquals(1, r.wrongs)
        assertEquals(listOf(0, 2, 1), r.measureErrors)
    }

    @Test
    fun rhythmCreditFallsFromSixtyToOneEightyMs() {
        assertEquals(100, result(12, deviation = -60.0).rhythm)
        assertEquals(50, result(12, deviation = 120.0).rhythm)
        assertEquals(0, result(12, deviation = 180.0).rhythm)
        val r = result(12, deviation = 120.0)
        assertEquals(120, r.meanAbsDeviationMs)
        assertEquals(75, r.overall)
    }

    @Test
    fun waitModeHasNoRhythmScore() {
        val r = result(12, timed = false, wrongAt = listOf(0, 1, 2))
        assertNull(r.rhythm)
        assertNull(r.meanAbsDeviationMs)
        assertEquals(80, r.pitch)
        assertEquals(80, r.overall)
        assertEquals(listOf(3, 0, 0), r.measureErrors)
    }

    @Test
    fun expectedCountsOnlyTheRegionAndHands() {
        val s = PassScorer(score, HandSelection.LEFT, null, timed = false)
        assertEquals(0, s.result().expected)
        val region = PassScorer(score, HandSelection.BOTH, 1..2, timed = false)
        assertEquals(8, region.result().expected)
    }

    @Test
    fun heatLevels() {
        assertEquals(listOf(0, 1, 2, 2, 3, 3), listOf(0, 1, 2, 3, 4, 9).map(::heatLevel))
    }

    @Test
    fun hardestMeasureSumsRecentPassesAndPrefersTheEarlierOnATie() {
        assertNull(hardestMeasure(emptyList()))
        assertNull(hardestMeasure(listOf(listOf(0, 0, 0))))
        assertEquals(1, hardestMeasure(listOf(listOf(0, 2, 0), listOf(1, 1, 0))))
        assertEquals(0, hardestMeasure(listOf(listOf(2, 2, 0))))
        // Only the last three passes count: the old disaster in measure 2 is forgotten.
        assertEquals(0, hardestMeasure(listOf(listOf(0, 0, 9), listOf(1, 0, 0), listOf(1, 0, 0), listOf(0, 0, 1))))
    }

    @Test
    fun ladderSpeedsUpOnlyAfterACompletePassAtThePassMark() {
        val ladder = Ladder(step = 5, passScore = 90)
        val good = result(12)
        val bad = result(9, missedAt = listOf(0, 1, 2)) // pitch 75, rhythm 100: overall 88
        assertEquals(65, nextTempoPercent(60, good, complete = true, ladder))
        assertEquals(60, nextTempoPercent(60, bad, complete = true, ladder))
        assertEquals(60, nextTempoPercent(60, good, complete = false, ladder))
        assertEquals(100, nextTempoPercent(97, good, complete = true, ladder))
        assertEquals(100, nextTempoPercent(100, good, complete = true, ladder))
        // Already above target (set by hand): left alone.
        assertEquals(110, nextTempoPercent(110, good, complete = true, ladder))
    }

    @Test
    fun piecesOpenAtSixtyBpmWhateverTheirMarkedTempo() {
        val start = Ladder().startBpm
        assertEquals(60, start)
        // Marked ♩ = 88: 68%, which plays at 60.
        assertEquals(68, startTempoPercent(start, 88))
        assertEquals(60, tempoBpm(88, startTempoPercent(start, 88)))
        // Marked slower than 60: above 100%, still 60.
        assertEquals(120, startTempoPercent(start, 50))
        assertEquals(60, tempoBpm(50, startTempoPercent(start, 50)))
        // No marking: the screen falls back to ♩ = 80.
        assertEquals(60, tempoBpm(80, startTempoPercent(start, 80)))
        for (target in 20..240) assertEquals(60.0, tempoBpm(target, startTempoPercent(start, target)).toDouble(), target / 200.0 + 0.5)
        // A ladder at or past its max leaves a slow piece's start alone.
        assertEquals(120, nextTempoPercent(120, result(12), complete = true, Ladder()))
    }
}
