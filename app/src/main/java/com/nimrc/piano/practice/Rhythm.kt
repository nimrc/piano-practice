package com.nimrc.piano.practice

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

data class RhythmHit(val beat: Long, val deviationMs: Double) {
    val verdict: String
        get() = when {
            abs(deviationMs) <= Rhythm.ON_TIME_MS -> "准"
            deviationMs < 0 -> "快 ${abs(deviationMs).roundToInt()} ms"
            else -> "慢 ${deviationMs.roundToInt()} ms"
        }
}

object Rhythm {
    const val ON_TIME_MS = 25.0

    /**
     * Deviation of a key press from the nearest grid point. [beatPosition] is the press time
     * in beats since the metronome started (fractional); [subdivision] splits each beat
     * (2 = eighths when the beat is a quarter). Negative means early (快), positive late (慢).
     */
    fun deviation(beatPosition: Double, beatMs: Double, subdivision: Int = 1): RhythmHit {
        val grid = beatPosition * subdivision
        val nearest = floor(grid + 0.5)
        val devMs = (grid - nearest) / subdivision * beatMs
        return RhythmHit(nearest.toLong(), devMs)
    }

    fun beatMs(bpm: Double): Double = 60_000.0 / bpm
}

/** Tap tempo: the average of the last few intervals; a pause longer than [resetMs] starts over. */
class TapTempo(private val resetMs: Long = 2000, private val window: Int = 4) {
    private val taps = ArrayDeque<Long>()

    /** Returns the new BPM once there are two taps. */
    fun tap(nowMs: Long): Int? {
        if (taps.isNotEmpty() && nowMs - taps.last() > resetMs) taps.clear()
        taps.addLast(nowMs)
        while (taps.size > window + 1) taps.removeFirst()
        if (taps.size < 2) return null
        val avg = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
        return (60_000.0 / avg).roundToInt().coerceIn(MIN_BPM, MAX_BPM)
    }

    companion object {
        const val MIN_BPM = 30
        const val MAX_BPM = 240
    }
}
