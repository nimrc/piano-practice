package com.nimrc.piano.practice

import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import kotlin.random.Random

enum class ClefChoice(val zh: String) { TREBLE("高音"), BASS("低音"), GRAND("大谱表") }

data class SightReadingConfig(
    val clef: ClefChoice = ClefChoice.TREBLE,
    val lowMidi: Int = 60, // C4
    val highMidi: Int = 81, // A5
    val accidentals: Boolean = false,
) {
    companion object {
        fun defaultRange(clef: ClefChoice): IntRange = when (clef) {
            ClefChoice.TREBLE -> 60..81 // C4–A5
            ClefChoice.BASS -> 40..60 // E2–C4
            ClefChoice.GRAND -> 43..79 // G2–G5
        }

        /** The widest range offered for a clef. */
        fun allowedRange(clef: ClefChoice): IntRange = when (clef) {
            ClefChoice.TREBLE -> 55..88 // G3–E6
            ClefChoice.BASS -> 33..67 // A1–G4
            ClefChoice.GRAND -> 33..88
        }
    }
}

data class Target(val note: SpelledNote, val clef: Clef)

sealed interface Judgement {
    data class Correct(val target: Target, val reactionMs: Long) : Judgement
    data class Wrong(val target: Target, val played: Int) : Judgement
}

/**
 * The 识谱 drill: a queue of random targets; the first is the one to play.
 * Accuracy counts every judged key press.
 */
class SightReadingSession(
    val config: SightReadingConfig,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val pool: List<Target> = buildPool(config)
    private val _queue = ArrayDeque<Target>()
    val queue: List<Target> get() = _queue.toList()
    val current: Target get() = _queue.first()

    var correct = 0
        private set
    var wrong = 0
        private set
    var streak = 0
        private set
    var bestStreak = 0
        private set
    private var shownAt = clock()
    private val reactions = ArrayDeque<Long>()

    val accuracy: Double? get() = if (correct + wrong == 0) null else correct.toDouble() / (correct + wrong)
    val averageReactionMs: Long? get() = if (reactions.isEmpty()) null else reactions.average().toLong()

    init {
        require(pool.isNotEmpty()) { "empty pool for $config" }
        repeat(QUEUE_SIZE) { _queue.addLast(pick(_queue.lastOrNull())) }
    }

    fun onNote(midi: Int): Judgement {
        val target = current
        return if (midi == target.note.midi) {
            val reaction = clock() - shownAt
            correct++
            streak++
            bestStreak = maxOf(bestStreak, streak)
            reactions.addLast(reaction)
            if (reactions.size > 20) reactions.removeFirst()
            advance()
            Judgement.Correct(target, reaction)
        } else {
            wrong++
            streak = 0
            Judgement.Wrong(target, midi)
        }
    }

    fun skip() {
        streak = 0
        advance()
    }

    private fun advance() {
        _queue.removeFirst()
        _queue.addLast(pick(_queue.lastOrNull()))
        shownAt = clock()
    }

    private fun pick(avoid: Target?): Target {
        if (pool.size == 1) return pool[0]
        var t: Target
        do t = pool[random.nextInt(pool.size)] while (avoid != null && t.note.midi == avoid.note.midi)
        return t
    }

    companion object {
        const val QUEUE_SIZE = 4

        fun buildPool(config: SightReadingConfig): List<Target> {
            val out = mutableListOf<Target>()
            for (midi in config.lowMidi..config.highMidi) {
                val clef = when (config.clef) {
                    ClefChoice.TREBLE -> Clef.TREBLE
                    ClefChoice.BASS -> Clef.BASS
                    ClefChoice.GRAND -> StaffLayout.autoClef(midi)
                }
                if (isWhiteKey(midi)) {
                    out += Target(SpelledNote.fromMidi(midi), clef)
                } else if (config.accidentals) {
                    out += Target(SpelledNote.fromMidi(midi, preferFlat = false), clef)
                    out += Target(SpelledNote.fromMidi(midi, preferFlat = true), clef)
                }
            }
            return out
        }
    }
}
