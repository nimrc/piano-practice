package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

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
        val scale = TempoScale(88, 60)
        val good = result(12)
        val bad = result(9, missedAt = listOf(0, 1, 2)) // pitch 75, rhythm 100: overall 88
        assertEquals(63, scale.next(60, good, complete = true, passScore = 90))
        assertEquals(60, scale.next(60, bad, complete = true, passScore = 90))
        assertEquals(60, scale.next(60, good, complete = false, passScore = 90))
        assertEquals(88, scale.next(84, good, complete = true, passScore = 90))
        assertEquals(88, scale.next(88, good, complete = true, passScore = 90))
        // Already above 原速 (set by hand): left alone.
        assertEquals(96, scale.next(96, good, complete = true, passScore = 90))
    }

    @Test
    fun stepsWalkTheMetronomeMarksThroughBothAnchors() {
        val scale = TempoScale(88, Ladder().startBpm)
        assertEquals(60, scale.slow)
        val walk = generateSequence(scale.slow) { scale.up(it)?.takeIf { b -> b <= 88 } }.toList()
        assertEquals(listOf(60, 63, 66, 69, 72, 76, 80, 84, 88), walk)
        assertEquals(106, scale.max)
        assertEquals(104, scale.stops.last())
        assertNull(scale.up(104))
        assertEquals(40, scale.stops.first())
        assertNull(scale.down(40))
        // Off the marks: to the nearest stop above or below.
        assertEquals(54, scale.up(53))
        assertEquals(52, scale.down(53))
        // 103% of 88 is 91: down lands on 88.
        assertEquals(88, scale.down((88 * 1.03).roundToInt()))
        // A marked tempo off the list is an extra stop.
        val odd = TempoScale(90, 60)
        assertEquals(90, odd.up(88))
        assertEquals(92, odd.up(90))
        assertEquals(68, scale.percent(60))
        assertEquals(98, odd.percent(89))
        assertEquals(100, odd.percent(90))
    }

    @Test
    fun aPieceMarkedSlowerThanTheSlowAnchorOpensAtItsMarkedTempo() {
        val scale = TempoScale(50, 60)
        assertEquals(50, scale.slow)
        assertEquals(50, scale.target)
        assertEquals(60, scale.max)
        assertEquals(52, scale.up(50))
        assertEquals(60, scale.stops.last())
        assertEquals(50, scale.next(50, result(12), complete = true, passScore = 90))
        // A slow anchor off the marks is a stop too.
        assertEquals(65, TempoScale(88, 65).up(63))
    }

    @Test
    fun ladderFromSlowReachesTheMarkedTempoExactly() {
        val good = result(12)
        for (target in 30..200) {
            val scale = TempoScale(target, 60)
            val seen = generateSequence(scale.slow) { b -> scale.next(b, good, complete = true, passScore = 90).takeIf { it != b } }.toList()
            assertEquals(target, seen.last())
            assertTrue(seen.all { it <= target })
        }
    }

    @Test
    fun holdAccuracyDefaultsToNullAndPassesThroughScorer() {
        val scorer = PassScorer(score, HandSelection.BOTH, null, timed = true)
        repeat(12) { scorer.hit(0.0) }
        assertNull(scorer.result().holdAccuracy)
        val withHold = scorer.result(holdAccuracy = 83)
        assertEquals(83, withHold.holdAccuracy)
        assertEquals(100, withHold.overall)
    }

    @Test
    fun strictAndRelaxedTimingTolerancesScaleRhythmCredit() {
        val strict = PassScorer(
            score,
            HandSelection.BOTH,
            null,
            timed = true,
            fullCreditMs = TimingTolerance.STRICT.fullCreditMs,
            toleranceMs = TimingTolerance.STRICT.toleranceMs,
        )
        repeat(12) { strict.hit(75.0) } // halfway between 40 and 110 -> 50
        assertEquals(50, strict.result().rhythm)

        val relaxed = PassScorer(
            score,
            HandSelection.BOTH,
            null,
            timed = true,
            fullCreditMs = TimingTolerance.RELAXED.fullCreditMs,
            toleranceMs = TimingTolerance.RELAXED.toleranceMs,
        )
        repeat(12) { relaxed.hit(75.0) } // within 80ms full credit -> 100
        assertEquals(100, relaxed.result().rhythm)
    }

    @Test
    fun aRepeatedStepIsCountedOnceWhenItPasses() {
        val s = PassScorer(score, HandSelection.BOTH, null, timed = false)
        s.wrong(0)
        s.hit()
        val r = s.result()
        assertEquals(1, r.hits)
        assertEquals(1, r.wrongs)
        assertEquals(1, r.measureErrors[0])
    }

    @Test
    fun tieContinuationsAndGraceNotesAreNotExpected() {
        val score = Score(
            steps = listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5))),
                ScoreStep(1, 0, 0.25, listOf(ScoreNote(60, Hand.RIGHT, tieContinuation = true))),
                ScoreStep(2, 0, 0.5, listOf(ScoreNote(62, Hand.RIGHT, grace = true), ScoreNote(64, Hand.RIGHT, duration = 0.5))),
            ),
            endTime = 1.0,
        )
        val s = PassScorer(score, HandSelection.BOTH, null, true)
        s.hit(0.0)
        s.hit(0.0)
        val r = s.result()
        assertEquals(2, r.expected)
        assertEquals(100, r.pitch)
    }
}
