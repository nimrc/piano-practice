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
    val staccato: Boolean = false,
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
    /** The step's keys landed together; wait mode is holding them for their beats. */
    data class Holding(val step: Int) : FollowEvent
    /** Chord keys were not together, or one was already up. The step still passes. */
    data class Apart(val step: Int) : FollowEvent
    /** A key was released too soon, or the next step was struck too early. The step still passes. */
    data class Short(val step: Int, val midi: Int) : FollowEvent
    /** A spanning note from an earlier step was released too soon. The current hold continues. */
    data class SpanShort(val step: Int, val midi: Int) : FollowEvent
    /** The cursor walked a rest (or other skipped) step at tempo. */
    data class Walked(val step: Int) : FollowEvent
    /** A hold ended early, by release or by a next-step key. Accompaniment of [step] stops. */
    data class Cut(val step: Int) : FollowEvent
}

/** Chord keys that landed within [toleranceMs] of each other and are still down. */
class TogetherGate(var toleranceMs: Double) {
    private val struckAt = mutableMapOf<Int, Double>()
    private val down = mutableSetOf<Int>()

    fun press(midi: Int, at: Double) {
        struckAt[midi] = at
        down += midi
    }

    fun release(midi: Int) {
        down -= midi
    }

    fun reset() {
        struckAt.clear()
        down.clear()
    }

    val played: Set<Int> get() = struckAt.keys.toSet()
    val held: Set<Int> get() = played.intersect(down)

    fun allStruck(expected: Set<Int>): Boolean = expected.all { it in struckAt }

    /** Every expected key has been struck, all are still down, and the strikes span at most the tolerance. */
    fun together(expected: Set<Int>): Boolean {
        if (expected.isEmpty() || !expected.all { it in struckAt } || !expected.all { it in down }) return false
        val times = expected.map { struckAt.getValue(it) }
        return times.max() - times.min() <= toleranceMs + 1e-9
    }
}

/**
 * 等待模式: the cursor waits on each step until every expected key of the chosen hands
 * is down. Keys that landed apart count once as 没同时按 and the step still goes on. When
 * [holdFullBeats] is on, the step is held for its beats and long notes whose written
 * duration covers later steps keep a per-key hold gate until their end.
 * Steps without notes for the chosen hands are skipped, or walked at tempo during a hold.
 * With [loop] (inclusive measures) it wraps around. Times are milliseconds, passed in.
 */
class WaitFollower(
    private val score: Score,
    private val hands: HandSelection,
    private val loop: IntRange? = null,
    toleranceMs: Double = TimingTolerance.STANDARD.toleranceMs,
    holdFullBeats: Boolean = false,
    msPerWhole: Double = 2000.0,
) {
    private val range = score.stepRange(loop)
    var toleranceMs: Double = toleranceMs
        private set
    var holdFullBeats: Boolean = holdFullBeats
        private set
    private var pendingToleranceMs: Double? = null
    private var pendingHoldFullBeats: Boolean? = null
    var msPerWhole: Double = msPerWhole
        private set
    var position: Int = -1
        private set
    /** Display cursor: walks rest steps during a hold; otherwise [position]. */
    var walkPosition: Int = -1
        private set
    var finished = false
        private set
    var holding = false
        private set
    private val down = mutableSetOf<Int>()
    private val downAt = mutableMapOf<Int, Double>()
    val mistakes = mutableListOf<FollowEvent>()
    var correctSteps = 0
        private set
    private val missedSteps = mutableSetOf<Int>()
    private val timingMistakes = mutableSetOf<Int>()
    private var lateIgnore = emptySet<Int>()
    private var lateIgnoreUntil = -1.0
    private var holdStartedAt = 0.0
    private var holdMsPerWhole = 2000.0
    private var gateMs = 0.0
    private val keyNeedMs = mutableMapOf<Int, Double>()
    private var holdOriginTime = 0.0
    private var walkTarget = -1
    /** Notes that outlast this step: midi → (origin step, score time they end). */
    private val spanning = mutableMapOf<Int, Pair<Int, Double>>()

    /** A key whose written duration covers later student notes must stay down until its end. */
    private class HoldGate(
        val step: Int,
        val end: Double,
        var startedAt: Double,
        var originTime: Double,
        var broken: Boolean = false,
    )

    private val gates = mutableMapOf<Int, HoldGate>()

    /** True while a broken gate is waiting for its key to be pressed again. */
    var gateLocked = false
        private set

    val cursor: Int get() = if (holding && walkPosition >= 0) walkPosition else position

    val remaining: Set<Int>
        get() = if (position < 0 || holding) emptySet() else expected(position) - down

    init {
        position = firstPlayable() ?: -1
        walkPosition = position
        finished = position < 0
    }

    fun setMsPerWhole(v: Double) {
        msPerWhole = v
    }

    fun setHoldFullBeats(v: Boolean) {
        if (holding) pendingHoldFullBeats = v else holdFullBeats = v
    }

    fun setToleranceMs(v: Double) {
        if (holding) pendingToleranceMs = v else toleranceMs = v
    }

    fun expected(index: Int): Set<Int> =
        if (index !in score.steps.indices) emptySet() else score.expected(score.steps[index], hands)

    fun nextStudentStep(): Int? = nextPlayable(position + 1)

    fun onNoteOn(midi: Int, at: Double = 0.0): List<FollowEvent> {
        down += midi
        downAt[midi] = at
        if (finished) return listOf(FollowEvent.Ignored)
        checkGates(at)
        if (gateLocked) {
            // Re-pressing a broken gate key is how the student resumes; it is never a wrong note.
            val gate = gates[midi]
            if (gate != null && gate.broken) {
                gate.broken = false
                gate.startedAt = at
                gate.originTime = scoreTime(at)
                gateLocked = gates.values.any { it.broken }
                return listOf(FollowEvent.Ignored)
            }
            return listOf(FollowEvent.Ignored)
        }
        if (at > lateIgnoreUntil + 1e-9) lateIgnore = emptySet()
        if (midi in lateIgnore && at <= lateIgnoreUntil + 1e-9) return listOf(FollowEvent.Ignored)
        if (holding) return onHoldNoteOn(midi, at)
        return acceptKey(midi, at)
    }

    fun onNoteOff(midi: Int, at: Double = 0.0): List<FollowEvent> {
        down -= midi
        downAt.remove(midi)
        if (finished) return listOf(checkSpanning(midi, at))
        checkGates(at)
        val gate = gates[midi]
        if (gate != null) {
            val need = gate.end - toleranceMs / maxOf(msPerWhole, 1.0)
            if (gateScoreTime(gate, at) + 1e-9 < need) {
                // The student is re-striking this key for the current or the next step: the
                // old written note ends here without a 短了 and without locking.
                if (midi in expected(position) || midi in nextExpected()) {
                    gates.remove(midi)
                    spanning.remove(midi)
                    return listOf(FollowEvent.Ignored)
                }
                // A gate only governs the beats inside its written span. Once every step
                // in that span has been played, an early release is just a "短了" mark;
                // it must not lock keys of later steps.
                if (governedStepsPlayed(gate)) {
                    gates.remove(midi)
                    spanning.remove(midi)
                    missedSteps += gate.step
                    val out = mutableListOf<FollowEvent>()
                    if (timingMistakes.add(gate.step)) {
                        val e = FollowEvent.Short(gate.step, midi)
                        mistakes += e
                        out += e
                    }
                    return out
                }
                gate.broken = true
                gateLocked = true
                holding = false
                walkPosition = position
                walkTarget = -1
                keyNeedMs.clear()
                missedSteps += gate.step
                applyPendingSettings()
                val out = mutableListOf<FollowEvent>(FollowEvent.Cut(position))
                if (timingMistakes.add(gate.step)) {
                    val e = FollowEvent.Short(gate.step, midi)
                    mistakes += e
                    out += e
                }
                // The step's own keys were played; move the cursor to the blocked next step
                // so re-pressing the gate key lets the student continue without replaying them.
                if (gate.step == position) {
                    val next = nextPlayable(position + 1)
                    if (next != null) {
                        val from = position
                        position = next
                        walkPosition = next
                        out += FollowEvent.Advanced(from, next, wrapped = false)
                    }
                }
                return out
            }
            gates.remove(midi)
            countCorrect(gate.step)
            return listOf(checkSpanning(midi, at))
        }
        if (holding) {
            val need = keyNeedMs[midi]
            if (need != null && at + 1e-9 < holdStartedAt + need && !isStaccato(position, midi)) {
                return failShort(midi, at, feedNext = false)
            }
            return listOf(checkSpanning(midi, at))
        }
        return listOf(checkSpanning(midi, at))
    }

    /** Advances a hold and walks rest steps at tempo. Empty when nothing changed. */
    fun tick(at: Double): List<FollowEvent> {
        if (finished || !holding) return emptyList()
        val out = mutableListOf<FollowEvent>()
        val nowTime = holdOriginTime + maxOf(0.0, at - holdStartedAt) / holdMsPerWhole
        val target = walkTarget
        var walk = walkPosition
        while (target >= 0 && walk + 1 < target && walk + 1 in score.steps.indices &&
            score.steps[walk + 1].time <= nowTime + 1e-9
        ) {
            walk += 1
            walkPosition = walk
            out += FollowEvent.Walked(walk)
        }
        checkGates(at)
        if (at + 1e-9 >= holdStartedAt + gateMs) out += finishHold(at)
        return out
    }

    /** A hold cut off from outside: wait again on the struck step. */
    fun cancelHold() {
        if (!holding) return
        holding = false
        walkPosition = position
        walkTarget = -1
        keyNeedMs.clear()
        gates.clear()
        gateLocked = false
        applyPendingSettings()
    }

    /** Moves to the next step as if it had been played; for a 跳过 button. */
    fun skip(): FollowEvent {
        holding = false
        walkPosition = position
        keyNeedMs.clear()
        lateIgnore = emptySet()
        spanning.clear()
        gates.clear()
        gateLocked = false
        applyPendingSettings()
        if (!finished) missedSteps += position
        return if (finished) FollowEvent.Ignored else advance()
    }

    private fun applyPendingSettings() {
        pendingHoldFullBeats?.let { holdFullBeats = it; pendingHoldFullBeats = null }
        pendingToleranceMs?.let {
            toleranceMs = it
            pendingToleranceMs = null
        }
    }

    private fun acceptKey(midi: Int, at: Double): List<FollowEvent> {
        val want = expected(position)
        if (midi !in want && midi in score.graces(score.steps[position], hands)) return listOf(FollowEvent.Ignored)
        if (midi !in want) {
            val e = FollowEvent.Wrong(position, midi)
            mistakes += e
            missedSteps += position
            return listOf(e)
        }
        // A key already held counts as played: only keys physically down make up the chord.
        if (!want.all { it in down }) return listOf(FollowEvent.Partial(position, remaining))
        return decide(want, at)
    }

    /**
     * Every expected key is down. Keys that landed apart still count once as 没同时按,
     * but the step goes on: a crude chord must never lock the student in place.
     */
    private fun decide(want: Set<Int>, at: Double): List<FollowEvent> {
        val out = mutableListOf<FollowEvent>()
        val times = want.mapNotNull { downAt[it] }
        val spread = (times.maxOrNull() ?: at) - (times.minOrNull() ?: at)
        if (spread > toleranceMs + 1e-9) {
            missedSteps += position
            if (timingMistakes.add(position)) {
                val e = FollowEvent.Apart(position)
                mistakes += e
                out += e
            }
        }
        if (holdFullBeats) {
            out += beginHold(at)
            return out
        }
        out += advance()
        return out
    }

    private fun failShort(midi: Int, at: Double, feedNext: Boolean): List<FollowEvent> {
        holding = false
        walkPosition = position
        walkTarget = -1
        keyNeedMs.clear()
        spanning.entries.removeAll { it.value.first == position }
        // The failed step's gates end with it: a long note of an abandoned step must not
        // lock a later release.
        gates.entries.removeAll { it.value.step == position }
        gateLocked = gates.values.any { it.broken }
        missedSteps += position
        applyPendingSettings()
        val out = mutableListOf<FollowEvent>(FollowEvent.Cut(position))
        if (timingMistakes.add(position)) {
            val e = FollowEvent.Short(position, midi)
            mistakes += e
            out += e
        }
        out += advance()
        if (feedNext) out += onNoteOn(midi, at)
        return out
    }

    private fun beginHold(at: Double): FollowEvent {
        holding = true
        holdStartedAt = at
        holdMsPerWhole = msPerWhole
        holdOriginTime = score.steps[position].time
        walkPosition = position
        walkTarget = nextPlayable(position + 1) ?: -1
        val gate = gateWhole()
        gateMs = gate * holdMsPerWhole
        keyNeedMs.clear()
        val dur = mutableMapOf<Int, Double>()
        val stac = mutableMapOf<Int, Boolean>()
        for (n in score.steps[position].notes) {
            if (!hands.includes(n.hand) || n.tieContinuation || n.grace) continue
            dur[n.midi] = maxOf(dur[n.midi] ?: 0.0, n.duration)
            stac[n.midi] = (stac[n.midi] ?: true) && n.staccato
        }
        val nextKeys = nextExpected()
        for ((midi, duration) in dur) {
            val span = minOf(duration, gate)
            val spanMs = span * holdMsPerWhole
            keyNeedMs[midi] = if (stac[midi] == true) 0.0 else maxOf(spanMs / 2, spanMs - toleranceMs)
            if (duration > gate + 1e-9) {
                val end = score.steps[position].time + duration
                spanning[midi] = position to end
                // Only a genuine long note that covers other keys becomes a gate. A same-key
                // restrike inside the note is handled by spanning/restrikeAllowed instead.
                if (midi !in nextKeys) {
                    gates[midi] = HoldGate(position, end, startedAt = at, originTime = score.steps[position].time)
                }
            }
        }
        lateIgnore = emptySet()
        lateIgnoreUntil = -1.0
        return FollowEvent.Holding(position)
    }

    private fun onHoldNoteOn(midi: Int, at: Double): List<FollowEvent> {
        val nextKeys = nextExpected()
        if (midi in nextKeys) {
            // While the gate key is still down, the next step's key is accepted at any time.
            val events = finishHold(at).toMutableList()
            events += onNoteOn(midi, at)
            return events
        }
        if (midi in expected(position)) return listOf(FollowEvent.Ignored)
        if (midi in score.graces(score.steps[position], hands)) return listOf(FollowEvent.Ignored)
        val next = nextPlayable(position + 1) ?: if (loop != null) firstPlayable() else null
        if (next != null && midi in score.graces(score.steps[next], hands)) return listOf(FollowEvent.Ignored)
        // While holding a step the student is already reaching for the next one: a stray key
        // belongs to that next step, not to the note still being held.
        val target = next ?: position
        val e = FollowEvent.Wrong(target, midi)
        mistakes += e
        missedSteps += target
        return listOf(e)
    }

    private fun finishHold(at: Double): List<FollowEvent> {
        holding = false
        lateIgnore = emptySet()
        lateIgnoreUntil = -1.0
        keyNeedMs.clear()
        walkTarget = -1
        applyPendingSettings()
        val from = position
        // A step whose gate key is still held is only credited once the gate is satisfied.
        if (gates.values.none { it.step == from && !it.broken }) {
            countCorrect(from)
        }
        val next = nextPlayable(from + 1)
        if (next != null) {
            position = next
            walkPosition = next
            return listOf(FollowEvent.Advanced(from, next, wrapped = false))
        }
        if (loop != null) {
            val first = firstPlayable()
            if (first == null) {
                finished = true
                spanning.clear()
                gates.clear()
                gateLocked = false
                walkPosition = from
                return listOf(FollowEvent.Finished(from))
            }
            position = first
            walkPosition = first
            missedSteps.clear()
            timingMistakes.clear()
            lateIgnore = emptySet()
            spanning.clear()
            gates.clear()
            gateLocked = false
            return listOf(FollowEvent.Advanced(from, position, wrapped = true))
        }
        finished = true
        spanning.clear()
        gates.clear()
        gateLocked = false
        walkPosition = from
        return listOf(FollowEvent.Finished(from))
    }

    private fun countCorrect(from: Int) {
        if (from !in missedSteps) correctSteps++
    }

    /** Satisfies gates whose written duration has elapsed, and drops their "short" mark. */
    private fun checkGates(at: Double) {
        if (gates.isEmpty()) return
        for ((midi, gate) in gates.entries.toList()) {
            if (gate.broken) continue
            val need = gate.end - toleranceMs / maxOf(msPerWhole, 1.0)
            if (gateScoreTime(gate, at) + 1e-9 >= need) {
                gates.remove(midi)
                countCorrect(gate.step)
            }
        }
    }

    private fun gateScoreTime(gate: HoldGate, at: Double): Double =
        gate.originTime + maxOf(0.0, at - gate.startedAt) / maxOf(msPerWhole, 1.0)

    /**
     * Whether every student step inside [gate]'s written span has been played.
     * The step currently being held counts as played once its keys are all down.
     */
    private fun governedStepsPlayed(gate: HoldGate): Boolean {
        if (gate.step !in score.steps.indices) return true
        var last = gate.step
        while (last + 1 <= range.last && score.steps[last + 1].time + 1e-9 < gate.end) {
            last += 1
        }
        return if (holding) last <= position else last < position
    }

    private fun checkSpanning(midi: Int, at: Double): FollowEvent {
        val span = spanning[midi] ?: return FollowEvent.Ignored
        if (midi in down) return FollowEvent.Ignored
        if (restrikeAllowed(midi, at)) {
            spanning.remove(midi)
            return FollowEvent.Ignored
        }
        val need = span.second - toleranceMs / maxOf(msPerWhole, 1.0)
        if (scoreTime(at) + 1e-9 < need) {
            spanning.remove(midi)
            missedSteps += span.first
            val e = if (holding) FollowEvent.SpanShort(span.first, midi) else FollowEvent.Short(span.first, midi)
            mistakes += e
            return e
        }
        spanning.remove(midi)
        return FollowEvent.Ignored
    }

    private fun restrikeAllowed(midi: Int, at: Double): Boolean {
        if (!holding) return midi in expected(position)
        if (midi !in nextExpected()) return false
        val open = maxOf(gateMs / 2, gateMs - toleranceMs)
        return at + 1e-9 >= holdStartedAt + open
    }

    private fun scoreTime(at: Double): Double {
        if (holding) return holdOriginTime + maxOf(0.0, at - holdStartedAt) / holdMsPerWhole
        if (position < 0 || position !in score.steps.indices) return 0.0
        return score.steps[position].time
    }

    private fun isStaccato(step: Int, midi: Int): Boolean =
        score.steps[step].notes.any { it.midi == midi && it.staccato && hands.includes(it.hand) }

    private fun nextExpected(): Set<Int> {
        val n = nextPlayable(position + 1)
        if (n != null) return expected(n)
        if (loop != null) firstPlayable()?.let { return expected(it) }
        return emptySet()
    }

    /** Whole notes from this step until the next student step, the region end, or this step's own notes. */
    private fun gateWhole(): Double {
        val t0 = score.steps[position].time
        nextPlayable(position + 1)?.let { return maxOf(0.0, score.steps[it].time - t0) }
        if (loop != null) return maxOf(0.0, score.span(loop).endInclusive - t0)
        val durs = score.steps[position].notes.filter { hands.includes(it.hand) && !it.tieContinuation && !it.grace }.map { it.duration }
        return durs.maxOrNull() ?: 0.0
    }

    private fun advance(): FollowEvent {
        val from = position
        lateIgnore = emptySet()
        lateIgnoreUntil = -1.0
        applyPendingSettings()
        countCorrect(from)
        val next = nextPlayable(from + 1)
        if (next != null) {
            position = next
            walkPosition = next
            return FollowEvent.Advanced(from, next, wrapped = false)
        }
        if (loop != null) {
            val first = firstPlayable()
            if (first == null) {
                finished = true
                spanning.clear()
                gates.clear()
                gateLocked = false
                return FollowEvent.Finished(from)
            }
            position = first
            walkPosition = first
            missedSteps.clear()
            timingMistakes.clear()
            spanning.clear()
            gates.clear()
            gateLocked = false
            return FollowEvent.Advanced(from, position, wrapped = true)
        }
        finished = true
        spanning.clear()
        gates.clear()
        gateLocked = false
        return FollowEvent.Finished(from)
    }

    private fun firstPlayable(): Int? = nextPlayable(range.first)

    private fun nextPlayable(from: Int): Int? {
        val lo = maxOf(from, range.first)
        if (lo > range.last) return null
        return (lo..range.last).firstOrNull { expected(it).isNotEmpty() }
    }
}

sealed interface TempoEvent {
    data class Hit(val step: Int, val midi: Int, val deviationMs: Double) : TempoEvent
    data class Wrong(val step: Int, val midi: Int) : TempoEvent
    data class Missed(val step: Int, val midis: Set<Int>) : TempoEvent
    data class Moved(val step: Int) : TempoEvent
    data class Apart(val step: Int) : TempoEvent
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
    /** Strike times stay with the step they were played for. */
    private val stepTogether = steps.map { TogetherGate(toleranceMs) }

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

    fun onNoteOff(midi: Int) {
        for (g in stepTogether) g.release(midi)
    }

    fun onNoteOn(midi: Int, at: Double = 0.0): List<TempoEvent> {
        if (steps.isEmpty() || finished) return emptyList()
        val activeStall = if (stalled) stalledAt else -1
        if (activeStall >= 0 && midi in score.expected(steps[activeStall], hands)) {
            return strikeStalled(midi, at, activeStall, toleranceMs * 0.85)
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
            stepTogether[best].press(midi, at)
            pending[best].remove(midi)
            hits++
            if (pending[best].isEmpty()) {
                stepTogether[best].reset()
                if (best == stalledAt) stalledAt = -1
            }
            val dev = (virtualElapsed - (steps[best].time - regionStart)) * msPerWhole
            return listOf(TempoEvent.Hit(steps[best].index, midi, dev))
        }
        // Already counted for the open step: renew the strike, do not count again.
        val earliest = pending.indexOfFirst { it.isNotEmpty() }
        if (earliest >= 0 && midi in score.expected(steps[earliest], hands) && midi !in pending[earliest]) {
            stepTogether[earliest].press(midi, at)
            return emptyList()
        }
        val graceNear = steps.any { s -> kotlin.math.abs(s.time - regionStart - virtualElapsed) <= tolerance + 1e-9 && midi in score.graces(s, hands) }
        if (graceNear) return emptyList()
        val near = if (activeStall >= 0) activeStall else steps.indexOfLast { it.time - regionStart <= virtualElapsed + tolerance }.coerceAtLeast(0)
        wrongs++
        return listOf(TempoEvent.Wrong(steps[near].index, midi))
    }

    private fun strikeStalled(midi: Int, at: Double, step: Int, deviationMs: Double): List<TempoEvent> {
        val want = score.expected(steps[step], hands)
        stepTogether[step].press(midi, at)
        val out = mutableListOf<TempoEvent>()
        if (midi in pending[step]) {
            pending[step].remove(midi)
            hits++
            out += TempoEvent.Hit(steps[step].index, midi, deviationMs)
        }
        if (pending[step].isNotEmpty()) return out
        if (!stepTogether[step].together(want)) {
            wrongs++
            out += TempoEvent.Apart(steps[step].index)
        }
        stalledAt = -1
        stepTogether[step].reset()
        return out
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
