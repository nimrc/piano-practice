package com.nimrc.piano.practice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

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

/** Aggregate practice metrics across all pieces. */
data class PracticeStats(
    val todayAttempts: Int,
    val todayMinutes: Int,
    val streakDays: Int,
    val totalDays: Int,
    val totalHits: Int,
)

/** One user-imported MusicXML score stored under `imports/`. */
data class ImportedScore(
    val key: String,
    val name: String,
    val addedAt: Long,
    val quarterBpm: Int? = null,
)

/**
 * Per-piece practice records as one JSON file per piece under [dir]. Keys look like
 * `builtin:twinkle.musicxml`, `beyer:beyer-001`, `import:a1b2c3d4e5f6`. Only the newest
 * [KEEP_RECORDINGS] attempts keep their recording. In-memory caches and [version] update
 * synchronously while disk writes run atomically on a single-threaded daemon writer.
 */
class PracticeStore(private val dir: File) {
    private val cache = HashMap<String, PieceRecord>()
    private val courseCache = HashMap<String, CourseState>()
    private var importsCache: MutableList<ImportedScore>? = null
    private val pendingXml = ConcurrentHashMap<String, String>()
    private var sessionLoaded = false
    private var _lastOpenedPieceKey: String? = null

    private val writer: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "practice-store-writer").apply { isDaemon = true }
    }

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
    fun course(name: String): CourseState = courseCache.getOrPut(name) {
        val f = File(dir, "course-$name.json")
        if (!f.exists()) CourseState() else runCatching {
            val o = JSONObject(f.readText())
            CourseState(o.optInt("learnedThrough", -1), o.optString("lastOpened").ifEmpty { null })
        }.getOrDefault(CourseState())
    }

    @Synchronized
    fun saveCourse(name: String, state: CourseState) {
        courseCache[name] = state
        val o = JSONObject().put("learnedThrough", state.learnedThrough)
        state.lastOpened?.let { o.put("lastOpened", it) }
        val payload = o.toString()
        val target = File(dir, "course-$name.json")
        writer.submit { writeAtomic(target, payload) }
        _version.value++
    }

    /** Blocks until all queued disk writes have completed. */
    fun flush() {
        writer.submit {}.get()
    }

    /** Computes global practice stats across all cached and stored piece records. */
    @Synchronized
    fun stats(nowMillis: Long = System.currentTimeMillis()): PracticeStats {
        val byFile = HashMap<String, PieceRecord>()
        for ((key, record) in cache) {
            byFile[file(key).name] = record
        }
        dir.listFiles()?.forEach { f ->
            val name = f.name
            if (!f.isFile || !name.endsWith(".json")) return@forEach
            if (name.startsWith("course-") || name == IMPORTS_FILE || name == SESSION_FILE) return@forEach
            if (name in byFile) return@forEach
            runCatching { decodePiece(JSONObject(f.readText())) }.getOrNull()?.let { byFile[name] = it }
        }

        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        var todayAttempts = 0
        var todayDurationMs = 0L
        var totalHits = 0
        val activeDays = HashSet<LocalDate>()

        for (record in byFile.values) {
            for (attempt in record.attempts) {
                totalHits += attempt.result.hits
                val day = Instant.ofEpochMilli(attempt.at).atZone(zone).toLocalDate()
                activeDays += day
                if (day == today) {
                    todayAttempts++
                    val durationMs = attempt.recording?.lastOrNull()?.timeMs?.takeIf { it > 0L }
                        ?: maxOf(15_000L, attempt.result.expected * 1000L)
                    todayDurationMs += durationMs
                }
            }
        }

        val todayMinutes = if (todayAttempts == 0) 0 else ((todayDurationMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        val startDay = when {
            today in activeDays -> today
            today.minusDays(1) in activeDays -> today.minusDays(1)
            else -> null
        }
        var streakDays = 0
        var cursor = startDay
        while (cursor != null && cursor in activeDays) {
            streakDays++
            cursor = cursor.minusDays(1)
        }

        return PracticeStats(
            todayAttempts = todayAttempts,
            todayMinutes = todayMinutes,
            streakDays = streakDays,
            totalDays = activeDays.size,
            totalHits = totalHits,
        )
    }

    // ---- Imported MusicXML library ----

    @Synchronized
    fun importScore(name: String, xml: String, quarterBpm: Int? = null): ImportedScore {
        val hash = sha256Hex(xml).take(12)
        val key = "$IMPORT_PREFIX$hash"
        val entry = ImportedScore(key = key, name = name, addedAt = System.currentTimeMillis(), quarterBpm = quarterBpm)
        val list = loadImportsLocked()
        list.removeAll { it.key == key }
        list.add(0, entry)
        pendingXml[key] = xml
        val xmlTarget = File(File(dir, IMPORTS_DIR), "$hash.musicxml")
        val indexPayload = encodeImports(list)
        val indexTarget = File(dir, IMPORTS_FILE)
        writer.submit {
            writeAtomic(xmlTarget, xml)
            pendingXml.remove(key, xml)
            writeAtomic(indexTarget, indexPayload)
        }
        _version.value++
        return entry
    }

    @Synchronized
    fun loadImportedXml(key: String): String? {
        if (loadImportsLocked().none { it.key == key }) return null
        pendingXml[key]?.let { return it }
        val target = importXmlFile(key) ?: return null
        return if (target.isFile) runCatching { target.readText() }.getOrNull() else null
    }

    @Synchronized
    fun listImports(): List<ImportedScore> = loadImportsLocked().sortedByDescending { it.addedAt }

    @Synchronized
    fun renameImport(key: String, newName: String) {
        val list = loadImportsLocked()
        val idx = list.indexOfFirst { it.key == key }
        if (idx < 0) return
        list[idx] = list[idx].copy(name = newName)
        val payload = encodeImports(list)
        val target = File(dir, IMPORTS_FILE)
        writer.submit { writeAtomic(target, payload) }
        _version.value++
    }

    @Synchronized
    fun deleteImport(key: String) {
        val list = loadImportsLocked()
        if (!list.removeAll { it.key == key }) return
        pendingXml.remove(key)
        val xmlTarget = importXmlFile(key)
        val payload = encodeImports(list)
        val indexTarget = File(dir, IMPORTS_FILE)
        writer.submit {
            xmlTarget?.let { runCatching { it.delete() } }
            writeAtomic(indexTarget, payload)
        }
        _version.value++
    }

    // ---- Session state ----

    var lastOpenedPieceKey: String?
        @Synchronized
        get() {
            if (!sessionLoaded) {
                val f = File(dir, SESSION_FILE)
                _lastOpenedPieceKey = if (!f.exists()) null else runCatching {
                    JSONObject(f.readText()).optString("lastOpenedPieceKey").ifEmpty { null }
                }.getOrNull()
                sessionLoaded = true
            }
            return _lastOpenedPieceKey
        }
        @Synchronized
        set(value) {
            _lastOpenedPieceKey = value
            sessionLoaded = true
            val payload = JSONObject().apply { value?.let { put("lastOpenedPieceKey", it) } }.toString()
            val target = File(dir, SESSION_FILE)
            writer.submit { writeAtomic(target, payload) }
            _version.value++
        }

    // ---- Internals ----

    private fun put(key: String, record: PieceRecord): PieceRecord {
        cache[key] = record
        val payload = encodePiece(record).toString()
        val target = file(key)
        writer.submit { writeAtomic(target, payload) }
        _version.value++
        return record
    }

    private fun loadImportsLocked(): MutableList<ImportedScore> {
        importsCache?.let { return it }
        val f = File(dir, IMPORTS_FILE)
        val loaded = if (!f.exists()) mutableListOf() else runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { i ->
                runCatching {
                    val o = arr.getJSONObject(i)
                    ImportedScore(
                        key = o.getString("key"),
                        name = o.getString("name"),
                        addedAt = o.getLong("addedAt"),
                        quarterBpm = if (o.has("quarterBpm") && !o.isNull("quarterBpm")) o.getInt("quarterBpm") else null,
                    )
                }.getOrNull()
            }.toMutableList()
        }.getOrDefault(mutableListOf())
        importsCache = loaded
        return loaded
    }

    private fun encodeImports(list: List<ImportedScore>): String = JSONArray(
        list.map { s ->
            JSONObject().apply {
                put("key", s.key)
                put("name", s.name)
                put("addedAt", s.addedAt)
                s.quarterBpm?.let { put("quarterBpm", it) }
            }
        },
    ).toString()

    private fun importXmlFile(key: String): File? {
        if (!key.startsWith(IMPORT_PREFIX)) return null
        val id = key.removePrefix(IMPORT_PREFIX)
        if (!SAFE_HASH.matches(id)) return null
        return File(File(dir, IMPORTS_DIR), "$id.musicxml")
    }

    private fun writeAtomic(target: File, content: String) {
        val parent = target.parentFile ?: dir
        parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        try {
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
        } catch (_: Exception) {
            runCatching { target.writeText(content) }
            runCatching { tmp.delete() }
        }
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")

    companion object {
        const val MAX_ATTEMPTS = 200
        const val KEEP_RECORDINGS = 10
        private const val IMPORT_PREFIX = "import:"
        private const val IMPORTS_DIR = "imports"
        private const val IMPORTS_FILE = "imports.json"
        private const val SESSION_FILE = "session.json"
        private val SAFE_HASH = Regex("^[A-Za-z0-9_-]+$")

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
