package com.nimrc.piano.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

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
        a.flush()
        val b = PracticeStore(dir).piece("beyer:beyer-001-theme")
        assertEquals(100.0 * 63 / 88, b.tempoPercent!!, 0.0)
        assertEquals(listOf(attempt(1)), b.attempts)
        assertNull(PracticeStore(dir).piece("builtin:other").tempoPercent)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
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
        val writer = PracticeStore(dir)
        writer.saveCourse("beyer", CourseState(learnedThrough = 5, lastOpened = "beyer-003"))
        assertEquals(CourseState(5, "beyer-003"), writer.course("beyer"))
        writer.flush()
        assertEquals(CourseState(5, "beyer-003"), PracticeStore(dir).course("beyer"))
    }

    @Test
    fun versionBumpsOnWrite() {
        val s = PracticeStore(tmp.newFolder())
        val v = s.version.value
        s.setTempoPercent("k", 60.0)
        assertEquals(v + 1, s.version.value)
    }

    private fun dayMillis(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun timedAttempt(
        at: Long,
        hits: Int = 10,
        expected: Int = 10,
        recordingEndMs: Long? = null,
    ) = Attempt(
        at = at,
        tempoMode = true,
        hands = HandSelection.BOTH,
        loop = null,
        percent = 100,
        bpm = 80,
        result = PassResult(expected, hits, expected - hits, 0, 95, 90, 20, emptyList()),
        recording = recordingEndMs?.let { listOf(RecEvent.On(0, 60, 90, Channel.STUDENT), RecEvent.Off(it, 60, Channel.STUDENT)) },
    )

    @Test
    fun statsAggregatesTodayStreakTotalDaysAndHitsWithoutDoubleCounting() {
        val dir = tmp.newFolder()
        val store = PracticeStore(dir)
        val today = LocalDate.of(2026, 6, 15)
        val now = dayMillis(today, 18)

        assertEquals(PracticeStats(0, 0, 0, 0, 0), store.stats(now))

        // Persist one piece to disk, then also keep a second piece in memory.
        store.addAttempt("beyer:01", timedAttempt(dayMillis(today.minusDays(2)), hits = 12))
        store.addAttempt("beyer:01", timedAttempt(dayMillis(today.minusDays(1)), hits = 8))
        store.addAttempt("beyer:01", timedAttempt(dayMillis(today, 9), hits = 15, recordingEndMs = 45_000L))
        // Non-piece files must be ignored by stats().
        store.saveCourse("beyer", CourseState(learnedThrough = 1))
        store.lastOpenedPieceKey = "beyer:01"
        store.importScore("Demo", "<score-partwise/>")
        store.flush()

        // Restart into a fresh store so beyer:01 is loaded from disk, and add an in-memory piece.
        val reopened = PracticeStore(dir)
        // Fallback duration: maxOf(15_000L, expected * 1000L) = 20_000L. Combined today = 65_000ms -> ceil = 2 min.
        reopened.addAttempt("beyer:02", timedAttempt(dayMillis(today, 14), hits = 20, expected = 20, recordingEndMs = null))
        // Also touch beyer:01 in cache so it exists both on disk and in cache -> must not double count.
        reopened.piece("beyer:01")

        val st = reopened.stats(now)
        assertEquals(2, st.todayAttempts)
        assertEquals(2, st.todayMinutes)
        assertEquals(3, st.streakDays)
        assertEquals(3, st.totalDays)
        assertEquals(12 + 8 + 15 + 20, st.totalHits)
    }

    @Test
    fun statsStreakCountsEndingYesterdayAndBreaksOnGap() {
        val dir = tmp.newFolder()
        val store = PracticeStore(dir)
        val today = LocalDate.of(2026, 6, 15)
        val now = dayMillis(today, 12)

        // Streak ending yesterday (2 days: yesterday + 2 days ago) plus an older disconnected day.
        store.addAttempt("k", timedAttempt(dayMillis(today.minusDays(5)), hits = 5))
        store.addAttempt("k", timedAttempt(dayMillis(today.minusDays(2)), hits = 5))
        store.addAttempt("k", timedAttempt(dayMillis(today.minusDays(1)), hits = 5))
        val yesterdayStreak = store.stats(now)
        assertEquals(0, yesterdayStreak.todayAttempts)
        assertEquals(0, yesterdayStreak.todayMinutes)
        assertEquals(2, yesterdayStreak.streakDays)
        assertEquals(3, yesterdayStreak.totalDays)
        assertEquals(15, yesterdayStreak.totalHits)

        // Two days later with no new attempts -> streak resets to 0.
        val afterGap = store.stats(dayMillis(today.plusDays(1), 12))
        assertEquals(0, afterGap.streakDays)
        assertEquals(3, afterGap.totalDays)
    }

    @Test
    fun importedScoreLifecycleSurvivesRestart() {
        val dir = tmp.newFolder()
        val store = PracticeStore(dir)
        val xmlA = "<score-partwise><work><work-title>Alpha</work-title></work></score-partwise>"
        val xmlB = "<score-partwise><work><work-title>Beta</work-title></work></score-partwise>"

        val v0 = store.version.value
        val a = store.importScore("Alpha", xmlA, quarterBpm = 96)
        assertTrue(a.key.startsWith("import:"))
        assertEquals("import:".length + 12, a.key.length)
        assertEquals(96, a.quarterBpm)
        assertEquals(v0 + 1, store.version.value)
        // Readable immediately before flush.
        assertEquals(xmlA, store.loadImportedXml(a.key))

        Thread.sleep(5)
        val b = store.importScore("Beta", xmlB)
        assertEquals(listOf(b.key, a.key), store.listImports().map { it.key })

        // Rename and persist.
        store.renameImport(a.key, "Alpha Renamed")
        store.flush()

        val hashA = a.key.removePrefix("import:")
        assertTrue(File(File(dir, "imports"), "$hashA.musicxml").isFile)

        // Reopen and verify persistence.
        val reopened = PracticeStore(dir)
        val listed = reopened.listImports()
        assertEquals(listOf(b.key, a.key), listed.map { it.key })
        assertEquals("Alpha Renamed", listed.first { it.key == a.key }.name)
        assertEquals(96, listed.first { it.key == a.key }.quarterBpm)
        assertEquals(xmlA, reopened.loadImportedXml(a.key))
        assertEquals(xmlB, reopened.loadImportedXml(b.key))
        assertNull(reopened.loadImportedXml("import:../escape"))

        // Delete removes entry and file.
        reopened.deleteImport(a.key)
        assertNull(reopened.loadImportedXml(a.key))
        assertEquals(listOf(b.key), reopened.listImports().map { it.key })
        reopened.flush()
        assertFalse(File(File(dir, "imports"), "$hashA.musicxml").exists())
        assertEquals(listOf(b.key), PracticeStore(dir).listImports().map { it.key })
    }

    @Test
    fun lastOpenedPieceKeyPersistsInSessionJson() {
        val dir = tmp.newFolder()
        val store = PracticeStore(dir)
        assertNull(store.lastOpenedPieceKey)

        store.lastOpenedPieceKey = "beyer:beyer-003"
        assertEquals("beyer:beyer-003", store.lastOpenedPieceKey)
        store.flush()
        assertTrue(File(dir, "session.json").isFile)
        assertEquals("beyer:beyer-003", PracticeStore(dir).lastOpenedPieceKey)

        val reopened = PracticeStore(dir)
        reopened.lastOpenedPieceKey = null
        reopened.flush()
        assertNull(PracticeStore(dir).lastOpenedPieceKey)
    }
}
