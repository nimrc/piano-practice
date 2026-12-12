package com.nimrc.piano.midi

import com.nimrc.piano.InputEvent

/**
 * Keys whose note-ons land within this many ms of a group's first key are one chord.
 * Hand-played block chords spread ~10–30 ms (a beginner's up to ~40); the quickest legato
 * a learner plays, sixteenths at 120 BPM, is 125 ms between onsets. 50 ms splits the two.
 */
const val CHORD_WINDOW_MS = 50L

/**
 * What was played, grouped by onset only: the last [keep] notes or chords, oldest first.
 * A key struck after the window starts a new group, even while earlier keys are held or
 * pedalled, so legato and resting fingers read as separate notes.
 */
data class Onsets(
    val groups: List<Set<Int>> = emptyList(),
    private val start: Long = 0,
    private val keep: Int = 4,
) {
    val latest: Set<Int> get() = groups.lastOrNull().orEmpty()

    fun on(e: InputEvent): Onsets {
        if (e !is InputEvent.NoteOn) return this
        val last = groups.lastOrNull()
        return if (last != null && e.timeNanos - start <= CHORD_WINDOW_MS * 1_000_000) {
            copy(groups = groups.dropLast(1) + listOf(last + e.midi))
        } else {
            copy(groups = (groups + listOf(setOf(e.midi))).takeLast(keep), start = e.timeNanos)
        }
    }
}
