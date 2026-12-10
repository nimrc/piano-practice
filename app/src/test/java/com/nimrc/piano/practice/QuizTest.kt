package com.nimrc.piano.practice

import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuizTest {
    @Test
    fun sightReadingPoolRespectsClefAndRange() {
        val treble = SightReadingSession.buildPool(SightReadingConfig(ClefChoice.TREBLE, 60, 81, accidentals = false))
        assertEquals(13, treble.size) // C4..A5 white keys
        assertTrue(treble.all { it.clef == Clef.TREBLE && isWhiteKey(it.note.midi) })

        val withAcc = SightReadingSession.buildPool(SightReadingConfig(ClefChoice.BASS, 48, 59, accidentals = true))
        // 7 white keys, 5 black keys spelled both ways.
        assertEquals(17, withAcc.size)
        assertTrue(withAcc.all { it.clef == Clef.BASS })

        val grand = SightReadingSession.buildPool(SightReadingConfig(ClefChoice.GRAND, 55, 64))
        assertTrue(grand.all { it.clef == StaffLayout.autoClef(it.note.midi) })
    }

    @Test
    fun sightReadingJudgesAndCounts() {
        var now = 0L
        val s = SightReadingSession(SightReadingConfig(ClefChoice.TREBLE, 60, 72), Random(1)) { now }
        val first = s.current
        val wrongKey = if (first.note.midi == 60) 62 else 60
        assertEquals(Judgement.Wrong(first, wrongKey), s.onNote(wrongKey))
        now = 1500
        val j = s.onNote(first.note.midi)
        assertEquals(Judgement.Correct(first, 1500), j)
        assertEquals(1, s.correct)
        assertEquals(1, s.wrong)
        assertEquals(0.5, s.accuracy!!, 1e-9)
        assertEquals(1, s.streak)
        assertEquals(SightReadingSession.QUEUE_SIZE, s.queue.size)
        // Consecutive targets differ.
        s.queue.zipWithNext().forEach { (a, b) -> assertTrue(a.note.midi != b.note.midi) }
    }

    @Test
    fun playSecondNote() {
        val q = IntervalQuiz(IntervalConfig(IntervalMode.PLAY_SECOND), Random(3))
        val question = q.question
        assertNull(q.onNote(question.root.midi))
        val wrong = (40..90).first { it != question.root.midi && it != question.second.midi }
        assertTrue(q.onNote(wrong) is IntervalResult.Wrong)
        assertEquals(IntervalResult.Correct(question), q.onNote(question.second.midi))
        // A miss before the right answer counts as wrong, not correct.
        assertEquals(0, q.correct)
        assertEquals(1, q.wrong)
    }

    @Test
    fun nameShownAcceptsBothKeysOrTheName() {
        val q = IntervalQuiz(IntervalConfig(IntervalMode.NAME_SHOWN), Random(5))
        val a = q.question
        assertEquals(IntervalResult.Partial, q.onNote(a.second.midi))
        assertEquals(IntervalResult.Correct(a), q.onNote(a.root.midi))
        val b = q.question
        assertEquals(IntervalResult.Correct(b), q.answer(b.interval))
        assertEquals(2, q.correct)
        val c = q.question
        val other = Interval.entries.first { it != c.interval }
        assertTrue(q.answer(other) is IntervalResult.Wrong)
    }

    @Test
    fun earModeIgnoresKeys() {
        val q = IntervalQuiz(IntervalConfig(IntervalMode.EAR), Random(7))
        assertNull(q.onNote(60))
        assertEquals(IntervalResult.Correct(q.question), q.answer(q.question.interval))
    }

    @Test
    fun questionsStayInsideTheConfiguration() {
        val config = IntervalConfig(
            intervals = setOf(Interval.MAJOR_3, Interval.PERFECT_5, Interval.OCTAVE),
            directions = setOf(IntervalDirection.UP, IntervalDirection.DOWN),
        )
        val q = IntervalQuiz(config, Random(11))
        repeat(300) {
            val x = q.question
            assertTrue(x.interval in config.intervals)
            assertTrue(x.direction in config.directions)
            val sign = if (x.direction == IntervalDirection.UP) 1 else -1
            assertEquals(x.root.midi + sign * x.interval.semitones, x.second.midi)
            assertTrue(x.root.midi in config.lowMidi..config.highMidi && x.second.midi in config.lowMidi..config.highMidi)
            assertTrue(x.second.accidental in -1..1)
            q.nextQuestion()
        }
    }
}
