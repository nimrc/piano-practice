package com.nimrc.piano

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Debug builds only: feeds hex MIDI bytes from adb into the app as if a keyboard sent them. */
class DebugMidiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hex = intent.getStringExtra("hex") ?: return
        val bytes = hex.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()
        AppState.current?.injectMidi(bytes)
    }
}
