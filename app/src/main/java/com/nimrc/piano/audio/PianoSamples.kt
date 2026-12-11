package com.nimrc.piano.audio

import android.content.res.AssetManager
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONObject
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * A multisampled piano from `assets/piano` (written by `tools/piano/sf2_to_samples.py`):
 * velocity layers of mono recordings, one every two or three semitones, decoded once into
 * 16-bit PCM. The notes in between are the nearest recording played faster or slower.
 */
class PianoSamples(val layers: List<Layer>, val gain: Float) {
    class Zone(val root: Int, val cents: Int, val lo: Int, val hi: Int, val pcm: ShortArray, val rate: Int)

    /** [velocity] is the layer's centre on 0..1, the point the crossfade treats it as recorded at. */
    class Layer(val velocity: Float, val zones: List<Zone>)

    /** One recording to play for a note: advance [step] source frames per output frame, scaled by [gain]. */
    class Part(val zone: Zone, val step: Double, val gain: Float)

    /** What to play for [midi] at [velocity] (0..1): the nearest layer, or an equal-power crossfade of the two around it. */
    fun pick(midi: Int, velocity: Float, outRate: Int): List<Part> {
        if (layers.isEmpty()) return emptyList()
        val lo = layers.lastOrNull { it.velocity <= velocity } ?: layers.first()
        val hi = layers.firstOrNull { it.velocity >= velocity } ?: layers.last()
        val pairs = if (lo === hi) {
            listOf(lo to 1f)
        } else {
            val u = (velocity - lo.velocity) / (hi.velocity - lo.velocity)
            listOf(lo to cos(u * PI / 2).toFloat(), hi to sin(u * PI / 2).toFloat())
        }
        return pairs.filter { it.second > 0.02f }.mapNotNull { (layer, w) ->
            val z = layer.zones.firstOrNull { midi in it.lo..it.hi } ?: layer.zones.minByOrNull { abs(it.root - midi) } ?: return@mapNotNull null
            val step = 2.0.pow((midi - z.root - z.cents / 100.0) / 12.0) * z.rate / outRate
            Part(z, step, w)
        }
    }

    companion object {
        const val DIR = "piano"

        /** Parses `manifest.json`; [load] returns a sample file's PCM and sample rate. */
        fun parse(manifest: String, load: (String) -> Pair<ShortArray, Int>): PianoSamples {
            val m = JSONObject(manifest)
            val ls = m.getJSONArray("layers")
            val layers = (0 until ls.length()).map { i ->
                val l = ls.getJSONObject(i)
                val ss = l.getJSONArray("samples")
                val zones = (0 until ss.length()).map { j ->
                    val s = ss.getJSONObject(j)
                    val keys = s.getJSONArray("keys")
                    val (pcm, rate) = load(s.getString("file"))
                    Zone(s.getInt("root"), s.optInt("cents"), keys.getInt(0), keys.getInt(1), pcm, rate)
                }
                Layer(l.getDouble("centre").toFloat(), zones)
            }.sortedBy { it.velocity }
            return PianoSamples(layers, m.optDouble("gain", 1.0).toFloat())
        }

        /** Decodes every file on a few threads: one at a time takes seconds, mostly codec setup. */
        fun load(assets: AssetManager): PianoSamples {
            val manifest = assets.open("$DIR/manifest.json").bufferedReader().use { it.readText() }
            val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
            try {
                val decoded = HashMap<String, Future<Pair<ShortArray, Int>>>()
                parse(manifest) { file ->
                    decoded[file] = pool.submit<Pair<ShortArray, Int>> { decode(assets.open("$DIR/$file").use { it.readBytes() }) }
                    EMPTY
                }
                return parse(manifest) { decoded.getValue(it).get() }
            } finally {
                pool.shutdownNow()
            }
        }

        private val EMPTY = ShortArray(0) to 1

        /** Decodes a compressed mono audio file (Ogg Vorbis here) to 16-bit PCM. */
        private fun decode(bytes: ByteArray): Pair<ShortArray, Int> {
            val ex = MediaExtractor()
            ex.setDataSource(ByteSource(bytes))
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            val format = ex.getTrackFormat(track)
            ex.selectTrack(track)
            val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            require(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1) { "piano samples must be mono" }
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            var out = ShortArray(rate * 4)
            var n = 0
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                while (true) {
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val size = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o >= 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        buf.limit(info.offset + info.size).position(info.offset)
                        val count = info.size / 2
                        if (n + count > out.size) out = out.copyOf(maxOf(out.size * 2, n + count))
                        buf.slice().order(ByteOrder.nativeOrder()).asShortBuffer().get(out, n, count)
                        n += count
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally {
                codec.release()
                ex.release()
            }
            return out.copyOf(n) to rate
        }
    }

    private class ByteSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val len = minOf(size, bytes.size - position.toInt())
            System.arraycopy(bytes, position.toInt(), buffer, offset, len)
            return len
        }

        override fun getSize(): Long = bytes.size.toLong()

        override fun close() {}
    }
}
