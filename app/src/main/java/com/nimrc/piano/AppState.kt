package com.nimrc.piano

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nimrc.piano.audio.AudioEngine
import com.nimrc.piano.audio.PianoSamples
import com.nimrc.piano.audio.Player
import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseEntry
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.course.CoursePacks
import com.nimrc.piano.course.PassCriteria
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.Ladder
import com.nimrc.piano.practice.Mix
import com.nimrc.piano.practice.PracticeStore
import com.nimrc.piano.practice.TimingTolerance
import com.nimrc.piano.score.LoadedScore
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.ScoreWeb
import com.nimrc.piano.ui.isChineseLocale
import com.nimrc.piano.ui.localizedLabel
import com.nimrc.piano.update.UpdateChecker
import java.io.File
import kotlin.concurrent.thread
import com.nimrc.piano.midi.BleMidiScanner
import com.nimrc.piano.midi.CC_SUSTAIN
import com.nimrc.piano.midi.HeldNotes
import com.nimrc.piano.midi.MidiController
import com.nimrc.piano.midi.MidiMessage
import com.nimrc.piano.midi.MidiParser
import com.nimrc.piano.music.NoteNaming
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class Source { MIDI, SCREEN }

sealed interface InputEvent {
    val timeNanos: Long

    data class NoteOn(val midi: Int, val velocity: Int, override val timeNanos: Long, val source: Source) : InputEvent
    data class NoteOff(val midi: Int, override val timeNanos: Long, val source: Source) : InputEvent
    data class Pedal(val down: Boolean, override val timeNanos: Long) : InputEvent
}

/** Dark is the main look (Slate); light is the cool stone variant. */
enum class Appearance(val zh: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

/**
 * Where the demo's robot-hands window sits over the score: [x] and [y] across the free space
 * (0 = left / top, 1 = right / bottom); [dock] -1 or 1 when it is tucked into the left or right edge.
 */
data class HandsPlace(val x: Float = 1f, val y: Float = 1f, val dock: Int = 0)

data class Settings(
    val naming: NoteNaming = NoteNaming.LETTER,
    val appearance: Appearance = Appearance.DARK,
    val preferFlat: Boolean = false,
    /** Play MIDI input through the app's synth, for keyboards without speakers. */
    val monitorInput: Boolean = false,
    val showLandmarks: Boolean = true,
    /** 渐进提速 on/off and its steps. */
    val autoSpeedUp: Boolean = true,
    val ladder: Ladder = Ladder(),
    /** Volumes 0–100 for the hand the student is not practising and for the teacher part. */
    val otherHandVolume: Int = 80,
    val otherHandMuted: Boolean = false,
    val teacherVolume: Int = 70,
    val teacherSound: Boolean = false,
    val teacherShown: Boolean = false,
    /** The robot hands in a corner of 跟弹 during the demo. */
    val showHands: Boolean = true,
    val handsPlace: HandsPlace = HandsPlace(),
    val pass: PassCriteria = PassCriteria(),
    val scoreZoom: Int = 100,
    val timingTolerance: TimingTolerance = TimingTolerance.STANDARD,
    val checkDuration: Boolean = true,
) {
    val mix: Mix
        get() = Mix(
            student = 1f,
            otherHand = if (otherHandMuted) 0f else otherHandVolume / 100f,
            teacher = if (teacherSound) teacherVolume / 100f else 0f,
        )

    companion object {
        /**
         * The line under 谱面大小 when the score page draws smaller than [asked] because a whole
         * system of the piece would not fit this screen at that size; null when it draws at [asked].
         */
        fun zoomNote(asked: Int, shown: Int?): String? {
            if (shown == null || shown >= asked) return null
            return "屏幕放不下 ${asked}% 的一整行谱，已自动缩小到 ${shown}%"
        }
    }
}

/** Preference keys and defaults. Old teacher/duration keys are ignored so existing installs get the new defaults. */
object SettingsPrefs {
    fun load(
        string: (String) -> String?,
        bool: (String, Boolean) -> Boolean,
        int: (String, Int) -> Int,
        float: (String, Float) -> Float,
        has: (String) -> Boolean,
    ): Settings {
        val d = Settings()
        fun b(k: String, v: Boolean) = if (has(k)) bool(k, v) else v
        fun i(k: String, v: Int) = if (has(k)) int(k, v) else v
        fun f(k: String, v: Float) = if (has(k)) float(k, v) else v
        return Settings(
            naming = runCatching { NoteNaming.valueOf(string("naming")!!) }.getOrDefault(NoteNaming.LETTER),
            appearance = runCatching { Appearance.valueOf(string("appearance")!!) }.getOrDefault(d.appearance),
            preferFlat = b("preferFlat", d.preferFlat),
            monitorInput = b("monitorInput", d.monitorInput),
            showLandmarks = b("showLandmarks", d.showLandmarks),
            autoSpeedUp = b("autoSpeedUp", d.autoSpeedUp),
            ladder = Ladder(
                startBpm = i("ladderStartBpm", d.ladder.startBpm),
                passScore = i("ladderPassScore", d.ladder.passScore),
            ),
            otherHandVolume = i("otherHandVolume", d.otherHandVolume),
            otherHandMuted = b("otherHandMuted", d.otherHandMuted),
            teacherVolume = i("teacherVolume", d.teacherVolume),
            teacherSound = b("teacherSound", d.teacherSound),
            teacherShown = b("teacherShown", d.teacherShown),
            showHands = b("showHands", d.showHands),
            handsPlace = HandsPlace(
                f("handsX", d.handsPlace.x),
                f("handsY", d.handsPlace.y),
                i("handsDock", d.handsPlace.dock),
            ),
            pass = PassCriteria(
                requireBothHands = b("passBothHands", d.pass.requireBothHands),
                percent = i("passPercent", d.pass.percent),
                score = i("passScore", d.pass.score),
            ),
            scoreZoom = i("scoreZoom", d.scoreZoom).coerceIn(80, 180),
            timingTolerance = runCatching { TimingTolerance.valueOf(string("timingTolerance")!!) }.getOrDefault(d.timingTolerance),
            checkDuration = b("holdFullBeats", d.checkDuration),
        )
    }
}

/**
 * A score open in 跟弹. [key] identifies it in the practice store; [quarterBpm] is its target
 * tempo if known; [hand] when every student note is for that hand (one-hand pieces on one staff).
 * [course] is its place in a course book.
 */
data class Piece(
    val key: String,
    val name: String,
    val xml: String,
    val quarterBpm: Int? = null,
    val hand: Hand? = null,
    val course: CourseRef? = null,
)

/** Entry [index] of [book]'s index. */
data class CourseRef(val book: Book, val index: Int)

/** Merges MIDI and on-screen keys into one stream and tracks what sounds. */
class InputHub {
    private val held = HeldNotes()
    private val _sounding = MutableStateFlow<Set<Int>>(emptySet())
    val sounding: StateFlow<Set<Int>> = _sounding.asStateFlow()
    private val _pedal = MutableStateFlow(false)
    val pedal: StateFlow<Boolean> = _pedal.asStateFlow()
    private val _events = MutableSharedFlow<InputEvent>(extraBufferCapacity = 512)
    val events: SharedFlow<InputEvent> = _events.asSharedFlow()

    @Synchronized
    fun emit(e: InputEvent) {
        when (e) {
            is InputEvent.NoteOn -> held.noteOn(e.midi)
            is InputEvent.NoteOff -> held.noteOff(e.midi)
            is InputEvent.Pedal -> held.sustain(if (e.down) 127 else 0)
        }
        _sounding.value = held.sounding
        _pedal.value = held.pedal
        _events.tryEmit(e)
    }

    @Synchronized
    fun reset() {
        held.clear()
        _sounding.value = emptySet()
        _pedal.value = false
    }
}

class AppState(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val input = InputHub()
    val audio = AudioEngine()
    val midi = MidiController(app, ::onMidi)
    val ble = BleMidiScanner(app)
    val player = Player(audio, midi)
    val store = PracticeStore(File(app.filesDir, "practice"))
    val coursePacks = CoursePacks(File(app.filesDir, "courses"))
    val updates = UpdateChecker(app)

    /** The score open in 跟弹; the 教程 page sets it before switching tabs. */
    val piece = MutableStateFlow<Piece?>(null)

    fun setPiece(p: Piece) {
        piece.value = p
        store.lastOpenedPieceKey = p.key
    }

    /** Restores the last opened piece from [PracticeStore.lastOpenedPieceKey], or null if missing. */
    fun loadSavedPiece(builtInLoader: (String) -> Piece?): Piece? {
        val app = getApplication<Application>()
        val isZh = app.isChineseLocale()
        val key = store.lastOpenedPieceKey ?: return null
        if (key.startsWith("import:")) {
            val xml = store.loadImportedXml(key) ?: return null
            val meta = store.listImports().firstOrNull { it.key == key }
            return Piece(key, meta?.name ?: app.getString(R.string.imported_score_default_name), xml, meta?.quarterBpm)
        }
        if (key.startsWith("builtin:")) {
            return builtInLoader(key)
        }
        val sep = key.indexOf(':')
        if (sep <= 0) return null
        val bookId = key.substring(0, sep)
        val entryId = key.substring(sep + 1)
        Book.of(bookId)?.let { b ->
            val entries = course(b)
            val idx = entries.indexOfFirst { it.id == entryId }
            if (idx >= 0) {
                val e = entries[idx]
                val xml = runCatching {
                    MusicXml.decode(app.assets.open("scores/${e.file}").use { it.readBytes() })
                }.getOrNull() ?: return null
                return Piece(e.storeKey, e.localizedLabel(isZh), xml, e.bpm, e.studentHand, CourseRef(b, idx))
            }
        }
        val customBook = coursePacks.list().firstOrNull { it.id == bookId && it.builtin == null } ?: return null
        val entry = coursePacks.entries(customBook) { null }.firstOrNull { it.id == entryId } ?: return null
        val bytes = coursePacks.readScoreBytes(customBook, entry.file) { null } ?: return null
        val xml = runCatching { MusicXml.decode(bytes) }.getOrNull() ?: return null
        return Piece(entry.storeKey, entry.localizedLabel(isZh), xml, entry.bpm, entry.studentHand, null)
    }

    // Retained ScoreWeb across tab switches so OSMD does not reload on tab re-entry.
    private var retainedScoreWeb: ScoreWeb? = null
    private var scoreOnLoaded: (LoadedScore) -> Unit = {}
    private var scoreOnError: (String) -> Unit = {}
    var lastLoadedXml: String? = null
        private set
    var lastLoadedScore: LoadedScore? = null
        private set

    /**
     * The score size (%) the score page last drew at: `settings.scoreZoom`, or less where a whole
     * system of the piece would not fit the page's height (a landscape phone). Null until a score is drawn.
     */
    private val _scoreZoomShown = MutableStateFlow<Int?>(null)
    val scoreZoomShown: StateFlow<Int?> = _scoreZoomShown.asStateFlow()

    fun acquireScoreWeb(
        onLoaded: (LoadedScore) -> Unit,
        onError: (String) -> Unit,
        onMeasureTap: (Int) -> Unit = {},
    ): ScoreWeb {
        scoreOnLoaded = onLoaded
        scoreOnError = onError
        val web = retainedScoreWeb ?: ScoreWeb(
            getApplication(),
            onLoaded = { loaded ->
                lastLoadedScore = loaded
                scoreOnLoaded(loaded)
            },
            onError = { err ->
                lastLoadedXml = null
                lastLoadedScore = null
                scoreOnError(err)
            },
            onMeasureTap = onMeasureTap,
            onShownZoom = { z -> _scoreZoomShown.value = (z * 100.0).roundToInt() },
        ).also {
            it.setTeacherVisible(_settings.value.teacherShown)
            it.setZoom(_settings.value.scoreZoom / 100.0)
            retainedScoreWeb = it
        }
        web.onMeasureTap = onMeasureTap
        return web
    }

    fun releaseScoreWebCallbacks() {
        scoreOnLoaded = {}
        scoreOnError = {}
        retainedScoreWeb?.let {
            it.onMeasureTap = {}
        }
    }

    /** Returns the cached [LoadedScore] when [xml] is already rendered, otherwise loads it. */
    fun loadScoreIfNeeded(web: ScoreWeb, xml: String): LoadedScore? {
        if (xml == lastLoadedXml && lastLoadedScore != null) return lastLoadedScore
        lastLoadedXml = xml
        lastLoadedScore = null
        web.load(xml)
        return null
    }

    /** The book shown on the 教程 page. */
    private val _book = MutableStateFlow(Book.of(prefs.getString("book", null)) ?: Book.BEYER)
    val book: StateFlow<Book> = _book.asStateFlow()

    fun selectBook(b: Book) {
        _book.value = b
        prefs.edit().putString("book", b.id).apply()
    }

    private val courses = mutableMapOf<Book, List<CourseEntry>>()

    /** [book]'s `index.json`, empty while its scores are not imported. */
    fun course(book: Book): List<CourseEntry> = synchronized(courses) {
        courses.getOrPut(book) {
            CourseIndex.parse(book, runCatching { getApplication<Application>().assets.open(book.indexPath).bufferedReader().use { it.readText() } }.getOrNull())
        }
    }

    /** Opens entry [index] of [book] in 跟弹; false when its file is missing. */
    fun openCourse(book: Book, index: Int): Boolean {
        val app = getApplication<Application>()
        val e = course(book).getOrNull(index) ?: return false
        val xml = runCatching {
            MusicXml.decode(app.assets.open("scores/${e.file}").use { it.readBytes() })
        }.getOrNull() ?: return false
        setPiece(Piece(e.storeKey, e.localizedLabel(app.isChineseLocale()), xml, e.bpm, e.studentHand, CourseRef(book, index)))
        store.saveCourse(book.id, store.course(book.id).copy(lastOpened = e.id))
        return true
    }

    private val injectParser = MidiParser()

    init {
        current = this
        thread(name = "piano-samples", isDaemon = true) {
            val t0 = System.nanoTime()
            audio.samples = runCatching { PianoSamples.load(app.assets) }
                .onSuccess { p ->
                    val seconds = p.layers.sumOf { l -> l.zones.sumOf { it.pcm.size.toDouble() / it.rate } }
                    Log.i("AppState", "piano samples: %.0f s decoded in %d ms".format(seconds, (System.nanoTime() - t0) / 1_000_000))
                }
                .onFailure { Log.w("AppState", "piano samples unavailable, using the synth", it) }
                .getOrNull()
        }
    }

    /** Feeds raw MIDI bytes through the same path as a keyboard; used by the debug-only broadcast receiver. */
    fun injectMidi(bytes: ByteArray) {
        synchronized(injectParser) { injectParser.feed(bytes) { onMidi(it, System.nanoTime()) } }
    }

    fun onForeground() {
        audio.start()
        midi.start()
        // At most daily; a process kept alive in the background still rechecks.
        checkForUpdates(force = false)
    }

    /** On the view model's scope, so closing the settings sheet does not cancel a check midway. */
    fun checkForUpdates(force: Boolean) {
        viewModelScope.launch { updates.check(force) }
    }

    fun onBackground() {
        player.stopAll()
        midi.stop()
        audio.stop()
        ble.stop()
        input.reset()
        store.flush()
    }

    private fun onMidi(m: MidiMessage, timestamp: Long) {
        val t = if (timestamp > 0) timestamp else System.nanoTime()
        when (m) {
            is MidiMessage.NoteOn -> {
                if (player.isLoopbackEcho(m.channel, m.note, t)) return
                input.emit(InputEvent.NoteOn(m.note, m.velocity, t, Source.MIDI))
                if (_settings.value.monitorInput) audio.noteOn(m.note, m.velocity)
            }
            is MidiMessage.NoteOff -> {
                if (player.isLoopbackEcho(m.channel, m.note, t)) return
                input.emit(InputEvent.NoteOff(m.note, t, Source.MIDI))
                if (_settings.value.monitorInput) audio.noteOff(m.note)
            }
            is MidiMessage.ControlChange -> if (m.controller == CC_SUSTAIN) {
                input.emit(InputEvent.Pedal(m.value >= 64, t))
            }
        }
    }

    // ---- On-screen keyboard ----

    fun screenKeyDown(midi: Int) {
        input.emit(InputEvent.NoteOn(midi, 90, System.nanoTime(), Source.SCREEN))
        audio.noteOn(midi, 90)
    }

    fun screenKeyUp(midi: Int) {
        input.emit(InputEvent.NoteOff(midi, System.nanoTime(), Source.SCREEN))
        audio.noteOff(midi)
    }

    // ---- Reference tones ----

    /**
     * Plays reference notes: on the keyboard itself when it has MIDI in, else on the app synth.
     * With [stepMs] > 0 the notes play one after another.
     */
    fun playReference(midis: List<Int>, durationMs: Double = 900.0, stepMs: Double = 0.0) {
        player.sendReference(midis, durationMs, stepMs)
    }

    // ---- Settings ----

    fun updateSettings(f: (Settings) -> Settings) {
        val raw = f(_settings.value)
        val s = raw.copy(scoreZoom = raw.scoreZoom.coerceIn(80, 180))
        _settings.value = s
        prefs.edit()
            .putString("naming", s.naming.name)
            .putString("appearance", s.appearance.name)
            .putBoolean("preferFlat", s.preferFlat)
            .putBoolean("monitorInput", s.monitorInput)
            .putBoolean("showLandmarks", s.showLandmarks)
            .putBoolean("autoSpeedUp", s.autoSpeedUp)
            .putInt("ladderStartBpm", s.ladder.startBpm)
            .putInt("ladderPassScore", s.ladder.passScore)
            .putInt("otherHandVolume", s.otherHandVolume)
            .putBoolean("otherHandMuted", s.otherHandMuted)
            .putInt("teacherVolume", s.teacherVolume)
            .putBoolean("teacherSound", s.teacherSound)
            .putBoolean("teacherShown", s.teacherShown)
            .putBoolean("showHands", s.showHands)
            .putFloat("handsX", s.handsPlace.x)
            .putFloat("handsY", s.handsPlace.y)
            .putInt("handsDock", s.handsPlace.dock)
            .putBoolean("passBothHands", s.pass.requireBothHands)
            .putInt("passPercent", s.pass.percent)
            .putInt("passScore", s.pass.score)
            .putInt("scoreZoom", s.scoreZoom)
            .putString("timingTolerance", s.timingTolerance.name)
            .putBoolean("holdFullBeats", s.checkDuration)
            .apply()
    }

    private fun loadSettings(): Settings = SettingsPrefs.load(
        string = { prefs.getString(it, null) },
        bool = { k, d -> prefs.getBoolean(k, d) },
        int = { k, d -> prefs.getInt(k, d) },
        float = { k, d -> prefs.getFloat(k, d) },
        has = { prefs.contains(it) },
    )

    override fun onCleared() {
        onBackground()
        retainedScoreWeb?.destroy()
        retainedScoreWeb = null
        lastLoadedXml = null
        lastLoadedScore = null
        player.release()
        if (current === this) current = null
    }

    companion object {
        @Volatile
        var current: AppState? = null
            private set
    }
}
