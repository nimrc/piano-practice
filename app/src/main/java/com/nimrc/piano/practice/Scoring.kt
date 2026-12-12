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
    val holdAccuracy: Int? = null,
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

    fun result(holdAccuracy: Int? = null): PassResult {
        val pitch = if (expected + wrongs == 0) 100 else (100.0 * hits / (expected + wrongs)).roundToInt()
        val rhythm = if (!timed) null else if (deviations.isEmpty()) 0 else
            (100.0 * deviations.sumOf { credit(abs(it)) } / deviations.size).roundToInt()
        val meanDev = if (!timed || deviations.isEmpty()) null else deviations.sumOf { abs(it) }.div(deviations.size).roundToInt()
        return PassResult(expected, hits, misses, wrongs, pitch.coerceIn(0, 100), rhythm, meanDev, errors.toList(), holdAccuracy)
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

/** 渐进提速: [startBpm] is the slow anchor a piece opens at; a pass at [passScore] or above moves up one metronome mark. */
data class Ladder(val startBpm: Int = 60, val passScore: Int = 90)

/** The marks on a mechanical metronome. */
val METRONOME_MARKS = listOf(
    40, 42, 44, 46, 48, 50, 52, 54, 56, 58, 60, 63, 66, 69, 72, 76, 80, 84, 88, 92, 96,
    100, 104, 108, 112, 116, 120, 126, 132, 138, 144, 152, 160, 168, 176, 184, 192, 200, 208,
)

/**
 * The tempo stops of one piece marked [target] bpm: the metronome marks plus 慢速 [slow] and
 * 原速 [target], up to 120% of [target], so stepping always passes through both anchors.
 */
class TempoScale(val target: Int, startBpm: Int) {
    /** 慢速: [startBpm], or the marked tempo when that is slower; never faster than written. */
    val slow = minOf(startBpm, target)
    val max = (target * 1.2).roundToInt()
    val stops = (METRONOME_MARKS + target + slow).filter { it <= max }.distinct().sorted()

    /** The next stop above [bpm], null at the top. */
    fun up(bpm: Int): Int? = stops.firstOrNull { it > bpm }

    /** The next stop below [bpm], null at the bottom. */
    fun down(bpm: Int): Int? = stops.lastOrNull { it < bpm }

    /** Rounded down, so it reads 100% only from 原速 on and an integer pass threshold compares like the bpm. */
    fun percent(bpm: Int): Int = bpm * 100 / target

    /** The tempo after a pass: a complete pass at the pass mark goes up one stop until 原速. Anything else keeps it. */
    fun next(current: Int, result: PassResult, complete: Boolean, passScore: Int): Int =
        if (complete && result.overall >= passScore && current < target) minOf(target, up(current) ?: target) else current
}
