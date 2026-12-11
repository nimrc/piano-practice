package com.nimrc.piano.practice

import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import com.nimrc.piano.music.spellInterval
import kotlin.random.Random

enum class IntervalMode(val zh: String) {
    PLAY_SECOND("弹出第二个音"),
    NAME_SHOWN("识别谱上音程"),
    EAR("听辨音程"),
}

data class IntervalConfig(
    val mode: IntervalMode = IntervalMode.PLAY_SECOND,
    val intervals: Set<Interval> = Interval.BEGINNER,
    val directions: Set<IntervalDirection> = setOf(IntervalDirection.UP),
    val harmonic: Boolean = false,
    val lowMidi: Int = 48, // C3
    val highMidi: Int = 79, // G5
)

data class IntervalQuestion(
    val root: SpelledNote,
    val second: SpelledNote,
    val interval: Interval,
    val direction: IntervalDirection,
    val clef: Clef,
)

sealed interface IntervalResult {
    data class Correct(val question: IntervalQuestion) : IntervalResult
    data class Wrong(val question: IntervalQuestion, val played: Int?, val chosen: Interval?) : IntervalResult
    /** A key that counts toward the answer but does not settle it yet. */
    data object Partial : IntervalResult
}

class IntervalQuiz(val config: IntervalConfig, private val random: Random = Random.Default) {
    var question: IntervalQuestion = next(null)
        private set
    var correct = 0
        private set
    var wrong = 0
        private set
    var streak = 0
        private set
    private val pressed = mutableSetOf<Int>()
    /** Whether the current question has already been answered wrongly once. */
    var missed = false
        private set

    val accuracy: Double? get() = if (correct + wrong == 0) null else correct.toDouble() / (correct + wrong)

    init {
        require(config.intervals.isNotEmpty() && config.directions.isNotEmpty())
    }

    /** A key press. Returns null when the key is ignored (the root in 弹出第二个音, any key in 听辨). */
    fun onNote(midi: Int): IntervalResult? {
        val q = question
        return when (config.mode) {
            IntervalMode.EAR -> null
            IntervalMode.PLAY_SECOND -> when (midi) {
                q.second.midi -> correct()
                q.root.midi -> null
                else -> wrong(midi, null)
            }
            IntervalMode.NAME_SHOWN -> {
                if (midi != q.root.midi && midi != q.second.midi) return wrong(midi, null)
                pressed += midi
                if (q.root.midi in pressed && q.second.midi in pressed) correct() else IntervalResult.Partial
            }
        }
    }

    fun answer(interval: Interval): IntervalResult =
        if (interval == question.interval) correct() else wrong(null, interval)

    fun nextQuestion() {
        question = next(question)
        pressed.clear()
        missed = false
    }

    private fun correct(): IntervalResult {
        val q = question
        if (!missed) {
            correct++
            streak++
        }
        nextQuestion()
        return IntervalResult.Correct(q)
    }

    private fun wrong(played: Int?, chosen: Interval?): IntervalResult {
        if (!missed) wrong++
        missed = true
        streak = 0
        pressed.clear()
        return IntervalResult.Wrong(question, played, chosen)
    }

    private fun next(previous: IntervalQuestion?): IntervalQuestion {
        val intervals = config.intervals.toList()
        val directions = config.directions.toList()
        val roots = (config.lowMidi..config.highMidi).filter(::isWhiteKey)
        repeat(500) {
            val interval = intervals[random.nextInt(intervals.size)]
            val direction = directions[random.nextInt(directions.size)]
            val root = SpelledNote.fromMidi(roots[random.nextInt(roots.size)])
            val second = spellInterval(root, interval, direction) ?: return@repeat
            if (second.accidental !in -1..1) return@repeat
            if (second.midi !in config.lowMidi..config.highMidi) return@repeat
            // A3 and up reads comfortably on the treble staff with ledger lines.
            val clef = if (minOf(root.midi, second.midi) >= 57) Clef.TREBLE else Clef.BASS
            if (!fits(root, clef) || !fits(second, clef)) return@repeat
            val q = IntervalQuestion(root, second, interval, direction, clef)
            if (previous != null && q.root == previous.root && q.interval == previous.interval && intervals.size + roots.size > 2) {
                return@repeat
            }
            return q
        }
        error("no interval question fits $config")
    }

    // Keep both notes within three ledger lines of the chosen staff.
    private fun fits(note: SpelledNote, clef: Clef): Boolean {
        val (bottom, top) = StaffLayout.staffRange(clef)
        return note.diatonicStep in bottom - 6..top + 6
    }
}
