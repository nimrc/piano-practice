package com.nimrc.piano.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

/**
 * One streaming AudioTrack whose writer thread renders every sample. Metronome clicks
 * and piano notes are placed at exact frame offsets, so timing follows the audio clock
 * rather than a Handler or coroutine delay. AudioTrack.getTimestamp maps frames to
 * System.nanoTime, which is the clock MIDI events are stamped with.
 *
 * Notes play [samples] once they are loaded (the playback follows mechanical-pianist's:
 * velocity layers crossfaded, brightness from velocity, dampers that let the bass ring a
 * little longer, undamped top octaves); until then, or if loading fails, a small additive synth.
 */
class AudioEngine {
    val sampleRate: Int = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48_000

    private val commands = ConcurrentLinkedQueue<(Long) -> Unit>()
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val wakeLock = Object()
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

    /** The sampled piano; null while loading, and if it cannot be loaded. */
    @Volatile var samples: PianoSamples? = null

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
        /** Recordings to play; null for the synth and clicks. */
        val parts: Array<SamplePart>? = null,
        /** Coefficient of the two one-pole lowpasses that make soft notes darker. */
        val lowpass: Float = 1f,
        /** Seconds the sound takes to fall by 1/e once released, after [releaseHold] frames. */
        var releaseTau: Double = SYNTH_RELEASE,
        var releaseHold: Long = 0,
    ) {
        var lp1 = 0f
        var lp2 = 0f
    }

    private class SamplePart(val pcm: ShortArray, val step: Double, val gain: Float) {
        var pos = 0.0
    }

    fun start() {
        if (running) return
        running = true
        thread = Thread(::run, "audio-engine").also { it.start() }
    }

    fun stop() {
        running = false
        synchronized(wakeLock) { wakeLock.notifyAll() }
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
        voices.forEach { if (!it.click && it.tag == tag) silence(it, now) }
    }

    private fun startVoice(midi: Int, velocity: Int, at: Long, tag: Int) {
        releaseVoice(midi, at, tag)
        val s = samples
        voices += if (s != null) {
            sampledVoice(s, midi, velocity, at, tag)
        } else {
            Voice(midi, midiFreq(midi), 0.28f * (velocity / 127f).coerceIn(0.05f, 1f), at, click = false, tag = tag)
        }
        if (voices.size > MAX_VOICES) voices.removeAt(0)
    }

    private fun sampledVoice(s: PianoSamples, midi: Int, velocity: Int, at: Long, tag: Int): Voice {
        val vel = (velocity / 127f).coerceIn(0f, 1f)
        val loud = 0.12f + 0.88f * vel.pow(1.6f)
        val parts = s.pick(midi, vel, sampleRate).map { SamplePart(it.zone.pcm, it.step, it.gain) }.toTypedArray()
        val cutoff = 1400.0 + 15000.0 * vel.toDouble().pow(1.7)
        val damped = midi < UNDAMPED_FROM
        return Voice(
            midi, 0.0, loud * 0.9f * s.gain * SAMPLE_LEVEL, at, click = false, tag = tag,
            parts = parts,
            lowpass = (1 - exp(-2 * PI * cutoff / sampleRate)).toFloat(),
            // The dampers fall back on the strings: low strings ring on a little longer.
            releaseTau = if (damped) 0.06 + 0.22 * maxOf(0.0, (72 - midi) / 51.0) else 0.8,
            releaseHold = if (damped) 0 else msToFrames(1500.0),
        )
    }

    /** Stops a note quickly, undamped or not: the app's playback was stopped, not a key let go. */
    private fun silence(v: Voice, now: Long) {
        v.release = minOf(v.release, now)
        v.releaseHold = 0
        v.releaseTau = minOf(v.releaseTau, SYNTH_RELEASE)
    }

    private fun releaseVoice(midi: Int, at: Long, tag: Int) {
        voices.filter { !it.click && it.tag == tag && it.midi == midi && it.release == Long.MAX_VALUE && it.start <= at }
            .forEach { it.release = at }
    }

    fun allNotesOff() = post { now -> voices.forEach { if (!it.click) silence(it, now) } }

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
        synchronized(wakeLock) { wakeLock.notifyAll() }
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
        val idleBlocksLimit = (sampleRate * 2) / BLOCK
        var idleBlocks = 0
        track.play()
        writeMark = framesWritten to System.nanoTime()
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
                if (voices.isEmpty() && metro == null && commands.isEmpty()) {
                    if (++idleBlocks >= idleBlocksLimit) {
                        track.pause()
                        synchronized(wakeLock) {
                            while (running && commands.isEmpty()) wakeLock.wait()
                        }
                        if (!running) break
                        track.play()
                        writeMark = framesWritten to System.nanoTime()
                        clock = null
                        idleBlocks = 0
                        blocks = 0
                    }
                } else {
                    idleBlocks = 0
                }
            }
        } catch (_: InterruptedException) {
            // Stop requested while suspended.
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
                val s = when {
                    v.click -> clickSample(v, t)
                    v.parts != null -> sampledSample(v, v.parts, frame, sr)
                    else -> pianoSample(v, t, frame, sr)
                }
                if (s.isNaN()) {
                    done = true
                    break
                }
                buf[i] += s
            }
            if (done) it.remove()
        }
        for (i in buf.indices) buf[i] = softClip(buf[i])
    }

    // Linear up to the knee, then bends smoothly toward ±1, so a loud chord flattens instead of crackling.
    private fun softClip(x: Float): Float {
        val a = abs(x)
        if (a <= KNEE) return x
        return sign(x) * (KNEE + (1 - KNEE) * tanh((a - KNEE) / (1 - KNEE)))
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
        val rel = if (frame >= v.release) exp(-(frame - v.release) / sr / v.releaseTau) else 1.0
        val env = attack * decay * rel
        if (env < 1e-4 && t > 0.01) return Float.NaN
        val w = 2 * PI * v.freq * t
        val s = sin(w) + 0.45 * sin(2 * w) * exp(-t / 0.6) + 0.22 * sin(3 * w) * exp(-t / 0.4) + 0.1 * sin(4 * w) * exp(-t / 0.3)
        return (v.gain * env * s / 1.5).toFloat()
    }

    private fun sampledSample(v: Voice, parts: Array<SamplePart>, frame: Long, sr: Double): Float {
        // frame - release cannot overflow: release is Long.MAX_VALUE until set, and frame >= 0.
        val since = frame - v.release
        val rel = if (since >= v.releaseHold) exp(-(since - v.releaseHold) / sr / v.releaseTau) else 1.0
        if (rel < 1e-4) return Float.NaN
        var x = 0f
        var playing = false
        for (p in parts) {
            val i = p.pos.toInt()
            if (i + 1 >= p.pcm.size) continue
            val a = p.pcm[i].toFloat()
            x += p.gain * (a + (p.pos - i).toFloat() * (p.pcm[i + 1] - a))
            p.pos += p.step
            playing = true
        }
        if (!playing) return Float.NaN
        v.lp1 += v.lowpass * (x - v.lp1)
        v.lp2 += v.lowpass * (v.lp1 - v.lp2)
        return (v.gain * rel * v.lp2 / 32768f).toFloat()
    }

    companion object {
        private const val BLOCK = 192
        private const val MAX_VOICES = 48
        private const val SYNTH_RELEASE = 0.07
        private const val UNDAMPED_FROM = 89 // F6 and above have no dampers
        private const val SAMPLE_LEVEL = 0.8f
        private const val KNEE = 0.7f

        fun midiFreq(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)
    }
}
