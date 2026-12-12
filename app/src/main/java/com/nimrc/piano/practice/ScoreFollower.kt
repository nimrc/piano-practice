package com.nimrc.piano.practice

import kotlin.math.roundToInt

/** Who plays a note. [TEACHER] is any part after the first (Beyer's secondo); the student never plays it. */
enum class Hand { RIGHT, LEFT, TEACHER }

enum class HandSelection(val zh: String) {
    RIGHT("右手"), LEFT("左手"), BOTH("双手");

    fun includes(hand: Hand) = when (hand) {
        Hand.TEACHER -> false
        Hand.RIGHT -> this != LEFT
        Hand.LEFT -> this != RIGHT
    }
}

/**
 * One note of a cursor position. A tie continuation is held over, not played again.
 * [duration] is how long it sounds, in whole notes (the full tied length for a tie start).
 * [finger] is the printed fingering (1 = thumb), 0 when the score has none.
 * A [grace] note shares the step of its main note; the demo plays it, following neither requires nor penalises it.
 */
data class ScoreNote(
    val midi: Int,
    val hand: Hand,
    val tieContinuation: Boolean = false,
    val duration: Double = 0.25,
    val finger: Int = 0,
    val slur: Boolean = false,
    val grace: Boolean = false,
)

enum class FollowMode(val zh: String) {
    WAIT("等待"),
    ELASTIC("弹性"),
    TEMPO("按速度"),
}

enum class TimingTolerance(val zh: String, val toleranceMs: Double, val fullCreditMs: Double) {
    RELAXED("宽松", 240.0, 80.0),
    STANDARD("标准", 180.0, 60.0),
    STRICT("严格", 110.0, 40.0),
}

/**
 * One cursor position of the score: everything that starts at [time] (whole notes from the
 * start, repeats unrolled, so [measure] can go back). [measure] is the 0-based measure index.
 */
data class ScoreStep(val index: Int, val measure: Int, val time: Double, val notes: List<ScoreNote>)

data class TimeSignature(val beats: Int, val beatType: Int)

/**
 * A score as the cursor walks it. [signatures] has one entry per measure index; the beat
 * unit of the first one is the metronome's unit for the whole piece.
 */
class Score(val steps: List<ScoreStep>, val endTime: Double, signatures: List<TimeSignature> = emptyList()) {
    val signatures: List<TimeSignature> = signatures.ifEmpty { listOf(TimeSignature(4, 4)) }
    val beatUnit: Int get() = signatures.first().beatType
    val beatsPerBar: Int get() = signatures.first().beats
    val measureCount: Int get() = maxOf((steps.maxOfOrNull { it.measure } ?: -1) + 1, if (signatures.size > 1) signatures.size else 0)

    fun signature(measure: Int): TimeSignature = signatures.getOrElse(measure) { signatures.last() }

    /** Length of [measure] in metronome beats, for the count-in. */
    fun beatsIn(measure: Int): Int = signature(measure).let { maxOf(1, it.beats * beatUnit / it.beatType) }

    fun expected(step: ScoreStep, hands: HandSelection): Set<Int> =
        step.notes.filter { hands.includes(it.hand) && !it.tieContinuation && !it.grace }.mapTo(mutableSetOf()) { it.midi }

    /** Grace-note keys of [step] for [hands]; playing one is neither a hit nor a mistake. */
    fun graces(step: ScoreStep, hands: HandSelection): Set<Int> =
        step.notes.filter { hands.includes(it.hand) && it.grace }.mapTo(mutableSetOf()) { it.midi }

    val hasTeacher: Boolean get() = steps.any { s -> s.notes.any { it.hand == Hand.TEACHER } }

    /** Every student note played by [hand]: for pieces printed for one hand on one staff (index.json "hand"). */
    fun withStudentHand(hand: Hand): Score = Score(
        steps.map { s -> s.copy(notes = s.notes.map { if (it.hand == Hand.TEACHER) it else it.copy(hand = hand) }) },
        endTime,
        signatures,
    )

    /**
     * Step indices of [region] (inclusive measures; null for all). With repeats a measure
     * occurs more than once, so this is the unbroken run of steps inside the region that
     * covers the most of its measures, the earliest on a tie. A repeat inside the region
     * stays in the run; one that leaves it ends the run.
     */
    fun stepRange(region: IntRange?): IntRange {
        if (region == null) return steps.indices
        var best = IntRange.EMPTY
        var bestCover = 0
        var i = 0
        while (i < steps.size) {
            if (steps[i].measure !in region) { i++; continue }
            val start = i
            while (i + 1 < steps.size && steps[i + 1].measure in region) i++
            val cover = (start..i).mapTo(HashSet()) { steps[it].measure }.size
            if (cover > bestCover) { best = start..i; bestCover = cover }
            i++
        }
        return best
    }

    /** Whole-note span of [region]: from its first step to the step after it (or the end). */
    fun span(region: IntRange?): ClosedRange<Double> {
        if (region == null) return 0.0..endTime
        val r = stepRange(region)
        if (r.isEmpty()) return 0.0..0.0
        return steps[r.first].time..(steps.getOrNull(r.last + 1)?.time ?: endTime)
    }

    fun stepsIn(region: IntRange?): List<ScoreStep> = stepRange(region).map { steps[it] }

    /** The measure the region's pass starts in; its signature sets the count-in. */
    fun firstMeasure(region: IntRange?): Int = stepRange(region).firstOrNull()?.let { steps[it].measure } ?: 0

    /**
     * Beats (in the metronome's unit, from the region start) where a bar begins, so the
     * metronome accents follow time signature changes and repeats.
     */
    fun downbeats(region: IntRange?): Set<Long> {
        val r = stepRange(region)
        if (r.isEmpty()) return setOf(0L)
        val start = steps[r.first].time
        val out = sortedSetOf(0L)
        for (i in r) {
            if (i == r.first || steps[i].measure != steps[i - 1].measure) {
                val beat = (steps[i].time - start) * beatUnit
                val whole = Math.round(beat)
                if (kotlin.math.abs(beat - whole) < 1e-6) out += whole
            }
        }
        return out
    }
}

sealed interface FollowEvent {
    /** A correct key; the step still waits for [remaining]. */
    data class Partial(val step: Int, val remaining: Set<Int>) : FollowEvent
    /** All keys of [from] were played; the cursor moved to [to]. [wrapped] when a loop restarted. */
    data class Advanced(val from: Int, val to: Int, val wrapped: Boolean) : FollowEvent
    data class Wrong(val step: Int, val midi: Int) : FollowEvent
    data class Finished(val from: Int) : FollowEvent
    /** A key that was already counted for this step, or a grace note. */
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
    private val range = score.stepRange(loop)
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
        if (midi !in want && midi in score.graces(score.steps[position], hands)) return FollowEvent.Ignored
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

    private fun firstPlayable(): Int? = nextPlayable(range.first)

    private fun nextPlayable(from: Int): Int? = (maxOf(from, range.first)..range.last).firstOrNull { expected(it).isNotEmpty() }
}

sealed interface TempoEvent {
    data class Hit(val step: Int, val midi: Int, val deviationMs: Double) : TempoEvent
    data class Wrong(val step: Int, val midi: Int) : TempoEvent
    data class Missed(val step: Int, val midis: Set<Int>) : TempoEvent
    data class Moved(val step: Int) : TempoEvent
}

/**
 * 按速度跟弹: one pass over [region] (inclusive measures, or the whole score) following the
 * metronome. A key counts for the nearest step within [toleranceMs] that still expects it;
 * a step's unplayed keys are reported missed once the clock has passed it by the tolerance.
 *
 * Time arguments are whole notes since the region began.
 */
class TempoFollower(
    private val score: Score,
    private val hands: HandSelection,
    region: IntRange? = null,
    private val msPerWhole: Double,
    val toleranceMs: Double = DEFAULT_TOLERANCE_MS,
) {
    private val regionStart = score.span(region).start
    private val regionLength = score.span(region).endInclusive - regionStart
    private val steps = score.stepsIn(region)
    private val tolerance = toleranceMs / msPerWhole
    private val pending = steps.map { score.expected(it, hands).toMutableSet() }
    private var settledUpTo = -1 // index into [steps] of the last step reported missed or complete
    private var lastElapsed = 0.0

    var cursor: Int = -1
        private set
    var hits = 0
        private set
    var misses = 0
        private set
    var wrongs = 0
        private set
    val finished: Boolean get() = lastElapsed >= regionLength + tolerance

    /** Advances the clock; returns cursor moves and misses in order. */
    fun advanceTo(elapsed: Double): List<TempoEvent> {
        val out = mutableListOf<TempoEvent>()
        lastElapsed = elapsed
        settleUntil(if (finished) Double.MAX_VALUE else elapsed - tolerance, out)
        val cur = steps.indexOfLast { it.time - regionStart <= elapsed + 1e-9 }
        if (cur >= 0 && steps[cur].index != cursor) {
            cursor = steps[cur].index
            out += TempoEvent.Moved(cursor)
        }
        return out
    }

    /** Null when finished, or for a grace note's key near its step. */
    fun onNoteOn(midi: Int, elapsed: Double): TempoEvent? {
        if (steps.isEmpty() || finished) return null
        var best = -1
        var bestDist = Double.MAX_VALUE
        steps.forEachIndexed { i, s ->
            val d = kotlin.math.abs(s.time - regionStart - elapsed)
            if (d <= tolerance && midi in pending[i] && d < bestDist) {
                best = i
                bestDist = d
            }
        }
        if (best >= 0) {
            pending[best].remove(midi)
            hits++
            val dev = (elapsed - (steps[best].time - regionStart)) * msPerWhole
            return TempoEvent.Hit(steps[best].index, midi, dev)
        }
        val graceNear = steps.any { s -> kotlin.math.abs(s.time - regionStart - elapsed) <= tolerance && midi in score.graces(s, hands) }
        if (graceNear) return null
        val near = steps.indexOfLast { it.time - regionStart <= elapsed + tolerance }.coerceAtLeast(0)
        wrongs++
        return TempoEvent.Wrong(steps[near].index, midi)
    }

    private fun settleUntil(t: Double, out: MutableList<TempoEvent>) {
        while (settledUpTo + 1 < steps.size && steps[settledUpTo + 1].time - regionStart <= t) {
            settledUpTo++
            val left = pending[settledUpTo]
            if (left.isNotEmpty()) {
                misses += left.size
                out += TempoEvent.Missed(steps[settledUpTo].index, left.toSet())
                left.clear()
            }
        }
    }

    companion object {
        const val DEFAULT_TOLERANCE_MS = 180.0
    }
}

/**
 * 弹性跟弹: runs a virtual clock at the target tempo, but pauses (stalls) at the end of a
 * step's tolerance window instead of dropping missed notes, resuming smoothly once the
 * student plays the overdue key(s).
 */
class ElasticFollower(
    private val score: Score,
    private val hands: HandSelection,
    region: IntRange? = null,
    private val msPerWhole: Double,
    val toleranceMs: Double = TimingTolerance.STANDARD.toleranceMs,
) {
    private val regionStart = score.span(region).start
    private val regionLength = score.span(region).endInclusive - regionStart
    private val steps = score.stepsIn(region)
    private val tolerance = toleranceMs / msPerWhole
    private val pending = steps.map { score.expected(it, hands).toMutableSet() }
    private val stalledSteps = mutableSetOf<Int>()
    private var stalledAt: Int = -1

    var virtualElapsed: Double = 0.0
        private set
    var cursor: Int = -1
        private set
    var hits: Int = 0
        private set
    var wrongs: Int = 0
        private set
    var hesitations: Int = 0
        private set

    val stalled: Boolean get() = stalledAt >= 0 && pending.getOrNull(stalledAt)?.isNotEmpty() == true
    val finished: Boolean get() = pending.all { it.isEmpty() } && virtualElapsed >= regionLength + tolerance

    fun advanceBy(dtWhole: Double): List<TempoEvent> {
        val out = mutableListOf<TempoEvent>()
        if (finished) return out
        var target = virtualElapsed + dtWhole.coerceAtLeast(0.0)
        val earliest = pending.indexOfFirst { it.isNotEmpty() }
        if (earliest >= 0) {
            val limit = (steps[earliest].time - regionStart) + tolerance
            if (target > limit) {
                target = limit
                stalledAt = earliest
                if (stalledSteps.add(earliest)) hesitations++
            } else if (stalledAt != earliest || target < limit - 1e-12) {
                stalledAt = -1
            }
        } else {
            stalledAt = -1
        }
        virtualElapsed = target
        val cur = steps.indexOfLast { it.time - regionStart <= virtualElapsed + 1e-9 }
        if (cur >= 0 && steps[cur].index != cursor) {
            cursor = steps[cur].index
            out += TempoEvent.Moved(cursor)
        }
        return out
    }

    fun onNoteOn(midi: Int): TempoEvent? {
        if (steps.isEmpty() || finished) return null
        val activeStall = if (stalled) stalledAt else -1
        if (activeStall >= 0 && midi in pending[activeStall]) {
            pending[activeStall].remove(midi)
            hits++
            if (pending[activeStall].isEmpty()) stalledAt = -1
            return TempoEvent.Hit(steps[activeStall].index, midi, toleranceMs * 0.85)
        }
        var best = -1
        var bestDist = Double.MAX_VALUE
        steps.forEachIndexed { i, s ->
            val d = kotlin.math.abs(s.time - regionStart - virtualElapsed)
            if (d <= tolerance + 1e-9 && midi in pending[i] && d < bestDist) {
                best = i
                bestDist = d
            }
        }
        if (best >= 0) {
            pending[best].remove(midi)
            hits++
            if (best == stalledAt && pending[best].isEmpty()) stalledAt = -1
            val dev = (virtualElapsed - (steps[best].time - regionStart)) * msPerWhole
            return TempoEvent.Hit(steps[best].index, midi, dev)
        }
        val graceNear = steps.any { s -> kotlin.math.abs(s.time - regionStart - virtualElapsed) <= tolerance + 1e-9 && midi in score.graces(s, hands) }
        if (graceNear) return null
        val near = if (activeStall >= 0) activeStall else steps.indexOfLast { it.time - regionStart <= virtualElapsed + tolerance }.coerceAtLeast(0)
        wrongs++
        return TempoEvent.Wrong(steps[near].index, midi)
    }
}

data class EarlyRelease(val step: Int, val midi: Int, val heldRatio: Double)

/**
 * Checks whether long notes (duration >= [minWhole]) are held for at least [minRatio] of
 * their written duration.
 */
class HoldChecker(
    private val score: Score,
    private val hands: HandSelection,
    region: IntRange?,
    private val msPerWhole: Double,
    private val minWhole: Double = 0.5,
    private val minRatio: Double = 0.55,
) {
    private data class ActiveHold(val step: Int, val expectedMs: Double, val startMs: Double)

    private val regionRange = score.stepRange(region)
    private val regionEnd = score.span(region).endInclusive
    private val hasRegion = region != null
    private val active = mutableMapOf<Int, ActiveHold>()
    private var evaluated = 0
    private var passed = 0

    val holdAccuracy: Int?
        get() = if (evaluated == 0) null else (100.0 * passed / evaluated).roundToInt().coerceIn(0, 100)

    fun onNoteOn(step: Int, midi: Int, nowMs: Double) {
        if (step !in regionRange) return
        val scoreStep = score.steps.getOrNull(step) ?: return
        val note = scoreStep.notes.firstOrNull { it.midi == midi && hands.includes(it.hand) && !it.tieContinuation && !it.grace } ?: return
        val effectiveWhole = if (hasRegion) minOf(note.duration, (regionEnd - scoreStep.time).coerceAtLeast(0.0)) else note.duration
        if (effectiveWhole < minWhole) return
        active.remove(midi)?.let { prev ->
            evaluated++
            val ratio = if (prev.expectedMs <= 0.0) 1.0 else ((nowMs - prev.startMs).coerceAtLeast(0.0) / prev.expectedMs)
            if (ratio >= minRatio) passed++
        }
        active[midi] = ActiveHold(step, effectiveWhole * msPerWhole, nowMs)
    }

    fun onNoteOff(midi: Int, nowMs: Double): EarlyRelease? {
        val held = active.remove(midi) ?: return null
        val heldMs = (nowMs - held.startMs).coerceAtLeast(0.0)
        val ratio = if (held.expectedMs <= 0.0) 1.0 else heldMs / held.expectedMs
        evaluated++
        if (ratio < minRatio) return EarlyRelease(held.step, midi, ratio)
        passed++
        return null
    }

    fun finish(nowMs: Double) {
        if (active.isEmpty()) return
        evaluated += active.size
        passed += active.size
        active.clear()
    }
}
