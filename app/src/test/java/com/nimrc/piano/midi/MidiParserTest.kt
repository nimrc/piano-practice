package com.nimrc.piano.midi

import com.nimrc.piano.audio.LoopbackGuard
import com.nimrc.piano.audio.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun parsesMultipleMidiChannelsIncludingAppChannel() {
        assertEquals(1, Player.APP_MIDI_CHANNEL)
        assertEquals(
            listOf(
                MidiMessage.NoteOn(0, 60, 100),
                MidiMessage.NoteOn(1, 60, 80),
                MidiMessage.NoteOff(1, 60),
                MidiMessage.NoteOff(1, 64),
                MidiMessage.ControlChange(1, CC_SUSTAIN, 127),
                MidiMessage.NoteOn(15, 72, 90),
                MidiMessage.NoteOff(0, 60),
            ),
            parse(
                0x90, 60, 100, // ch 0 student note on
                0x91, 60, 80,  // ch 1 app note on
                0x81, 60, 0,   // ch 1 app note off
                0x91, 64, 0,   // ch 1 vel=0 note off
                0xB1, 64, 127, // ch 1 sustain CC
                0x9F, 72, 90,  // ch 15 note on
                0x80, 60, 0,   // ch 0 student note off
            ),
        )
    }

    @Test
    fun loopbackGuardMatchesOnlyAppChannelWithinWindow() {
        val guard = LoopbackGuard()
        val t0 = 1_000_000_000L
        val win = LoopbackGuard.DEFAULT_WINDOW_NANOS

        // Unrecorded pitch never matches, even near timestamp 0.
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, 0L))
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, 50_000_000L))

        guard.record(60, t0)

        // Exact timestamp and within +/- window on APP_MIDI_CHANNEL match.
        assertTrue(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0))
        assertTrue(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 + win))
        assertTrue(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 - win))

        // Just outside the window does not match.
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 + win + 1L))
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 - win - 1L))

        // Student channel (0) or other channels never match, even at the exact same timestamp.
        assertFalse(guard.isLoopbackEcho(0, 60, t0))
        assertFalse(guard.isLoopbackEcho(2, 60, t0))

        // Different pitch on APP_MIDI_CHANNEL does not match.
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 61, t0))

        // Custom window works.
        assertTrue(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 + 5_000L, windowNanos = 10_000L))
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0 + 10_001L, windowNanos = 10_000L))

        // Out-of-range MIDI pitches are safely ignored.
        guard.record(-1, t0)
        guard.record(128, t0)
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, -1, t0))
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 128, t0))

        // Updating timestamp replaces the previous one.
        val t1 = t0 + 500_000_000L
        guard.record(60, t1)
        assertFalse(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t0))
        assertTrue(guard.isLoopbackEcho(Player.APP_MIDI_CHANNEL, 60, t1 + 10_000_000L))
    }
}
