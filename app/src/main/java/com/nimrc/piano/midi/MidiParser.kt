package com.nimrc.piano.midi

sealed interface MidiMessage {
    data class NoteOn(val channel: Int, val note: Int, val velocity: Int) : MidiMessage
    data class NoteOff(val channel: Int, val note: Int) : MidiMessage
    data class ControlChange(val channel: Int, val controller: Int, val value: Int) : MidiMessage
}

const val CC_SUSTAIN = 64

/**
 * Turns a MIDI byte stream into messages. Handles running status, real-time bytes
 * interleaved anywhere, and skips SysEx. Note-on with velocity 0 is a note-off.
 */
class MidiParser {
    private var status = 0
    private val data = IntArray(2)
    private var count = 0
    private var inSysex = false

    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size, out: (MidiMessage) -> Unit) {
        for (i in offset until offset + length) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b >= 0xF8 -> Unit // real-time: clock, active sensing...
                b == 0xF0 -> { inSysex = true; status = 0 }
                b == 0xF7 -> inSysex = false
                b >= 0x80 -> {
                    inSysex = false
                    // System common messages cancel running status.
                    status = if (b < 0xF0) b else 0
                    count = 0
                }
                inSysex || status == 0 -> Unit
                else -> {
                    data[count++] = b
                    if (count == dataLength(status)) {
                        count = 0
                        decode(status, data)?.let(out)
                    }
                }
            }
        }
    }

    private fun dataLength(status: Int): Int = when (status and 0xF0) {
        0xC0, 0xD0 -> 1
        else -> 2
    }

    private fun decode(status: Int, d: IntArray): MidiMessage? {
        val ch = status and 0x0F
        return when (status and 0xF0) {
            0x90 -> if (d[1] == 0) MidiMessage.NoteOff(ch, d[0]) else MidiMessage.NoteOn(ch, d[0], d[1])
            0x80 -> MidiMessage.NoteOff(ch, d[0])
            0xB0 -> MidiMessage.ControlChange(ch, d[0], d[1])
            else -> null
        }
    }
}

/**
 * Which keys sound, given key presses and the sustain pedal (CC64 ≥ 64 is down).
 */
class HeldNotes {
    private val down = mutableSetOf<Int>()
    private val sustained = mutableSetOf<Int>()
    var pedal = false
        private set

    val sounding: Set<Int> get() = down + sustained
    val keysDown: Set<Int> get() = down.toSet()

    fun noteOn(note: Int) {
        down += note
        sustained -= note
    }

    fun noteOff(note: Int) {
        if (down.remove(note) && pedal) sustained += note
    }

    fun sustain(value: Int) {
        pedal = value >= 64
        if (!pedal) sustained.clear()
    }

    fun clear() {
        down.clear()
        sustained.clear()
        pedal = false
    }
}
