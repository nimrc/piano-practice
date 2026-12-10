package com.nimrc.piano.practice

enum class Hand { RIGHT, LEFT }

enum class HandSelection(val zh: String) {
    RIGHT("右手"), LEFT("左手"), BOTH("双手");

    fun includes(hand: Hand) = this == BOTH || (this == RIGHT && hand == Hand.RIGHT) || (this == LEFT && hand == Hand.LEFT)
}

/** One note of a cursor position. A tie continuation is held over, not played again. */
data class ScoreNote(val midi: Int, val hand: Hand, val tieContinuation: Boolean = false)

/**
 * One cursor position of the score: everything that starts at [time] (whole notes from the
 * start, repeats unrolled). [measure] is the 0-based measure index.
 */
data class ScoreStep(val index: Int, val measure: Int, val time: Double, val notes: List<ScoreNote>)

class Score(val steps: List<ScoreStep>, val endTime: Double, val beatsPerBar: Int = 4, val beatUnit: Int = 4) {
    val measureCount: Int get() = (steps.maxOfOrNull { it.measure } ?: -1) + 1

    /** Start time of [measure], or the end of the score past the last one. */
    fun measureStart(measure: Int): Double =
        steps.firstOrNull { it.measure >= measure }?.time ?: endTime

    fun expected(step: ScoreStep, hands: HandSelection): Set<Int> =
        step.notes.filter { hands.includes(it.hand) && !it.tieContinuation }.mapTo(mutableSetOf()) { it.midi }
}

sealed interface FollowEvent {
    /** A correct key; the step still waits for [remaining]. */
    data class Partial(val step: Int, val remaining: Set<Int>) : FollowEvent
    /** All keys of [from] were played; the cursor moved to [to]. [wrapped] when a loop restarted. */
    data class Advanced(val from: Int, val to: Int, val wrapped: Boolean) : FollowEvent
    data class Wrong(val step: Int, val midi: Int) : FollowEvent
    data class Finished(val from: Int) : FollowEvent
    /** A key that was already counted for this step. */
    data object Ignored : FollowEvent
}

/**
 * 等待模式: the cursor waits on each step until every expected key of the chosen hands
 * has been pressed (a chord may be rolled), then moves on. Steps without notes for the
 * chosen hands are skipped. With [loop] (inclusive measures) it wraps around.
 */
class WaitFollower(
    private val score: Score,
    private val hands: HandSelection,
    private val loop: IntRange? = null,
) {
    var position: Int = -1
        private set
    var finished = false
        private set
    private val played = mutableSetOf<Int>()
    val mistakes = mutableListOf<FollowEvent.Wrong>()
    var correctSteps = 0
        private set
    private val missedSteps = mutableSetOf<Int>()

    val remaining: Set<Int> get() = if (position < 0) emptySet() else expected(position) - played

    init {
        position = firstPlayable() ?: -1
        finished = position < 0
    }

    fun expected(index: Int): Set<Int> = score.expected(score.steps[index], hands)

    fun onNoteOn(midi: Int): FollowEvent {
        if (finished) return FollowEvent.Ignored
        val want = expected(position)
        if (midi !in want) {
            val e = FollowEvent.Wrong(position, midi)
            mistakes += e
            missedSteps += position
            return e
        }
        if (!played.add(midi)) return FollowEvent.Ignored
        if (!played.containsAll(want)) return FollowEvent.Partial(position, want - played)
        if (position !in missedSteps) correctSteps++
        return advance()
    }

    /** Moves to the next step as if it had been played; for a 跳过 button. */
    fun skip(): FollowEvent = if (finished) FollowEvent.Ignored else advance()

    private fun advance(): FollowEvent {
        val from = position
        played.clear()
        val next = nextPlayable(from + 1)
        if (next != null) {
            position = next
            return FollowEvent.Advanced(from, next, wrapped = false)
        }
        if (loop != null) {
            position = firstPlayable() ?: return FollowEvent.Finished(from).also { finished = true }
            missedSteps.clear()
            return FollowEvent.Advanced(from, position, wrapped = true)
        }
        finished = true
        return FollowEvent.Finished(from)
    }

    private fun inRange(step: ScoreStep) = loop == null || step.measure in loop

    private fun firstPlayable(): Int? = nextPlayable(0)

    private fun nextPlayable(from: Int): Int? {
        for (i in from until score.steps.size) {
            val s = score.steps[i]
            if (loop != null && s.measure > loop.last) return null
            if (inRange(s) && expected(i).isNotEmpty()) return i
        }
        return null
    }
}

sealed interface TempoEvent {
    data class Hit(val step: Int, val midi: Int, val deviationMs: Double) : TempoEvent
    data class Wrong(val step: Int, val midi: Int) : TempoEvent
    data class Missed(val step: Int, val midis: Set<Int>) : TempoEvent
    data class Moved(val step: Int, val wrapped: Boolean) : TempoEvent
}

/**
 * 按速度跟弹: the cursor follows the metronome. A key counts for the nearest step within
 * [toleranceMs] that still expects it; a step's unplayed keys are reported missed once the
 * clock has passed it by the tolerance.
 *
 * Time arguments are whole notes since the score (or loop) began, not wrapped.
 */
class TempoFollower(
    private val score: Score,
    private val hands: HandSelection,
    private val loop: IntRange? = null,
    private val msPerWhole: Double,
    private val toleranceMs: Double = 180.0,
) {
    private val regionStart = loop?.let { score.measureStart(it.first) } ?: 0.0
    private val regionEnd = loop?.let { score.measureStart(it.last + 1) } ?: score.endTime
    private val regionLength = regionEnd - regionStart
    private val steps = score.steps.filter { it.time >= regionStart && it.time < regionEnd }
    private val tolerance = toleranceMs / msPerWhole

    private var lap = 0
    private val pending = HashMap<Int, MutableSet<Int>>()
    private var settledUpTo = -1 // index into [steps] of the last step reported missed or complete
    var cursor: Int = -1
        private set
    var hits = 0
        private set
    var misses = 0
        private set
    var wrongs = 0
        private set
    val finished: Boolean get() = loop == null && lastElapsed >= regionLength + tolerance
    private var lastElapsed = 0.0

    init {
        resetLap()
    }

    private fun resetLap() {
        pending.clear()
        steps.forEachIndexed { i, s -> pending[i] = score.expected(s, hands).toMutableSet() }
        settledUpTo = -1
    }

    /** Advances the clock; returns cursor moves and misses in order. */
    fun advanceTo(elapsed: Double): List<TempoEvent> {
        val out = mutableListOf<TempoEvent>()
        lastElapsed = elapsed
        val newLap = if (loop != null && regionLength > 0) (elapsed / regionLength).toInt().coerceAtLeast(0) else 0
        while (lap < newLap) {
            settleUntil(Double.MAX_VALUE, out)
            lap++
            resetLap()
        }
        val t = localTime(elapsed)
        settleUntil(t - tolerance, out)
        val cur = steps.indexOfLast { it.time - regionStart <= t + 1e-9 }
        if (cur >= 0) {
            val index = steps[cur].index
            if (index != cursor) {
                val wrapped = cursor >= 0 && index < cursor
                cursor = index
                out += TempoEvent.Moved(index, wrapped)
            }
        }
        return out
    }

    fun onNoteOn(midi: Int, elapsed: Double): TempoEvent? {
        if (loop != null && regionLength > 0 && (elapsed / regionLength).toInt() != lap) return null
        val t = localTime(elapsed)
        var best = -1
        var bestDist = Double.MAX_VALUE
        steps.forEachIndexed { i, s ->
            val d = kotlin.math.abs(s.time - regionStart - t)
            if (d <= tolerance && midi in pending[i].orEmpty() && d < bestDist) {
                best = i
                bestDist = d
            }
        }
        if (best >= 0) {
            pending[best]!!.remove(midi)
            hits++
            val dev = (t - (steps[best].time - regionStart)) * msPerWhole
            return TempoEvent.Hit(steps[best].index, midi, dev)
        }
        if (steps.isEmpty()) return null
        val near = steps.indexOfLast { it.time - regionStart <= t + tolerance }.coerceAtLeast(0)
        wrongs++
        return TempoEvent.Wrong(steps[near].index, midi)
    }

    private fun localTime(elapsed: Double): Double =
        if (loop != null && regionLength > 0) elapsed - lap * regionLength else elapsed

    private fun settleUntil(t: Double, out: MutableList<TempoEvent>) {
        while (settledUpTo + 1 < steps.size && steps[settledUpTo + 1].time - regionStart <= t) {
            settledUpTo++
            val left = pending[settledUpTo].orEmpty()
            if (left.isNotEmpty()) {
                misses += left.size
                out += TempoEvent.Missed(steps[settledUpTo].index, left.toSet())
                pending[settledUpTo] = mutableSetOf()
            }
        }
    }
}
