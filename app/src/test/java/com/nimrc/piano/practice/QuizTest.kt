package com.nimrc.piano.practice

import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.KeySignature
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun keySignatureScalesSpellingAndEngravingSteps() {
        assertEquals(setOf(0, 2, 4, 5, 7, 9, 11), KeySignature.C.diatonicPitchClasses())
        assertEquals(setOf(7, 9, 11, 0, 2, 4, 6), KeySignature.G.diatonicPitchClasses())
        assertEquals(setOf(5, 7, 9, 10, 0, 2, 4), KeySignature.F.diatonicPitchClasses())
        assertEquals(setOf(3, 5, 7, 8, 10, 0, 2), KeySignature.EB.diatonicPitchClasses())

        assertFalse(KeySignature.G.preferFlat)
        assertTrue(KeySignature.F.preferFlat)
        assertEquals("F♯4", KeySignature.G.spell(66).label(com.nimrc.piano.music.NoteNaming.LETTER))
        assertEquals("B♭4", KeySignature.F.spell(70).label(com.nimrc.piano.music.NoteNaming.LETTER))

        assertEquals(emptyList<Int>(), KeySignature.C.accidentalSteps(Clef.TREBLE))
        assertEquals(listOf(10, 7, 11), KeySignature.A.accidentalSteps(Clef.TREBLE))
        assertEquals(listOf(-4, -7, -3), KeySignature.A.accidentalSteps(Clef.BASS))
        assertEquals(listOf(6, 9, 5), KeySignature.EB.accidentalSteps(Clef.TREBLE))
        assertEquals(listOf(-8, -5, -9), KeySignature.EB.accidentalSteps(Clef.BASS))
    }

    @Test
    fun sightReadingWithKeySignaturesUsesDiatonicNotes() {
        val gMajor = SightReadingSession.buildPool(
            SightReadingConfig(ClefChoice.TREBLE, 60, 71, accidentals = false, keySignature = KeySignature.G),
        )
        assertEquals(7, gMajor.size)
        val pcs = gMajor.map { it.note.midi % 12 }.toSet()
        assertEquals(KeySignature.G.diatonicPitchClasses(), pcs)
        assertTrue(gMajor.any { it.note.midi == 66 && it.note.accidental == 1 })

        val fMajorAcc = SightReadingSession.buildPool(
            SightReadingConfig(ClefChoice.TREBLE, 60, 71, accidentals = true, keySignature = KeySignature.F),
        )
        assertEquals(12, fMajorAcc.size)
        assertTrue(fMajorAcc.any { it.note.midi == 70 && it.note.accidental == -1 })
    }

    @Test
    fun sightReadingIntervalAndTriadPartialAndSkipFlow() {
        var now = 0L
        val intervalConfig = SightReadingConfig(
            clef = ClefChoice.GRAND,
            lowMidi = 48,
            highMidi = 72,
            keySignature = KeySignature.G,
            mode = SightMode.INTERVAL,
        )
        val iPool = SightReadingSession.buildPool(intervalConfig)
        assertTrue(iPool.isNotEmpty())
        assertTrue(iPool.all { it.notes.size == 2 })
        // Each interval stays on one clef and spans a diatonic 2nd..6th.
        assertTrue(iPool.all { t ->
            val diff = t.notes[1].diatonicStep - t.notes[0].diatonicStep
            diff in 1..5 && t.notes.all { StaffLayout.autoClef(it.midi) == t.clef }
        })

        val triadSession = SightReadingSession(
            SightReadingConfig(ClefChoice.TREBLE, 60, 76, keySignature = KeySignature.C, mode = SightMode.TRIAD),
            Random(2),
        ) { now }
        val target = triadSession.current
        assertEquals(3, target.notes.size)
        val midis = target.notes.map { it.midi }
        // Press first note -> Partial.
        val p1 = triadSession.onNote(midis[0]) as Judgement.Partial
        assertEquals(setOf(midis[0]), p1.played)
        assertEquals(setOf(midis[1], midis[2]), p1.remaining)
        assertEquals(setOf(midis[0]), triadSession.playedInCurrent)
        assertEquals(setOf(midis[1], midis[2]), triadSession.remainingMidis)
        // Duplicate press stays Partial, not Wrong.
        assertTrue(triadSession.onNote(midis[0]) is Judgement.Partial)
        assertEquals(0, triadSession.wrong)
        // Wrong note increments wrong and resets streak.
        assertTrue(triadSession.onNote(40) is Judgement.Wrong)
        assertEquals(1, triadSession.wrong)
        // Finish remaining two notes -> Partial then Correct.
        assertTrue(triadSession.onNote(midis[2]) is Judgement.Partial)
        now = 900L
        val done = triadSession.onNote(midis[1]) as Judgement.Correct
        assertEquals(target, done.target)
        assertEquals(900L, done.reactionMs)
        assertEquals(1, triadSession.correct)
        assertTrue(triadSession.playedInCurrent.isEmpty())

        // Skip clears partial progress.
        val nextMidis = triadSession.current.notes.map { it.midi }
        assertTrue(triadSession.onNote(nextMidis[0]) is Judgement.Partial)
        triadSession.skip()
        assertTrue(triadSession.playedInCurrent.isEmpty())
    }

    @Test
    fun narrowRangeFallsBackToSingleNotes() {
        val narrow = SightReadingSession.buildPool(
            SightReadingConfig(ClefChoice.TREBLE, 60, 62, keySignature = KeySignature.C, mode = SightMode.TRIAD),
        )
        assertEquals(2, narrow.size)
        assertTrue(narrow.all { it.notes.size == 1 })
    }
}
