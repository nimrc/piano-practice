package com.nimrc.piano.practice

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The result of one pass. Scores are 0–100. [rhythm] is null in wait mode, where the
 * student sets the pace. [measureErrors] has one count (wrong + missed) per measure of the
 * whole score, for the heat map.
 */
data class PassResult(
    val expected: Int,
    val hits: Int,
    val misses: Int,
    val wrongs: Int,
    val pitch: Int,
    val rhythm: Int?,
    val meanAbsDeviationMs: Int?,
    val measureErrors: List<Int>,
) {
    /** What the speed ladder and the course compare with the pass mark. */
    val overall: Int get() = if (rhythm == null) pitch else ((pitch + rhythm) / 2.0).roundToInt()
}

/**
 * Collects one pass of follow events into a [PassResult].
 *
 * 音准分 = hits / (expected + wrong): a missed note and a wrong key each cost one.
 * 节奏分 (tempo mode) averages each hit's credit: full within [fullCreditMs] of the beat,
 * falling linearly to zero at [toleranceMs], the farthest a key still counts as a hit.
 */
class PassScorer(
    private val score: Score,
    hands: HandSelection,
    region: IntRange?,
    private val timed: Boolean,
    private val fullCreditMs: Double = 60.0,
    private val toleranceMs: Double = TempoFollower.DEFAULT_TOLERANCE_MS,
) {
    private val expected = score.stepsIn(region).sumOf { score.expected(it, hands).size }
    private val errors = IntArray(score.measureCount)
    private val deviations = mutableListOf<Double>()
    private var hits = 0
    private var misses = 0
    private var wrongs = 0

    val empty: Boolean get() = hits + misses + wrongs == 0

    fun hit(deviationMs: Double? = null) {
        hits++
        if (timed && deviationMs != null) deviations += deviationMs
    }

    fun wrong(step: Int) {
        wrongs++
        mark(step, 1)
    }

    fun missed(step: Int, count: Int) {
        misses += count
        mark(step, count)
    }

    private fun mark(step: Int, n: Int) {
        val m = score.steps.getOrNull(step)?.measure ?: return
        if (m in errors.indices) errors[m] += n
    }

    fun result(): PassResult {
        val pitch = if (expected + wrongs == 0) 100 else (100.0 * hits / (expected + wrongs)).roundToInt()
        val rhythm = if (!timed) null else if (deviations.isEmpty()) 0 else
            (100.0 * deviations.sumOf { credit(abs(it)) } / deviations.size).roundToInt()
        val meanDev = if (!timed || deviations.isEmpty()) null else deviations.sumOf { abs(it) }.div(deviations.size).roundToInt()
        return PassResult(expected, hits, misses, wrongs, pitch.coerceIn(0, 100), rhythm, meanDev, errors.toList())
    }

    private fun credit(d: Double): Double = when {
        d <= fullCreditMs -> 1.0
        d >= toleranceMs -> 0.0
        else -> 1 - (d - fullCreditMs) / (toleranceMs - fullCreditMs)
    }
}

/** Heat map buckets: 0 clean, 1 one error, 2 two or three, 3 four or more. */
fun heatLevel(errors: Int): Int = when {
    errors <= 0 -> 0
    errors == 1 -> 1
    errors <= 3 -> 2
    else -> 3
}

/**
 * 练难点: the measure with the most errors summed over [passes] (most recent last; only the
 * last [recent] count). Ties go to the earlier measure. Null when nothing went wrong.
 */
fun hardestMeasure(passes: List<List<Int>>, recent: Int = 3): Int? {
    val use = passes.takeLast(recent)
    val size = use.maxOfOrNull { it.size } ?: return null
    val sum = IntArray(size)
    use.forEach { p -> p.forEachIndexed { m, e -> sum[m] += e } }
    val best = sum.indices.maxByOrNull { sum[it] } ?: return null
    return if (sum[best] > 0) sum.indices.first { sum[it] == sum[best] } else null
}

/**
 * 渐进提速: settings for the speed ladder. [startBpm] is the absolute tempo a piece opens at;
 * [step] and [max] are in percent of the piece's target tempo.
 */
data class Ladder(val startBpm: Int = 60, val step: Int = 5, val passScore: Int = 90, val max: Int = 100)

/** A piece's tempo percent is clamped to this; wide enough that slow pieces still open at [Ladder.startBpm]. */
val TEMPO_PERCENT_RANGE = 20..300

/** The tempo percent a piece with no saved tempo opens at, so it plays at [startBpm] whatever its marked tempo. */
fun startTempoPercent(startBpm: Int, targetBpm: Int): Int =
    (startBpm * 100.0 / targetBpm).roundToInt().coerceIn(TEMPO_PERCENT_RANGE)

/** The tempo played at [percent] of [targetBpm]. */
fun tempoBpm(targetBpm: Int, percent: Int): Int = (targetBpm * percent / 100.0).roundToInt().coerceIn(20, 300)

/**
 * The tempo percent after a pass: a complete pass at or above the pass mark speeds up by
 * one step, capped at [Ladder.max]. Anything else keeps the tempo.
 */
fun nextTempoPercent(current: Int, result: PassResult, complete: Boolean, ladder: Ladder): Int =
    if (complete && result.overall >= ladder.passScore && current < ladder.max) minOf(ladder.max, current + ladder.step)
    else current
