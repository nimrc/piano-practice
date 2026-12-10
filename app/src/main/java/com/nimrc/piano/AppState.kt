package com.nimrc.piano

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import com.nimrc.piano.audio.AudioEngine
import com.nimrc.piano.midi.BleMidiScanner
import com.nimrc.piano.midi.CC_SUSTAIN
import com.nimrc.piano.midi.HeldNotes
import com.nimrc.piano.midi.MidiController
import com.nimrc.piano.midi.MidiMessage
import com.nimrc.piano.midi.MidiParser
import com.nimrc.piano.music.NoteNaming
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Source { MIDI, SCREEN }

sealed interface InputEvent {
    val timeNanos: Long

    data class NoteOn(val midi: Int, val velocity: Int, override val timeNanos: Long, val source: Source) : InputEvent
    data class NoteOff(val midi: Int, override val timeNanos: Long, val source: Source) : InputEvent
    data class Pedal(val down: Boolean, override val timeNanos: Long) : InputEvent
}

data class Settings(
    val naming: NoteNaming = NoteNaming.LETTER,
    val preferFlat: Boolean = false,
    /** Play MIDI input through the app's synth, for keyboards without speakers. */
    val monitorInput: Boolean = false,
    val showLandmarks: Boolean = true,
)

/** Merges MIDI and on-screen keys into one stream and tracks what sounds. */
class InputHub {
    private val held = HeldNotes()
    private val _sounding = MutableStateFlow<Set<Int>>(emptySet())
    val sounding: StateFlow<Set<Int>> = _sounding.asStateFlow()
    private val _pedal = MutableStateFlow(false)
    val pedal: StateFlow<Boolean> = _pedal.asStateFlow()
    private val _events = MutableSharedFlow<InputEvent>(extraBufferCapacity = 512)
    val events: SharedFlow<InputEvent> = _events.asSharedFlow()

    @Synchronized
    fun emit(e: InputEvent) {
        when (e) {
            is InputEvent.NoteOn -> held.noteOn(e.midi)
            is InputEvent.NoteOff -> held.noteOff(e.midi)
            is InputEvent.Pedal -> held.sustain(if (e.down) 127 else 0)
        }
        _sounding.value = held.sounding
        _pedal.value = held.pedal
        _events.tryEmit(e)
    }

    @Synchronized
    fun reset() {
        held.clear()
        _sounding.value = emptySet()
        _pedal.value = false
    }
}

class AppState(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val input = InputHub()
    val audio = AudioEngine()
    val midi = MidiController(app, ::onMidi)
    val ble = BleMidiScanner(app)

    private val injectParser = MidiParser()
    private val main = Handler(Looper.getMainLooper())

    init {
        current = this
    }

    /** Feeds raw MIDI bytes through the same path as a keyboard; used by the debug-only broadcast receiver. */
    fun injectMidi(bytes: ByteArray) {
        synchronized(injectParser) { injectParser.feed(bytes) { onMidi(it, System.nanoTime()) } }
    }

    fun onForeground() {
        audio.start()
        midi.start()
    }

    fun onBackground() {
        midi.stop()
        audio.stop()
        ble.stop()
        input.reset()
    }

    private fun onMidi(m: MidiMessage, timestamp: Long) {
        val t = if (timestamp > 0) timestamp else System.nanoTime()
        when (m) {
            is MidiMessage.NoteOn -> {
                input.emit(InputEvent.NoteOn(m.note, m.velocity, t, Source.MIDI))
                if (_settings.value.monitorInput) audio.noteOn(m.note, m.velocity)
            }
            is MidiMessage.NoteOff -> {
                input.emit(InputEvent.NoteOff(m.note, t, Source.MIDI))
                if (_settings.value.monitorInput) audio.noteOff(m.note)
            }
            is MidiMessage.ControlChange -> if (m.controller == CC_SUSTAIN) {
                input.emit(InputEvent.Pedal(m.value >= 64, t))
            }
        }
    }

    // ---- On-screen keyboard ----

    fun screenKeyDown(midi: Int) {
        input.emit(InputEvent.NoteOn(midi, 90, System.nanoTime(), Source.SCREEN))
        audio.noteOn(midi, 90)
    }

    fun screenKeyUp(midi: Int) {
        input.emit(InputEvent.NoteOff(midi, System.nanoTime(), Source.SCREEN))
        audio.noteOff(midi)
    }

    // ---- Reference tones ----

    /**
     * Plays reference notes: on the keyboard itself when it has MIDI in, else on the app synth.
     * With [stepMs] > 0 the notes play one after another.
     */
    fun playReference(midis: List<Int>, durationMs: Double = 900.0, stepMs: Double = 0.0) {
        if (midi.state.value.canSend) {
            // Not every MIDI transport honours future timestamps, so the delays are ours; a few ms of jitter is fine here.
            midis.forEachIndexed { i, m ->
                val on = (i * stepMs).toLong()
                main.postDelayed({ midi.send(byteArrayOf(0x90.toByte(), m.toByte(), 80)) }, on)
                main.postDelayed({ midi.send(byteArrayOf(0x80.toByte(), m.toByte(), 0)) }, on + durationMs.toLong())
            }
        } else {
            audio.play(midis, durationMs, stepMs)
        }
    }

    // ---- Settings ----

    fun updateSettings(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        prefs.edit()
            .putString("naming", s.naming.name)
            .putBoolean("preferFlat", s.preferFlat)
            .putBoolean("monitorInput", s.monitorInput)
            .putBoolean("showLandmarks", s.showLandmarks)
            .apply()
    }

    private fun loadSettings() = Settings(
        naming = runCatching { NoteNaming.valueOf(prefs.getString("naming", null)!!) }.getOrDefault(NoteNaming.LETTER),
        preferFlat = prefs.getBoolean("preferFlat", false),
        monitorInput = prefs.getBoolean("monitorInput", false),
        showLandmarks = prefs.getBoolean("showLandmarks", true),
    )

    override fun onCleared() {
        onBackground()
        if (current === this) current = null
    }

    companion object {
        @Volatile
        var current: AppState? = null
            private set
    }
}
