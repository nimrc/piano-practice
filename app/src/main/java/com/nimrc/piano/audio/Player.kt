package com.nimrc.piano.audio

import android.os.Handler
import android.os.HandlerThread
import com.nimrc.piano.midi.MidiController

/**
 * Plays the app's own notes (demo, the other hand, the teacher part, replays) at absolute
 * System.nanoTime instants: on the keyboard when it has MIDI in, otherwise on the synth.
 * MIDI transports do not reliably honour future timestamps, so MIDI sends are timed by a
 * dedicated thread; the synth places notes on exact frames itself.
 */
class Player(private val audio: AudioEngine, private val midi: MidiController) {
    private val thread = HandlerThread("player").also { it.start() }
    private val handler = Handler(thread.looper)
    private val token = Any()
    private val sounding = HashSet<Int>() // MIDI notes on, touched only on [thread]

    fun on(note: Int, velocity: Int, nanos: Long) {
        if (midi.state.value.canSend) {
            at(nanos) {
                midi.send(byteArrayOf(0x90.toByte(), note.toByte(), velocity.coerceIn(1, 127).toByte()))
                sounding += note
            }
        } else {
            audio.noteOnAt(note, velocity, nanos, TAG)
        }
    }

    fun off(note: Int, nanos: Long) {
        if (midi.state.value.canSend) {
            at(nanos) {
                midi.send(byteArrayOf(0x80.toByte(), note.toByte(), 0))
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

    /** Drops everything scheduled and silences what is sounding. */
    fun stopAll() {
        handler.removeCallbacksAndMessages(token)
        handler.post {
            sounding.forEach { midi.send(byteArrayOf(0x80.toByte(), it.toByte(), 0)) }
            sounding.clear()
        }
        audio.cancel(TAG)
    }

    fun release() {
        stopAll()
        thread.quitSafely()
    }

    private fun at(nanos: Long, block: () -> Unit) {
        val delayMs = ((nanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(0)
        handler.postDelayed(block, token, delayMs)
    }

    companion object {
        private const val TAG = 1
    }
}
