package com.nimrc.piano.practice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class RecordingTest {
    private val ms = 1_000_000L

    @Test
    fun recorderStampsRelativeToTheStartAndClosesHeldNotes() {
        val r = Recorder(startNanos = 1_000 * ms)
        r.cursor(1_000 * ms, 0)
        r.on(1_100 * ms, 60, 90)
        r.on(1_150 * ms, 48, 70, Channel.OTHER_HAND)
        r.off(1_400 * ms, 60)
        r.off(1_500 * ms, 61) // never pressed: dropped
        r.on(900 * ms, 62, 50) // during the count-in: clamped to 0
        val events = r.finish(2_000 * ms)
        assertEquals(
            listOf(
                RecEvent.Cursor(0, 0),
                RecEvent.On(0, 62, 50, Channel.STUDENT),
                RecEvent.On(100, 60, 90, Channel.STUDENT),
                RecEvent.On(150, 48, 70, Channel.OTHER_HAND),
                RecEvent.Off(400, 60, Channel.STUDENT),
                RecEvent.Off(1000, 48, Channel.OTHER_HAND),
                RecEvent.Off(1000, 62, Channel.STUDENT),
            ).toSet(),
            events.toSet(),
        )
        assertEquals(events.sortedBy { it.timeMs }, events)
    }

    @Test
    fun replayHandsOutEventsAsTimePasses() {
        val p = Replay(listOf(RecEvent.On(0, 60, 90, Channel.STUDENT), RecEvent.Off(500, 60, Channel.STUDENT), RecEvent.Cursor(250, 1)))
        assertEquals(500, p.durationMs)
        assertEquals(1, p.due(100).size)
        assertEquals(listOf(RecEvent.Cursor(250, 1)), p.due(300))
        assertEquals(1, p.due(1000).size)
        assertTrue(p.done)
    }

    @Test
    fun smfHasHeaderTempoAndTimedNotes() {
        val bytes = SmfWriter.write(
            listOf(
                RecEvent.On(0, 60, 100, Channel.STUDENT),
                RecEvent.Cursor(10, 3),
                RecEvent.Off(500, 60, Channel.STUDENT),
                RecEvent.On(500, 48, 64, Channel.TEACHER),
                RecEvent.Off(1000, 48, Channel.TEACHER),
            ),
        )
        assertEquals("MThd", String(bytes, 0, 4))
        assertArrayEquals(byteArrayOf(0, 0, 0, 6, 0, 0, 0, 1, 0x01, 0xE0.toByte()), bytes.copyOfRange(4, 14))
        assertEquals("MTrk", String(bytes, 14, 4))
        val body = bytes.copyOfRange(22, bytes.size)
        val len = bytes.copyOfRange(18, 22).fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
        assertEquals(body.size, len)
        val expected = byteArrayOf(
            0, 0xFF.toByte(), 0x51, 3, 0x07, 0xA1.toByte(), 0x20, // 500000 us per quarter
            0, 0x90.toByte(), 60, 100,
            0x83.toByte(), 0x60, 0x80.toByte(), 60, 0, // 480 ticks = 500 ms
            0, 0x92.toByte(), 48, 64,
            0x83.toByte(), 0x60, 0x82.toByte(), 48, 0,
            0, 0xFF.toByte(), 0x2F, 0,
        )
        assertArrayEquals(expected, body)
    }

    @Test
    fun cutAppNotesEndsAccompanimentAtTheCut() {
        val r = Recorder(0)
        r.on(0, 60, 90)
        r.on(0, 48, 70, Channel.TEACHER)
        r.off(800 * ms, 48, Channel.TEACHER)
        r.cutAppNotes(200 * ms)
        r.off(300 * ms, 60)
        val events = r.finish(400 * ms)
        assertTrue(events.contains(RecEvent.Off(200, 48, Channel.TEACHER)))
        assertTrue(events.none { it == RecEvent.Off(800, 48, Channel.TEACHER) })
        assertTrue(events.contains(RecEvent.Off(300, 60, Channel.STUDENT)))
    }

    @Test
    fun cutAppNotesRemovesLaterAppOnsAndEndsNotesSoundingAtTheCut() {
        val r = Recorder(0)
        r.on(0, 48, 70, Channel.TEACHER)
        r.off(2000 * ms, 48, Channel.TEACHER)
        r.on(1500 * ms, 50, 70, Channel.TEACHER)
        r.off(2000 * ms, 50, Channel.TEACHER)
        r.cutAppNotes(600 * ms)
        val events = r.finish(800 * ms)
        assertTrue(events.contains(RecEvent.Off(600, 48, Channel.TEACHER)))
        assertTrue(events.none { it == RecEvent.On(1500, 50, 70, Channel.TEACHER) })
        assertTrue(events.none { it == RecEvent.Off(2000, 50, Channel.TEACHER) })
        assertTrue(events.none { it == RecEvent.Off(2000, 48, Channel.TEACHER) })
    }

    @Test
    fun varLenEncoding() {
        fun enc(v: Long) = ByteArrayOutputStream().also { SmfWriter.writeVarLen(it, v) }.toByteArray()
        assertArrayEquals(byteArrayOf(0), enc(0))
        assertArrayEquals(byteArrayOf(0x7F), enc(127))
        assertArrayEquals(byteArrayOf(0x81.toByte(), 0), enc(128))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x7F), enc(16383))
        assertEquals(960L, SmfWriter.ticks(1000))
    }
}
