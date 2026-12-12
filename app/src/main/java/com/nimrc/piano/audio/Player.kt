package com.nimrc.piano.audio

import android.os.Handler
import android.os.HandlerThread
import com.nimrc.piano.midi.MidiController
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.abs

/**
 * Pure-Kotlin tracker of the last timestamp sent by [Player] for each MIDI pitch on [channel].
 * Used to recognize Soft-Thru echoes of the app's own playback without rejecting student notes.
 */
class LoopbackGuard(private val channel: Int = Player.APP_MIDI_CHANNEL) {
    private val lastSent = AtomicLongArray(128).apply {
        for (i in 0 until 128) set(i, UNSET)
    }

    fun record(midi: Int, timeNanos: Long = System.nanoTime()) {
        if (midi in 0..127) {
            lastSent.set(midi, timeNanos)
        }
    }

    fun isLoopbackEcho(
        channel: Int,
        midi: Int,
        timeNanos: Long,
        windowNanos: Long = DEFAULT_WINDOW_NANOS,
    ): Boolean {
        if (channel != this.channel || midi !in 0..127) return false
        val sent = lastSent.get(midi)
        if (sent == UNSET) return false
        return abs(timeNanos - sent) <= windowNanos
    }

    companion object {
        const val DEFAULT_WINDOW_NANOS = 100_000_000L
        private const val UNSET = Long.MIN_VALUE
    }
}

/**
 * Plays the app's own notes (demo, the other hand, the teacher part, replays, reference tones) at
 * absolute System.nanoTime instants: on the keyboard when it has MIDI in, otherwise on the synth.
 * MIDI playback is sent on [APP_MIDI_CHANNEL] (MIDI Channel 2) so accompaniment NoteOff never cuts
 * off student notes on Channel 1. MIDI transports do not reliably honour future timestamps, so MIDI
 * sends are timed by a dedicated thread; the synth places notes on exact frames itself.
 */
class Player(private val audio: AudioEngine, private val midi: MidiController) {
    private val thread = HandlerThread("player").also { it.start() }
    private val handler = Handler(thread.looper)
    private val token = Any()
    private val sounding = HashSet<Int>() // MIDI notes on, touched only on [thread]
    private val loopback = LoopbackGuard(APP_MIDI_CHANNEL)

    fun on(note: Int, velocity: Int, nanos: Long) {
        if (midi.state.value.canSend) {
            at(nanos) {
                sendNoteOn(note, velocity)
                sounding += note
            }
        } else {
            audio.noteOnAt(note, velocity, nanos, TAG)
        }
    }

    fun off(note: Int, nanos: Long) {
        if (midi.state.value.canSend) {
            at(nanos) {
                sendNoteOff(note)
                sounding -= note
            }
        } else {
            audio.noteOffAt(note, nanos, TAG)
        }
    }

    fun note(note: Int, velocity: Int, onNanos: Long, offNanos: Long) {
        on(note, velocity, onNanos)
        off(note, maxOf(offNanos, onNanos + 1))
    }

    /**
     * Plays reference notes on [APP_MIDI_CHANNEL] when the keyboard supports MIDI in, otherwise
     * delegates to [AudioEngine.play]. With [stepMs] > 0 the notes play one after another.
     */
    fun sendReference(midis: List<Int>, durationMs: Double = 900.0, stepMs: Double = 0.0) {
        if (midi.state.value.canSend) {
            val durMs = durationMs.toLong().coerceAtLeast(1L)
            midis.forEachIndexed { i, m ->
                val onDelayMs = (i * stepMs).toLong().coerceAtLeast(0L)
                handler.postDelayed(
                    {
                        sendNoteOn(m, 80)
                        sounding += m
                    },
                    token,
                    onDelayMs,
                )
                handler.postDelayed(
                    {
                        sendNoteOff(m)
                        sounding -= m
                    },
                    token,
                    onDelayMs + durMs,
                )
            }
        } else {
            audio.play(midis, durationMs, stepMs)
        }
    }

    /** Returns true when an incoming MIDI note looks like a Soft-Thru echo of a note we just sent. */
    fun isLoopbackEcho(
        channel: Int,
        midi: Int,
        timeNanos: Long,
        windowNanos: Long = LoopbackGuard.DEFAULT_WINDOW_NANOS,
    ): Boolean = loopback.isLoopbackEcho(channel, midi, timeNanos, windowNanos)

    /** Drops everything scheduled and silences what is sounding. */
    fun stopAll() {
        handler.removeCallbacksAndMessages(token)
        handler.post {
            sounding.forEach { sendNoteOff(it) }
            sounding.clear()
        }
        audio.cancel(TAG)
    }

    fun release() {
        stopAll()
        thread.quitSafely()
    }

    private fun sendNoteOn(note: Int, velocity: Int) {
        val now = System.nanoTime()
        loopback.record(note, now)
        midi.send(byteArrayOf(NOTE_ON_STATUS, note.toByte(), velocity.coerceIn(1, 127).toByte()), now)
    }

    private fun sendNoteOff(note: Int) {
        val now = System.nanoTime()
        loopback.record(note, now)
        midi.send(byteArrayOf(NOTE_OFF_STATUS, note.toByte(), 0), now)
    }

    private fun at(nanos: Long, block: () -> Unit) {
        val delayMs = ((nanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(0)
        handler.postDelayed(block, token, delayMs)
    }

    companion object {
        /** 0-based channel 1 = MIDI Channel 2 (status bytes 0x91 / 0x81). */
        const val APP_MIDI_CHANNEL = 1
        private const val TAG = 1
        private const val NOTE_ON_STATUS = (0x90 or APP_MIDI_CHANNEL).toByte()
        private const val NOTE_OFF_STATUS = (0x80 or APP_MIDI_CHANNEL).toByte()
    }
}
