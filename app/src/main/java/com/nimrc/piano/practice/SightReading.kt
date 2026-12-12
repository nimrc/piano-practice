package com.nimrc.piano.practice

import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.KeySignature
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import kotlin.random.Random

enum class ClefChoice(val zh: String) { TREBLE("高音"), BASS("低音"), GRAND("大谱表") }

enum class SightMode(val zh: String, val count: Int) {
    SINGLE("单音", 1),
    INTERVAL("双音", 2),
    TRIAD("三和弦", 3),
}

data class SightReadingConfig(
    val clef: ClefChoice = ClefChoice.TREBLE,
    val lowMidi: Int = 60, // C4
    val highMidi: Int = 81, // A5
    val accidentals: Boolean = false,
    val keySignature: KeySignature = KeySignature.C,
    val mode: SightMode = SightMode.SINGLE,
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

data class Target(val note: SpelledNote, val clef: Clef, val notes: List<SpelledNote> = listOf(note))

sealed interface Judgement {
    data class Correct(val target: Target, val reactionMs: Long) : Judgement
    data class Partial(val target: Target, val played: Set<Int>, val remaining: Set<Int>) : Judgement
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

    private val _playedInCurrent = mutableSetOf<Int>()
    val playedInCurrent: Set<Int> get() = _playedInCurrent.toSet()
    val remainingMidis: Set<Int> get() = current.notes.mapTo(mutableSetOf()) { it.midi } - _playedInCurrent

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
        val expectedMidis = target.notes.mapTo(mutableSetOf()) { it.midi }
        if (midi !in expectedMidis) {
            wrong++
            streak = 0
            return Judgement.Wrong(target, midi)
        }
        _playedInCurrent.add(midi)
        val remaining = expectedMidis - _playedInCurrent
        if (remaining.isNotEmpty()) {
            return Judgement.Partial(target, _playedInCurrent.toSet(), remaining)
        }
        val reaction = clock() - shownAt
        correct++
        streak++
        bestStreak = maxOf(bestStreak, streak)
        reactions.addLast(reaction)
        if (reactions.size > 20) reactions.removeFirst()
        advance()
        return Judgement.Correct(target, reaction)
    }

    fun skip() {
        streak = 0
        advance()
    }

    private fun advance() {
        _playedInCurrent.clear()
        _queue.removeFirst()
        _queue.addLast(pick(_queue.lastOrNull()))
        shownAt = clock()
    }

    private fun pick(avoid: Target?): Target {
        if (pool.size == 1) return pool[0]
        val avoidMidis = avoid?.notes?.mapTo(mutableSetOf()) { it.midi }
        var t: Target
        var tries = 0
        do {
            t = pool[random.nextInt(pool.size)]
            tries++
        } while (avoidMidis != null && t.notes.mapTo(mutableSetOf()) { it.midi } == avoidMidis && tries < 32)
        return t
    }

    companion object {
        const val QUEUE_SIZE = 4

        private fun clefFor(choice: ClefChoice, midi: Int): Clef = when (choice) {
            ClefChoice.TREBLE -> Clef.TREBLE
            ClefChoice.BASS -> Clef.BASS
            ClefChoice.GRAND -> StaffLayout.autoClef(midi)
        }

        private fun singlePool(config: SightReadingConfig): List<Target> {
            val out = mutableListOf<Target>()
            if (config.keySignature == KeySignature.C) {
                for (midi in config.lowMidi..config.highMidi) {
                    val clef = clefFor(config.clef, midi)
                    if (isWhiteKey(midi)) {
                        out += Target(SpelledNote.fromMidi(midi), clef)
                    } else if (config.accidentals) {
                        out += Target(SpelledNote.fromMidi(midi, preferFlat = false), clef)
                        out += Target(SpelledNote.fromMidi(midi, preferFlat = true), clef)
                    }
                }
                return out
            }
            val diatonic = config.keySignature.diatonicPitchClasses()
            for (midi in config.lowMidi..config.highMidi) {
                val clef = clefFor(config.clef, midi)
                val pc = Math.floorMod(midi, 12)
                if (pc in diatonic || config.accidentals) {
                    out += Target(config.keySignature.spell(midi), clef)
                }
            }
            return out
        }

        fun buildPool(config: SightReadingConfig): List<Target> {
            if (config.mode == SightMode.SINGLE) return singlePool(config)

            val diatonic = config.keySignature.diatonicPitchClasses()
            val byClef = linkedMapOf<Clef, MutableList<SpelledNote>>()
            for (midi in config.lowMidi..config.highMidi) {
                if (Math.floorMod(midi, 12) !in diatonic) continue
                val clef = clefFor(config.clef, midi)
                byClef.getOrPut(clef) { mutableListOf() } += config.keySignature.spell(midi)
            }

            val out = mutableListOf<Target>()
            for ((clef, notes) in byClef) {
                when (config.mode) {
                    SightMode.INTERVAL -> {
                        for (i in notes.indices) {
                            for (d in 1..5) {
                                if (i + d < notes.size) {
                                    out += Target(notes[i], clef, listOf(notes[i], notes[i + d]))
                                }
                            }
                        }
                    }
                    SightMode.TRIAD -> {
                        for (i in 0..notes.size - 5) {
                            out += Target(notes[i], clef, listOf(notes[i], notes[i + 2], notes[i + 4]))
                        }
                    }
                    SightMode.SINGLE -> Unit
                }
            }
            return out.ifEmpty { singlePool(config) }
        }
    }
}
