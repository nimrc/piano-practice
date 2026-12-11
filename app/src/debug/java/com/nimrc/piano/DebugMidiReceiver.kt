package com.nimrc.piano

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Debug builds only: feeds hex MIDI bytes from adb into the app as if a keyboard sent them.
 * `hex` is one message; `seq` is a comma-separated list of messages and `+<ms>` pauses, played
 * on a background thread so tempo mode can be exercised with real timing. With `beat` (a
 * float) the sequence waits until the running metronome reaches that beat, so adb latency
 * does not skew it.
 */
class DebugMidiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("hex")?.let { AppState.current?.injectMidi(bytes(it)) }
        val seq = intent.getStringExtra("seq") ?: return
        val beat = intent.getStringExtra("beat")?.toDoubleOrNull()
        Thread {
            if (beat != null) {
                val audio = AppState.current?.audio ?: return@Thread
                while ((audio.beatPositionAt(System.nanoTime()) ?: -1.0) < beat) Thread.sleep(1)
            }
            for (item in seq.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
                if (item.startsWith("+")) Thread.sleep(item.drop(1).toLong()) else AppState.current?.injectMidi(bytes(item))
            }
        }.start()
    }

    private fun bytes(hex: String) = hex.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()
}
