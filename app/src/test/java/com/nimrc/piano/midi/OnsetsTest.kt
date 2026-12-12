package com.nimrc.piano.midi

import com.nimrc.piano.InputEvent
import com.nimrc.piano.Source
import org.junit.Assert.assertEquals
import org.junit.Test

class OnsetsTest {
    private val d2 = 38
    private val e2 = 40
    private val f2 = 41
    private val g2 = 43

    private fun on(midi: Int, ms: Long) = InputEvent.NoteOn(midi, 80, ms * 1_000_000, Source.MIDI)
    private fun off(midi: Int, ms: Long) = InputEvent.NoteOff(midi, ms * 1_000_000, Source.MIDI)
    private fun pedal(down: Boolean, ms: Long) = InputEvent.Pedal(down, ms * 1_000_000)

    private fun play(vararg events: InputEvent): Onsets = events.fold(Onsets()) { o, e -> o.on(e) }

    /** D2 E2 F2 G2, 400 ms apart, each released [overlap] ms after the next key goes down. */
    private fun legato(overlap: Long): Array<InputEvent> {
        val keys = listOf(d2, e2, f2, g2)
        return keys.flatMapIndexed { i, k ->
            val t = i * 400L
            listOf(on(k, t), off(k, t + 400 + overlap))
        }.sortedBy { it.timeNanos }.toTypedArray()
    }

    @Test
    fun legatoOverlapsStaySingleNotes() {
        for (overlap in listOf(30L, 60L, 100L, 150L)) {
            assertEquals("overlap $overlap ms", listOf(setOf(d2), setOf(e2), setOf(f2), setOf(g2)), play(*legato(overlap)).groups)
        }
    }

    @Test
    fun fastLegatoStaysSingleNotes() {
        // Sixteenths at 120 BPM, each key held over the next by 100 ms.
        val o = play(on(d2, 0), on(e2, 125), off(d2, 225), on(f2, 250), off(e2, 350), on(g2, 375))
        assertEquals(listOf(setOf(d2), setOf(e2), setOf(f2), setOf(g2)), o.groups)
        assertEquals(setOf(g2), o.latest)
    }

    @Test
    fun blockChordIsOneGroup() {
        val o = play(on(60, 0), on(64, 8), on(67, 15), off(60, 600), off(64, 600), off(67, 600))
        assertEquals(listOf(setOf(60, 64, 67)), o.groups)
    }

    @Test
    fun restingFingersStaySeparate() {
        // Five-finger position: every finger stays down, nothing is released.
        val o = play(on(d2, 0), on(e2, 500), on(f2, 1000), on(g2, 1500))
        assertEquals(listOf(setOf(d2), setOf(e2), setOf(f2), setOf(g2)), o.groups)
    }

    @Test
    fun sustainPedalDoesNotMergeNotes() {
        val o = play(
            pedal(true, 0),
            on(d2, 10), off(d2, 300),
            on(e2, 400), off(e2, 700),
            on(f2, 800), off(f2, 1100),
            on(g2, 1200),
        )
        assertEquals(listOf(setOf(d2), setOf(e2), setOf(f2), setOf(g2)), o.groups)
    }

    @Test
    fun chordOverHeldNoteDoesNotRepeatIt() {
        // Left hand holds D2; a C-E-G chord on top is its own column without D2.
        val o = play(on(d2, 0), on(60, 500), on(64, 510), on(67, 520))
        assertEquals(listOf(setOf(d2), setOf(60, 64, 67)), o.groups)
    }

    @Test
    fun windowIsMeasuredFromTheFirstKey() {
        // A quick roll that keeps chaining keys 30 ms apart does not grow one chord forever.
        val o = play(on(60, 0), on(62, 30), on(64, 60), on(65, 90))
        assertEquals(listOf(setOf(60, 62), setOf(64, 65)), o.groups)
    }

    @Test
    fun keepsTheLastFour() {
        val o = play(*(0 until 6).map { on(60 + it, it * 300L) }.toTypedArray())
        assertEquals(listOf(62, 63, 64, 65).map { setOf(it) }, o.groups)
    }
}
