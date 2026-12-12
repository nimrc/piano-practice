package com.nimrc.piano.practice

/** Who a note the app plays belongs to; each has its own volume. */
enum class Channel { STUDENT, OTHER_HAND, TEACHER }

/** Volume 0–1 per channel; 0 is muted. */
data class Mix(val student: Float = 1f, val otherHand: Float = 0.8f, val teacher: Float = 0.7f) {
    fun volume(c: Channel): Float = when (c) {
        Channel.STUDENT -> student
        Channel.OTHER_HAND -> otherHand
        Channel.TEACHER -> teacher
    }

    fun velocity(c: Channel, base: Int = 80): Int? {
        val v = volume(c)
        return if (v <= 0f) null else (base * v).toInt().coerceIn(1, 127)
    }
}

/** A note the app plays, [time] and [duration] in whole notes; [time] is relative to the region start. */
data class PlayNote(val time: Double, val midi: Int, val duration: Double, val channel: Channel, val step: Int)

fun channelOf(hand: Hand, hands: HandSelection): Channel = when {
    hand == Hand.TEACHER -> Channel.TEACHER
    hands.includes(hand) -> Channel.STUDENT
    else -> Channel.OTHER_HAND
}

/**
 * Everything in [region] as timed notes. [channels] filters what is returned: a demo wants
 * all three, score following only the parts the student does not play.
 */
fun playNotes(score: Score, hands: HandSelection, region: IntRange?, channels: Set<Channel>): List<PlayNote> {
    val start = score.span(region).start
    return score.stepsIn(region).flatMap { s ->
        s.notes.filter { !it.tieContinuation }.mapNotNull { n ->
            val c = channelOf(n.hand, hands)
            when {
                c !in channels -> null
                // a grace note sounds just before its main note
                n.grace -> PlayNote(maxOf(0.0, s.time - start - GRACE_LENGTH), n.midi, GRACE_LENGTH, c, s.index)
                else -> PlayNote(s.time - start, n.midi, n.duration, c, s.index)
            }
        }
    }
}

/** How long a grace note sounds, in whole notes. */
const val GRACE_LENGTH = 1.0 / 32

val AUTO_CHANNELS = setOf(Channel.OTHER_HAND, Channel.TEACHER)

/**
 * Hands out notes in time order for look-ahead scheduling: each call returns the notes due
 * up to [until] (whole notes since the region start) that were not handed out before.
 */
class NoteQueue(notes: List<PlayNote>) {
    private val sorted = notes.sortedBy { it.time }
    private var next = 0

    val done: Boolean get() = next >= sorted.size

    fun due(until: Double): List<PlayNote> {
        val from = next
        while (next < sorted.size && sorted[next].time <= until + 1e-9) next++
        return sorted.subList(from, next)
    }
}

/** A note the app plays [delayMs] after the student completed a step in wait mode. */
data class TimedNote(val delayMs: Double, val midi: Int, val durationMs: Double, val channel: Channel)

/**
 * 等待模式 accompaniment: when the student completes step [from] and the cursor moves to
 * [to], the other hand's and the teacher's notes of [from] sound at once, and those of any
 * steps the cursor skipped (no notes for the student) follow at the current tempo.
 * [to] is null at the end of the piece or when a loop wraps; the skipped steps then run to
 * the end of [region].
 */
fun waitAccompaniment(
    score: Score,
    hands: HandSelection,
    region: IntRange?,
    from: Int,
    to: Int?,
    msPerWhole: Double,
): List<TimedNote> {
    val start = score.steps[from]
    val end = if (to != null && to > from) score.steps[to].time else score.span(region).endInclusive
    return score.steps.subList(from, score.steps.size)
        .takeWhile { it.index == from || it.time < end }
        .flatMap { s ->
            s.notes.filter { !it.tieContinuation && !it.grace }.mapNotNull { n ->
                val c = channelOf(n.hand, hands)
                if (c == Channel.STUDENT) null
                else TimedNote((s.time - start.time) * msPerWhole, n.midi, n.duration * msPerWhole, c)
            }
        }
}
