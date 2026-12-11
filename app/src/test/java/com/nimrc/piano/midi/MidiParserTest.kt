package com.nimrc.piano.midi

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiParserTest {
    private fun parse(vararg bytes: Int): List<MidiMessage> {
        val out = mutableListOf<MidiMessage>()
        MidiParser().feed(ByteArray(bytes.size) { bytes[it].toByte() }) { out += it }
        return out
    }

    @Test
    fun noteOnAndOff() {
        assertEquals(
            listOf(MidiMessage.NoteOn(0, 60, 100), MidiMessage.NoteOff(0, 60)),
            parse(0x90, 60, 100, 0x80, 60, 64),
        )
    }

    @Test
    fun velocityZeroIsNoteOff() {
        assertEquals(listOf(MidiMessage.NoteOff(2, 64)), parse(0x92, 64, 0))
    }

    @Test
    fun runningStatus() {
        assertEquals(
            listOf(MidiMessage.NoteOn(0, 60, 90), MidiMessage.NoteOn(0, 64, 90), MidiMessage.NoteOff(0, 60)),
            parse(0x90, 60, 90, 64, 90, 60, 0),
        )
    }

    @Test
    fun realTimeBytesInsideAMessageAreSkipped() {
        assertEquals(listOf(MidiMessage.NoteOn(0, 60, 90)), parse(0x90, 0xF8, 60, 0xFE, 90))
    }

    @Test
    fun sysexIsSkipped() {
        assertEquals(listOf(MidiMessage.NoteOn(0, 62, 70)), parse(0xF0, 0x41, 0x10, 0x42, 0xF7, 0x90, 62, 70))
    }

    @Test
    fun sustainPedalAndProgramChange() {
        assertEquals(
            listOf(MidiMessage.ControlChange(0, 64, 127), MidiMessage.NoteOn(0, 60, 1)),
            parse(0xB0, 64, 127, 0xC0, 5, 0x90, 60, 1),
        )
    }

    @Test
    fun messagesSplitAcrossBuffers() {
        val out = mutableListOf<MidiMessage>()
        val p = MidiParser()
        p.feed(byteArrayOf(0x90.toByte(), 60)) { out += it }
        p.feed(byteArrayOf(100)) { out += it }
        assertEquals(listOf(MidiMessage.NoteOn(0, 60, 100)), out)
    }

    @Test
    fun sustainKeepsReleasedKeysSounding() {
        val h = HeldNotes()
        h.noteOn(60)
        h.sustain(127)
        h.noteOff(60)
        h.noteOn(64)
        assertEquals(setOf(60, 64), h.sounding)
        assertEquals(setOf(64), h.keysDown)
        h.sustain(0)
        assertEquals(setOf(64), h.sounding)
        h.noteOff(64)
        assertEquals(emptySet<Int>(), h.sounding)
    }
}
