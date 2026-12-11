package com.nimrc.piano.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * One streaming AudioTrack whose writer thread renders every sample. Metronome clicks
 * and synth notes are placed at exact frame offsets, so timing follows the audio clock
 * rather than a Handler or coroutine delay. AudioTrack.getTimestamp maps frames to
 * System.nanoTime, which is the clock MIDI events are stamped with.
 */
class AudioEngine {
    val sampleRate: Int = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48_000

    private val commands = ConcurrentLinkedQueue<(Long) -> Unit>()
    @Volatile private var thread: Thread? = null
    @Volatile private var running = false

    // Audio-thread state.
    private var framesWritten = 0L
    private val voices = ArrayList<Voice>()
    private var metro: MetroState? = null

    /** Published clock mapping: frame [first] was presented at nanoTime [second]. */
    @Volatile private var clock: Pair<Long, Long>? = null
    @Volatile private var writeMark: Pair<Long, Long> = 0L to System.nanoTime()
    @Volatile private var bufferFrames = 0
    @Volatile var metronome: MetronomeTiming? = null
        private set

    data class MetronomeTiming(
        val anchorFrame: Long,
        val anchorBeat: Long,
        val framesPerBeat: Double,
        val bpm: Double,
        val beatsPerBar: Int,
    )

    private class MetroState(
        var bpm: Double,
        var beatsPerBar: Int,
        var accent: Boolean,
        var anchorFrame: Long,
        var anchorBeat: Long,
        var framesPerBeat: Double,
        var nextBeat: Long,
        val downbeat: ((Long) -> Boolean)? = null,
    )

    private class Voice(
        val midi: Int,
        val freq: Double,
        val gain: Float,
        val start: Long,
        val click: Boolean,
        var release: Long = Long.MAX_VALUE,
        /** Who started it, so [cancel] can silence the app's own playback without touching the student's notes. */
        val tag: Int = 0,
    )

    fun start() {
        if (running) return
        running = true
        thread = Thread(::run, "audio-engine").also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
        clock = null
        metronome = null
    }

    // ---- Synth ----

    fun noteOn(midi: Int, velocity: Int = 90, delayMs: Double = 0.0) = post { now -> startVoice(midi, velocity, now + msToFrames(delayMs), 0) }

    fun noteOff(midi: Int, delayMs: Double = 0.0) = post { now -> releaseVoice(midi, now + msToFrames(delayMs), 0) }

    /** Starts a note heard at [nanos] (System.nanoTime base), or at once if that has passed. */
    fun noteOnAt(midi: Int, velocity: Int, nanos: Long, tag: Int) = post { now ->
        startVoice(midi, velocity, maxOf(now, frameAt(nanos).roundToLong()), tag)
    }

    fun noteOffAt(midi: Int, nanos: Long, tag: Int) = post { now ->
        releaseVoice(midi, maxOf(now, frameAt(nanos).roundToLong()), tag)
    }

    /** Silences every note started with [tag], including scheduled ones that have not started. */
    fun cancel(tag: Int) = post { now ->
        voices.removeAll { !it.click && it.tag == tag && it.start > now }
        voices.forEach { if (!it.click && it.tag == tag) it.release = minOf(it.release, now) }
    }

    private fun startVoice(midi: Int, velocity: Int, at: Long, tag: Int) {
        releaseVoice(midi, at, tag)
        voices += Voice(midi, midiFreq(midi), 0.28f * (velocity / 127f).coerceIn(0.05f, 1f), at, click = false, tag = tag)
        if (voices.size > MAX_VOICES) voices.removeAt(0)
    }

    private fun releaseVoice(midi: Int, at: Long, tag: Int) {
        voices.filter { !it.click && it.tag == tag && it.midi == midi && it.release == Long.MAX_VALUE && it.start <= at }
            .forEach { it.release = at }
    }

    fun allNotesOff() = post { now -> voices.forEach { if (!it.click) it.release = minOf(it.release, now) } }

    /** Plays [midis] for [durationMs]; with [stepMs] > 0 they play one after another. */
    fun play(midis: List<Int>, durationMs: Double, stepMs: Double = 0.0, velocity: Int = 90) {
        midis.forEachIndexed { i, m ->
            noteOn(m, velocity, i * stepMs)
            noteOff(m, i * stepMs + durationMs)
        }
    }

    // ---- Metronome ----

    /** [downbeat] overrides which beats are accented, for scores whose bars change length. */
    fun startMetronome(bpm: Double, beatsPerBar: Int, accent: Boolean, downbeat: ((Long) -> Boolean)? = null) = post { now ->
        val fpb = sampleRate * 60.0 / bpm
        // A short lead so the first click is not cut by the block boundary.
        val start = now + msToFrames(60.0)
        metro = MetroState(bpm, beatsPerBar, accent, start, 0, fpb, 0, downbeat)
        metronome = MetronomeTiming(start, 0, fpb, bpm, beatsPerBar)
    }

    fun updateMetronome(bpm: Double, beatsPerBar: Int, accent: Boolean) = post { _ ->
        val m = metro ?: return@post
        // Re-anchor at the next beat so the tempo changes without a jump.
        val nextFrame = beatFrame(m, m.nextBeat)
        m.anchorFrame = nextFrame
        m.anchorBeat = m.nextBeat
        m.bpm = bpm
        m.beatsPerBar = beatsPerBar
        m.accent = accent
        m.framesPerBeat = sampleRate * 60.0 / bpm
        metronome = MetronomeTiming(m.anchorFrame, m.anchorBeat, m.framesPerBeat, bpm, beatsPerBar)
    }

    fun stopMetronome() = post { _ ->
        metro = null
        metronome = null
    }

    /** Beats since the metronome started (fractional) at [nanos], as heard; null if stopped. */
    fun beatPositionAt(nanos: Long): Double? {
        val m = metronome ?: return null
        val frame = frameAt(nanos)
        return m.anchorBeat + (frame - m.anchorFrame) / m.framesPerBeat
    }

    /** When beat [beat] of the running metronome is heard (System.nanoTime base); null if stopped. */
    fun nanosAtBeat(beat: Double): Long? {
        val m = metronome ?: return null
        return nanosAtFrame(m.anchorFrame + (beat - m.anchorBeat) * m.framesPerBeat)
    }

    /** Inverse of [frameAt]. */
    fun nanosAtFrame(frame: Double): Long {
        clock?.let { (f, ts) -> return ts + ((frame - f) * 1e9 / sampleRate).roundToLong() }
        val (f, ts) = writeMark
        return ts + ((frame - f + bufferFrames) * 1e9 / sampleRate).roundToLong()
    }

    /** The output frame heard at [nanos] (System.nanoTime base). */
    fun frameAt(nanos: Long): Double {
        clock?.let { (frame, ts) -> return frame + (nanos - ts) * sampleRate / 1e9 }
        // No hardware timestamp yet: assume the buffer is full and playing out now.
        val (frame, ts) = writeMark
        return frame - bufferFrames + (nanos - ts) * sampleRate / 1e9
    }

    private fun post(cmd: (Long) -> Unit) {
        commands += cmd
    }

    private fun msToFrames(ms: Double): Long = (ms * sampleRate / 1000.0).roundToLong()

    private fun beatFrame(m: MetroState, beat: Long): Long =
        m.anchorFrame + ((beat - m.anchorBeat) * m.framesPerBeat).roundToLong()

    // ---- Audio thread ----

    private fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBytes, BLOCK * 4 * 4))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            running = false
            return
        }
        bufferFrames = track.bufferSizeInFrames
        val buf = FloatArray(BLOCK)
        val ts = AudioTimestamp()
        framesWritten = 0
        track.play()
        var blocks = 0
        try {
            while (running) {
                val blockStart = framesWritten
                while (true) commands.poll()?.invoke(blockStart) ?: break
                render(buf, blockStart)
                val n = track.write(buf, 0, BLOCK, AudioTrack.WRITE_BLOCKING)
                if (n < 0) break
                framesWritten += n
                writeMark = framesWritten to System.nanoTime()
                if (++blocks % 16 == 0 && track.getTimestamp(ts)) {
                    clock = ts.framePosition to ts.nanoTime
                }
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
            voices.clear()
            metro = null
        }
    }

    private fun render(buf: FloatArray, blockStart: Long) {
        buf.fill(0f)
        val blockEnd = blockStart + BLOCK
        metro?.let { m ->
            while (true) {
                val f = beatFrame(m, m.nextBeat)
                if (f >= blockEnd) break
                val accent = m.accent && (m.downbeat?.invoke(m.nextBeat) ?: (Math.floorMod(m.nextBeat, m.beatsPerBar.toLong()) == 0L))
                if (f >= blockStart) {
                    voices += Voice(-1, if (accent) 1760.0 else 1175.0, if (accent) 0.55f else 0.35f, f, click = true)
                }
                m.nextBeat++
            }
        }
        val sr = sampleRate.toDouble()
        val it = voices.iterator()
        while (it.hasNext()) {
            val v = it.next()
            if (v.start >= blockEnd) continue
            var done = false
            for (i in 0 until BLOCK) {
                val frame = blockStart + i
                if (frame < v.start) continue
                val t = (frame - v.start) / sr
                val s = if (v.click) clickSample(v, t) else pianoSample(v, t, frame, sr)
                if (s.isNaN()) {
                    done = true
                    break
                }
                buf[i] += s
            }
            if (done) it.remove()
        }
        for (i in buf.indices) buf[i] = buf[i].coerceIn(-1f, 1f)
    }

    // Returns NaN once the voice is silent so it can be dropped.
    private fun clickSample(v: Voice, t: Double): Float {
        if (t > 0.04) return Float.NaN
        val env = exp(-t / 0.008)
        return (v.gain * env * sin(2 * PI * v.freq * t)).toFloat()
    }

    private fun pianoSample(v: Voice, t: Double, frame: Long, sr: Double): Float {
        val attack = (t / 0.004).coerceAtMost(1.0)
        val decay = exp(-t / (1.6 - (v.midi - 21) / 88.0))
        val rel = if (frame >= v.release) exp(-(frame - v.release) / sr / 0.07) else 1.0
        val env = attack * decay * rel
        if (env < 1e-4 && t > 0.01) return Float.NaN
        val w = 2 * PI * v.freq * t
        val s = sin(w) + 0.45 * sin(2 * w) * exp(-t / 0.6) + 0.22 * sin(3 * w) * exp(-t / 0.4) + 0.1 * sin(4 * w) * exp(-t / 0.3)
        return (v.gain * env * s / 1.5).toFloat()
    }

    companion object {
        private const val BLOCK = 192
        private const val MAX_VOICES = 48

        fun midiFreq(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)
    }
}
