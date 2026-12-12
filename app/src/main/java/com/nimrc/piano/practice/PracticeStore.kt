package com.nimrc.piano.practice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One scored pass of a piece. [percent] is the tempo in percent of the target, rounded down; [loop] the measures, null for the whole piece. */
data class Attempt(
    val at: Long,
    val tempoMode: Boolean,
    val hands: HandSelection,
    val loop: IntRange?,
    val percent: Int,
    val bpm: Int,
    val result: PassResult,
    val recording: List<RecEvent>? = null,
)

/**
 * Everything saved for one piece. [tempoPercent] is the chosen tempo in exact percent of the
 * marked tempo (so any bpm round-trips), null until the piece is first practised.
 */
data class PieceRecord(val tempoPercent: Double? = null, val attempts: List<Attempt> = emptyList())

/** Course state: [learnedThrough] marks every entry up to that index (inclusive) as passed. */
data class CourseState(val learnedThrough: Int = -1, val lastOpened: String? = null)

/**
 * Per-piece practice records as one JSON file per piece under [dir]. Keys look like
 * `builtin:twinkle.musicxml`, `beyer:beyer-001`, `file:foo.mxl`. Only the newest
 * [KEEP_RECORDINGS] attempts keep their recording.
 */
class PracticeStore(private val dir: File) {
    private val cache = HashMap<String, PieceRecord>()
    private val _version = MutableStateFlow(0)
    /** Bumped on every write so screens can re-read. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    fun piece(key: String): PieceRecord = cache.getOrPut(key) {
        val f = file(key)
        if (!f.exists()) PieceRecord() else runCatching { decodePiece(JSONObject(f.readText())) }.getOrDefault(PieceRecord())
    }

    @Synchronized
    fun addAttempt(key: String, attempt: Attempt): PieceRecord {
        val all = (piece(key).attempts + attempt).takeLast(MAX_ATTEMPTS)
        val trimmed = all.mapIndexed { i, a -> if (i < all.size - KEEP_RECORDINGS) a.copy(recording = null) else a }
        return put(key, piece(key).copy(attempts = trimmed))
    }

    @Synchronized
    fun setTempoPercent(key: String, percent: Double): PieceRecord = put(key, piece(key).copy(tempoPercent = percent))

    @Synchronized
    fun course(name: String): CourseState {
        val f = File(dir, "course-$name.json")
        if (!f.exists()) return CourseState()
        return runCatching {
            val o = JSONObject(f.readText())
            CourseState(o.optInt("learnedThrough", -1), o.optString("lastOpened").ifEmpty { null })
        }.getOrDefault(CourseState())
    }

    @Synchronized
    fun saveCourse(name: String, state: CourseState) {
        dir.mkdirs()
        val o = JSONObject().put("learnedThrough", state.learnedThrough)
        state.lastOpened?.let { o.put("lastOpened", it) }
        File(dir, "course-$name.json").writeText(o.toString())
        _version.value++
    }

    private fun put(key: String, record: PieceRecord): PieceRecord {
        cache[key] = record
        dir.mkdirs()
        file(key).writeText(encodePiece(record).toString())
        _version.value++
        return record
    }

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")

    companion object {
        const val MAX_ATTEMPTS = 200
        const val KEEP_RECORDINGS = 10

        fun encodePiece(r: PieceRecord): JSONObject = JSONObject().apply {
            r.tempoPercent?.let { put("tempoPercent", it) }
            put("attempts", JSONArray(r.attempts.map(::encodeAttempt)))
        }

        fun decodePiece(o: JSONObject): PieceRecord {
            val arr = o.optJSONArray("attempts") ?: JSONArray()
            return PieceRecord(
                tempoPercent = if (o.has("tempoPercent")) o.getDouble("tempoPercent") else null,
                attempts = (0 until arr.length()).mapNotNull { runCatching { decodeAttempt(arr.getJSONObject(it)) }.getOrNull() },
            )
        }

        private fun encodeAttempt(a: Attempt) = JSONObject().apply {
            put("at", a.at)
            put("mode", if (a.tempoMode) "tempo" else "wait")
            put("hands", a.hands.name)
            a.loop?.let { put("loop", JSONArray(listOf(it.first, it.last))) }
            put("percent", a.percent)
            put("bpm", a.bpm)
            val r = a.result
            put("expected", r.expected)
            put("hits", r.hits)
            put("misses", r.misses)
            put("wrongs", r.wrongs)
            put("pitch", r.pitch)
            r.rhythm?.let { put("rhythm", it) }
            r.meanAbsDeviationMs?.let { put("meanDevMs", it) }
            put("measureErrors", JSONArray(r.measureErrors))
            a.recording?.let { rec -> put("recording", JSONArray(rec.map(::encodeEvent))) }
        }

        private fun decodeAttempt(o: JSONObject): Attempt {
            val loop = o.optJSONArray("loop")?.let { it.getInt(0)..it.getInt(1) }
            val errs = o.getJSONArray("measureErrors")
            val rec = o.optJSONArray("recording")
            return Attempt(
                at = o.getLong("at"),
                tempoMode = o.getString("mode") == "tempo",
                hands = HandSelection.valueOf(o.getString("hands")),
                loop = loop,
                percent = o.getInt("percent"),
                bpm = o.getInt("bpm"),
                result = PassResult(
                    expected = o.getInt("expected"),
                    hits = o.getInt("hits"),
                    misses = o.getInt("misses"),
                    wrongs = o.getInt("wrongs"),
                    pitch = o.getInt("pitch"),
                    rhythm = if (o.has("rhythm")) o.getInt("rhythm") else null,
                    meanAbsDeviationMs = if (o.has("meanDevMs")) o.getInt("meanDevMs") else null,
                    measureErrors = (0 until errs.length()).map { errs.getInt(it) },
                ),
                recording = rec?.let { r -> (0 until r.length()).map { decodeEvent(r.getJSONArray(it)) } },
            )
        }

        // Compact: [t, "n", midi, velocity, channel] / [t, "f", midi, channel] / [t, "c", step].
        private fun encodeEvent(e: RecEvent): JSONArray = when (e) {
            is RecEvent.On -> JSONArray(listOf(e.timeMs, "n", e.midi, e.velocity, e.channel.ordinal))
            is RecEvent.Off -> JSONArray(listOf(e.timeMs, "f", e.midi, e.channel.ordinal))
            is RecEvent.Cursor -> JSONArray(listOf(e.timeMs, "c", e.step))
        }

        private fun decodeEvent(a: JSONArray): RecEvent {
            val t = a.getLong(0)
            return when (a.getString(1)) {
                "n" -> RecEvent.On(t, a.getInt(2), a.getInt(3), Channel.entries[a.getInt(4)])
                "f" -> RecEvent.Off(t, a.getInt(2), Channel.entries[a.getInt(3)])
                else -> RecEvent.Cursor(t, a.getInt(2))
            }
        }
    }
}
