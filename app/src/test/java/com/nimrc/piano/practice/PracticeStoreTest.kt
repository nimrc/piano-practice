package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PracticeStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val result = PassResult(10, 9, 1, 0, 90, 80, 45, listOf(0, 1, 0))
    private fun attempt(at: Long, rec: Boolean = true) = Attempt(
        at = at,
        tempoMode = true,
        hands = HandSelection.LEFT,
        loop = 1..2,
        percent = 65,
        bpm = 52,
        result = result,
        recording = if (rec) listOf(RecEvent.Cursor(0, 0), RecEvent.On(10, 60, 90, Channel.STUDENT), RecEvent.Off(300, 60, Channel.STUDENT), RecEvent.On(0, 48, 40, Channel.TEACHER)) else null,
    )

    @Test
    fun recordsSurviveARestart() {
        val dir = tmp.newFolder()
        val a = PracticeStore(dir)
        a.setTempoPercent("beyer:beyer-001-theme", 100.0 * 63 / 88)
        a.addAttempt("beyer:beyer-001-theme", attempt(1))
        val b = PracticeStore(dir).piece("beyer:beyer-001-theme")
        assertEquals(100.0 * 63 / 88, b.tempoPercent!!, 0.0)
        assertEquals(listOf(attempt(1)), b.attempts)
        assertNull(PracticeStore(dir).piece("builtin:other").tempoPercent)
    }

    @Test
    fun wholePercentsSavedBeforeBpmStepsStillLoad() {
        assertEquals(68.0, PracticeStore.decodePiece(org.json.JSONObject("""{"tempoPercent":68}""")).tempoPercent!!, 0.0)
    }

    @Test
    fun onlyTheNewestPassesKeepTheirRecording() {
        val s = PracticeStore(tmp.newFolder())
        repeat(PracticeStore.KEEP_RECORDINGS + 3) { s.addAttempt("k", attempt(it.toLong())) }
        val all = s.piece("k").attempts
        assertEquals(PracticeStore.KEEP_RECORDINGS + 3, all.size)
        assertEquals(3, all.count { it.recording == null })
        assertNull(all.first().recording)
        assertEquals(4, all.last().recording!!.size)
    }

    @Test
    fun courseStateRoundTrips() {
        val dir = tmp.newFolder()
        assertEquals(CourseState(), PracticeStore(dir).course("beyer"))
        PracticeStore(dir).saveCourse("beyer", CourseState(learnedThrough = 5, lastOpened = "beyer-003"))
        assertEquals(CourseState(5, "beyer-003"), PracticeStore(dir).course("beyer"))
    }

    @Test
    fun versionBumpsOnWrite() {
        val s = PracticeStore(tmp.newFolder())
        val v = s.version.value
        s.setTempoPercent("k", 60.0)
        assertEquals(v + 1, s.version.value)
    }
}
