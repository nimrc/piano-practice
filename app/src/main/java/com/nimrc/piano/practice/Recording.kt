package com.nimrc.piano.practice

import java.io.ByteArrayOutputStream
import kotlin.math.roundToLong

/** One recorded event, [timeMs] since the pass started. A [Cursor] event moves the score cursor on replay. */
sealed interface RecEvent {
    val timeMs: Long

    data class On(override val timeMs: Long, val midi: Int, val velocity: Int, val channel: Channel) : RecEvent
    data class Off(override val timeMs: Long, val midi: Int, val channel: Channel) : RecEvent
    data class Cursor(override val timeMs: Long, val step: Int) : RecEvent
}

/**
 * Records one pass with timestamps from System.nanoTime. Events before [startNanos]
 * (a count-in) are kept at negative times, clamped to 0.
 */
class Recorder(private val startNanos: Long) {
    private val events = mutableListOf<RecEvent>()
    private val down = mutableMapOf<Pair<Int, Channel>, Long>()

    private fun ms(nanos: Long) = ((nanos - startNanos) / 1_000_000L).coerceAtLeast(0)

    fun on(nanos: Long, midi: Int, velocity: Int, channel: Channel = Channel.STUDENT) {
        events += RecEvent.On(ms(nanos), midi, velocity, channel)
        down[midi to channel] = nanos
    }

    fun off(nanos: Long, midi: Int, channel: Channel = Channel.STUDENT) {
        if (down.remove(midi to channel) != null) events += RecEvent.Off(ms(nanos), midi, channel)
    }

    fun cursor(nanos: Long, step: Int) {
        events += RecEvent.Cursor(ms(nanos), step)
    }

    /** Cuts the app's notes at [nanos]: drops later app events, ends notes sounding at the cut. */
    fun cutAppNotes(nanos: Long) {
        val t = ms(nanos)
        val started = mutableListOf<Pair<Int, Channel>>()
        val ended = mutableSetOf<Pair<Int, Channel>>()
        for (e in events) {
            when (e) {
                is RecEvent.On -> if (e.channel != Channel.STUDENT && e.timeMs <= t) started += e.midi to e.channel
                is RecEvent.Off -> if (e.channel != Channel.STUDENT && e.timeMs < t) ended += e.midi to e.channel
                is RecEvent.Cursor -> Unit
            }
        }
        events.removeAll { e ->
            when (e) {
                is RecEvent.On -> e.channel != Channel.STUDENT && e.timeMs > t
                is RecEvent.Off -> e.channel != Channel.STUDENT && e.timeMs >= t
                is RecEvent.Cursor -> false
            }
        }
        val seen = mutableSetOf<Pair<Int, Channel>>()
        for (k in started) {
            if (k in ended || !seen.add(k)) continue
            events += RecEvent.Off(t, k.first, k.second)
            down.remove(k)
        }
        down.keys.filter { it.second != Channel.STUDENT }.forEach { down.remove(it) }
    }

    /** Closes notes still held at [nanos] and returns the events in time order. */
    fun finish(nanos: Long): List<RecEvent> {
        down.keys.toList().forEach { (m, c) -> off(nanos, m, c) }
        return events.sortedBy { it.timeMs }
    }
}

/** Replays [events]: notes due up to [elapsedMs] that were not handed out before. */
class Replay(events: List<RecEvent>) {
    private val sorted = events.sortedBy { it.timeMs }
    private var next = 0
    val durationMs: Long = sorted.lastOrNull()?.timeMs ?: 0

    val done: Boolean get() = next >= sorted.size

    fun due(elapsedMs: Long): List<RecEvent> {
        val from = next
        while (next < sorted.size && sorted[next].timeMs <= elapsedMs) next++
        return sorted.subList(from, next)
    }
}

/**
 * Writes a Standard MIDI File (format 0, 480 ticks per quarter at 120 bpm, so one tick is
 * 500/480 ms). Each [Channel] goes to its own MIDI channel: student 1, other hand 2, teacher 3.
 */
object SmfWriter {
    private const val PPQ = 480
    private const val US_PER_QUARTER = 500_000

    fun write(events: List<RecEvent>): ByteArray {
        val track = ByteArrayOutputStream()
        // Tempo meta event.
        track.write(byteArrayOf(0, 0xFF.toByte(), 0x51, 3, (US_PER_QUARTER shr 16).toByte(), (US_PER_QUARTER shr 8).toByte(), US_PER_QUARTER.toByte()))
        var lastTick = 0L
        for (e in events.sortedBy { it.timeMs }) {
            val (status, midi, vel) = when (e) {
                is RecEvent.On -> Triple(0x90 or e.channel.ordinal, e.midi, e.velocity)
                is RecEvent.Off -> Triple(0x80 or e.channel.ordinal, e.midi, 0)
                is RecEvent.Cursor -> continue
            }
            val tick = ticks(e.timeMs)
            writeVarLen(track, tick - lastTick)
            lastTick = tick
            track.write(byteArrayOf(status.toByte(), midi.toByte(), vel.coerceIn(0, 127).toByte()))
        }
        track.write(byteArrayOf(0, 0xFF.toByte(), 0x2F, 0))
        val body = track.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray())
        out.write(int32(6))
        out.write(byteArrayOf(0, 0, 0, 1, (PPQ shr 8).toByte(), PPQ.toByte()))
        out.write("MTrk".toByteArray())
        out.write(int32(body.size))
        out.write(body)
        return out.toByteArray()
    }

    fun ticks(ms: Long): Long = (ms * 1000.0 * PPQ / US_PER_QUARTER).roundToLong()

    private fun int32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    fun writeVarLen(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val bytes = ArrayDeque<Int>()
        bytes.addFirst((v and 0x7F).toInt())
        v = v shr 7
        while (v > 0) {
            bytes.addFirst(((v and 0x7F) or 0x80).toInt())
            v = v shr 7
        }
        bytes.forEach { out.write(it) }
    }
}
