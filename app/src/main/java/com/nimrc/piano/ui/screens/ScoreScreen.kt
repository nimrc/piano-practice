package com.nimrc.piano.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.Figure
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.PaperCard
import com.nimrc.piano.ui.PrimaryPill
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SheetSection
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.StepButton
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.theme.LocalTokens
import com.nimrc.piano.ui.theme.hex
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.RangeSlider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronBackward
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.Piece
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.AUTO_CHANNELS
import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.Channel
import com.nimrc.piano.practice.FollowEvent
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.NoteQueue
import com.nimrc.piano.practice.PassResult
import com.nimrc.piano.practice.PassScorer
import com.nimrc.piano.practice.PieceRecord
import com.nimrc.piano.practice.RecEvent
import com.nimrc.piano.practice.Recorder
import com.nimrc.piano.practice.Replay
import com.nimrc.piano.practice.SmfWriter
import com.nimrc.piano.practice.TempoEvent
import com.nimrc.piano.practice.TempoFollower
import com.nimrc.piano.practice.TempoScale
import com.nimrc.piano.practice.WaitFollower
import com.nimrc.piano.practice.hardestMeasure
import com.nimrc.piano.practice.playNotes
import com.nimrc.piano.practice.waitAccompaniment
import com.nimrc.piano.score.LoadedScore
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.HandsWeb
import com.nimrc.piano.score.ScoreWeb
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

data class BuiltInScore(val file: String, val title: String, val zh: String, val bpm: Int)

/** How far ahead the app's own notes are handed to the player. */
private const val LOOKAHEAD_MS = 250.0

/** Notes the app plays stop a little early so repeated notes re-strike. */
private const val GATE = 0.92

private enum class Activity { IDLE, RUN, DEMO, REPLAY }

private fun builtIns(context: Context): List<BuiltInScore> {
    val json = context.assets.open("scores/index.json").bufferedReader().readText()
    val arr = JSONArray(json)
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        BuiltInScore(o.getString("file"), o.getString("title"), o.getString("zh"), o.getInt("bpm"))
    }
}

private fun builtInPiece(context: Context, p: BuiltInScore) =
    Piece("builtin:${p.file}", p.zh, context.assets.open("scores/${p.file}").bufferedReader().readText(), p.bpm)

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment ?: "乐谱"

/** The pass in progress: its scorer and recording. Plain fields, not Compose state. */
private class PassTracker {
    var scorer: PassScorer? = null
    var recorder: Recorder? = null
}

@Composable
fun ScoreScreen(state: AppState) {
    val context = LocalContext.current
    val settings by state.settings.collectAsStateWithLifecycle()
    val t = LocalTokens.current
    val colorHit = t.correct.hex()
    val colorWrong = t.wrong.hex()
    val colorMissed = t.missed.hex()
    val pieces = remember { builtIns(context) }
    val piece by state.piece.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.piece.value == null) state.piece.value = builtInPiece(context, pieces.first()) }

    var rawLoaded by remember { mutableStateOf<LoadedScore?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val web = remember {
        ScoreWeb(context, onLoaded = { rawLoaded = it; error = null }, onError = { error = it })
            .also { it.setTeacherVisible(state.settings.value.showTeacher) }
    }
    DisposableEffect(web) {
        onDispose {
            state.audio.stopMetronome()
            state.player.stopAll()
            web.destroy()
        }
    }
    // The robot hands, created only while they are wanted: the page and its planning cost memory and a few seconds of CPU.
    val robot = remember(settings.showHands) { if (settings.showHands) HandsWeb(context) else null }
    DisposableEffect(robot) { onDispose { robot?.destroy() } }
    LaunchedEffect(t) {
        web.setTheme(
            paper = t.paper.hex(), ink = t.music.hex(), cursor = t.accent.hex(), cursorAlpha = if (t.dark) 0.4 else 0.28,
            wrong = t.wrong.hex(), missed = t.missed.hex(), tagBg = if (t.dark) "rgba(20,20,20,.88)" else "rgba(255,255,255,.92)",
        )
    }
    LaunchedEffect(piece) {
        val p = piece ?: return@LaunchedEffect
        rawLoaded = null
        web.load(p.xml)
    }
    // One-hand pieces (index.json "hand") play every student note with that hand.
    val loaded = remember(rawLoaded, piece) {
        val h = piece?.hand
        rawLoaded?.let { l -> if (h == null) l else l.copy(score = l.score.withStudentHand(h)) }
    }
    val oneHand = piece?.hand != null

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            val name = displayName(context, uri)
            Piece("file:$name", name, MusicXml.decode(bytes))
        }.fold({ state.piece.value = it }, { error = "打不开这个文件：${it.message}" })
    }

    // ---- Practice record and tempo ----

    val key = piece?.key
    val storeVersion by state.store.version.collectAsStateWithLifecycle()
    val record = remember(key, storeVersion) { key?.let(state.store::piece) ?: PieceRecord() }
    val beatUnit = loaded?.score?.beatUnit ?: 4
    val targetQuarter = piece?.quarterBpm?.toDouble() ?: loaded?.quarterBpm?.takeIf { it > 0 } ?: 80.0
    val targetBpm = (targetQuarter * beatUnit / 4).roundToInt()
    val scale = remember(targetBpm, settings.ladder.startBpm) { TempoScale(targetBpm, settings.ladder.startBpm) }
    // Stored as percent of the marked tempo, so it follows targetBpm once the score has loaded; 慢速 until the student picks a speed.
    var chosenPercent by remember(key) { mutableStateOf(key?.let { state.store.piece(it).tempoPercent }) }
    val bpm = chosenPercent?.let { (targetBpm * it / 100).roundToInt().coerceIn(20, 300) } ?: scale.slow
    val percent = scale.percent(bpm)
    fun setBpm(b: Int) {
        val p = 100.0 * b / targetBpm
        chosenPercent = p
        key?.let { state.store.setTempoPercent(it, p) }
    }
    val msPerWhole = 60_000.0 / bpm * beatUnit
    // Planned at the target tempo; slower demos play the same motion slower.
    LaunchedEffect(robot, loaded, targetBpm, beatUnit) {
        val l = loaded ?: return@LaunchedEffect
        robot?.load(l.score, 60.0 / targetBpm * beatUnit)
    }

    // ---- Practice options ----

    var handsChoice by rememberSaveable { mutableStateOf(HandSelection.BOTH) }
    val hands = if (oneHand) HandSelection.BOTH else handsChoice
    var loopOn by rememberSaveable { mutableStateOf(false) }
    val measures = loaded?.score?.measureCount ?: 1
    var loopRange by remember(loaded) { mutableStateOf(0 to minOf(3, measures - 1)) }
    var tempoMode by rememberSaveable { mutableStateOf(false) }
    var keyHint by rememberSaveable { mutableStateOf(true) }
    var activity by remember { mutableStateOf(Activity.IDLE) }
    var runId by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    // Shown instead of the default hint once the follower restarts (练难点 changes the loop, which restarts it).
    var nextStatus by remember { mutableStateOf<String?>(null) }
    var wrongKey by remember { mutableStateOf<Int?>(null) }
    var countIn by remember { mutableStateOf<Int?>(null) }
    var lastResult by remember(key) { mutableStateOf<PassResult?>(null) }
    var replaying by remember { mutableStateOf<List<RecEvent>?>(null) }
    // Keys the app is sounding in a demo or replay, lit on the on-screen keyboard.
    var playing by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showHistory by remember { mutableStateOf(false) }
    var exportBytes by remember { mutableStateOf<ByteArray?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        val bytes = exportBytes ?: return@rememberLauncherForActivityResult
        exportBytes = null
        if (uri != null) {
            runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }
                .onSuccess { status = "已导出 .mid" }.onFailure { status = "导出失败：${it.message}" }
        }
    }

    val loop = if (loopOn && measures > 1) loopRange.first..loopRange.second else null
    var restart by remember { mutableIntStateOf(0) }
    val follower = remember(loaded, hands, loop, tempoMode, restart) { loaded?.let { WaitFollower(it.score, hands, loop) } }
    var tempo by remember { mutableStateOf<TempoFollower?>(null) }
    val tracker = remember { PassTracker() }

    fun label(m: Int) = midiLabel(m, settings.naming, settings.preferFlat)

    /** Saves the pass, applies the speed ladder and reports the result. */
    fun finishPass(timed: Boolean, nanos: Long) {
        val sc = tracker.scorer ?: return
        val rec = tracker.recorder?.finish(nanos)
        tracker.scorer = null
        tracker.recorder = null
        if (sc.empty) return
        val r = sc.result()
        lastResult = r
        var msg = "这一遍：" + resultLine(r)
        val k = key
        if (k != null) {
            state.store.addAttempt(k, Attempt(System.currentTimeMillis(), timed, hands, loop, percent, bpm, r, rec))
            if (timed && settings.autoSpeedUp) {
                val next = scale.next(bpm, r, complete = true, settings.ladder.passScore)
                if (next != bpm) {
                    setBpm(next)
                    msg += "  → 速度提到 ♩ $next" + if (next == targetBpm) "（原速）" else ""
                } else if (bpm >= targetBpm && r.overall >= settings.ladder.passScore) {
                    msg += "  ✓ 已达原速"
                }
            }
        }
        status = msg
    }

    /** Wait mode: the other hand and the teacher part for a completed step. */
    fun accompanyWait(from: Int, to: Int?, nanos: Long) {
        val l = loaded ?: return
        val mix = settings.mix
        for (n in waitAccompaniment(l.score, hands, loop, from, to, msPerWhole)) {
            val vel = mix.velocity(n.channel) ?: continue
            val on = nanos + (n.delayMs * 1e6).toLong()
            val off = on + (n.durationMs * GATE * 1e6).toLong()
            state.player.note(n.midi, vel, on, off)
            tracker.recorder?.on(on, n.midi, vel, n.channel)
            tracker.recorder?.off(off, n.midi, n.channel)
        }
    }

    fun newWaitPass() {
        val l = loaded ?: return
        tracker.scorer = if (tempoMode) null else PassScorer(l.score, hands, loop, timed = false)
        tracker.recorder = null
    }

    fun onFollow(r: FollowEvent, midi: Int?, nanos: Long) {
        val f = follower ?: return
        when (r) {
            is FollowEvent.Partial -> {
                midi?.let { web.color(r.step, listOf(it), colorHit) }
                tracker.scorer?.hit()
                wrongKey = null
            }
            is FollowEvent.Advanced -> {
                midi?.let { web.color(r.from, listOf(it), colorHit); tracker.scorer?.hit() }
                accompanyWait(r.from, if (r.wrapped) null else r.to, nanos)
                web.gotoStep(r.to)
                tracker.recorder?.cursor(nanos, r.to)
                if (r.wrapped) {
                    finishPass(timed = false, nanos)
                    newWaitPass()
                    web.clearMarks()
                    status += "\n从第 ${(loop?.first ?: 0) + 1} 小节再来一遍"
                } else if (midi != null) {
                    status = ""
                }
                wrongKey = null
            }
            is FollowEvent.Wrong -> {
                web.color(r.step, f.expected(r.step), colorWrong)
                web.tag(r.step, "wrong", "✗" + label(r.midi))
                tracker.scorer?.wrong(r.step)
                wrongKey = r.midi
                status = "错音 ${label(r.midi)}，应弹 ${f.remaining.sorted().joinToString(" ") { label(it) }}"
            }
            is FollowEvent.Finished -> {
                midi?.let { web.color(r.from, listOf(it), colorHit); tracker.scorer?.hit() }
                accompanyWait(r.from, null, nanos)
                finishPass(timed = false, nanos)
                wrongKey = null
            }
            FollowEvent.Ignored -> Unit
        }
        version++
    }

    LaunchedEffect(follower) {
        activity = Activity.IDLE
        tempo = null
        web.clearMarks()
        wrongKey = null
        newWaitPass()
        val f = follower ?: return@LaunchedEffect
        if (f.position >= 0) web.gotoStep(f.position)
        status = nextStatus ?: if (f.finished) "所选的手在这段没有音符" else if (tempoMode) "按「开始」后先数一小节预备拍" else "弹出光标处的音"
        nextStatus = null
        version++
    }

    // Stopping anything silences the app's notes and the metronome.
    LaunchedEffect(activity) {
        if (activity == Activity.IDLE) {
            state.audio.stopMetronome()
            state.player.stopAll()
            countIn = null
        }
    }

    // Tempo mode: one pass per runId; the metronome's audio clock drives the cursor and the accompaniment.
    LaunchedEffect(activity, runId) {
        if (activity != Activity.RUN) return@LaunchedEffect
        val l = loaded ?: return@LaunchedEffect
        val score = l.score
        val t = TempoFollower(score, hands, loop, msPerWhole = msPerWhole)
        tempo = t
        web.clearMarks()
        tracker.scorer = PassScorer(score, hands, loop, timed = true)
        tracker.recorder = null
        val count = score.beatsIn(score.firstMeasure(loop))
        val downbeats = score.downbeats(loop)
        val queue = NoteQueue(playNotes(score, hands, loop, AUTO_CHANNELS))
        val mix = settings.mix
        state.audio.startMetronome(bpm.toDouble(), count, accent = true) { b -> if (b < count) b == 0L else (b - count) in downbeats }
        fun beatOf(whole: Double) = count + whole * score.beatUnit
        while (true) {
            withFrameNanos { }
            val now = System.nanoTime()
            val pos = state.audio.beatPositionAt(now) ?: continue
            if (tracker.recorder == null) {
                tracker.recorder = Recorder(state.audio.nanosAtBeat(count.toDouble()) ?: now)
            }
            val beats = pos - count
            val elapsed = beats / score.beatUnit
            for (n in queue.due(elapsed + LOOKAHEAD_MS / msPerWhole)) {
                val vel = mix.velocity(n.channel) ?: continue
                val on = state.audio.nanosAtBeat(beatOf(n.time)) ?: continue
                val off = state.audio.nanosAtBeat(beatOf(n.time + n.duration * GATE)) ?: continue
                state.player.note(n.midi, vel, on, off)
                tracker.recorder?.on(on, n.midi, vel, n.channel)
                tracker.recorder?.off(off, n.midi, n.channel)
            }
            if (beats < 0) {
                countIn = ceil(-beats).toInt().coerceAtLeast(1)
                continue
            }
            countIn = null
            for (e in t.advanceTo(elapsed)) {
                when (e) {
                    is TempoEvent.Moved -> {
                        web.gotoStep(e.step)
                        tracker.recorder?.cursor(now, e.step)
                    }
                    is TempoEvent.Missed -> {
                        web.color(e.step, e.midis, colorMissed)
                        web.tag(e.step, "missed", "漏" + e.midis.joinToString("") { label(it) })
                        tracker.scorer?.missed(e.step, e.midis.size)
                    }
                    else -> Unit
                }
            }
            version++
            if (t.finished) {
                state.audio.stopMetronome()
                finishPass(timed = true, now)
                if (loop != null) runId++ else activity = Activity.IDLE
                break
            }
        }
    }

    // 示范: plays the region at the current tempo, the chosen hands at full volume, the rest at their mix.
    LaunchedEffect(activity) {
        if (activity != Activity.DEMO) return@LaunchedEffect
        val l = loaded ?: return@LaunchedEffect
        val score = l.score
        val all = playNotes(score, hands, loop, Channel.entries.toSet())
        val queue = NoteQueue(all)
        val steps = score.stepsIn(loop)
        val span = score.span(loop)
        val length = span.endInclusive - span.start
        val mix = settings.mix
        val t0 = System.nanoTime() + 300_000_000L
        fun nanosOf(whole: Double) = t0 + (whole * msPerWhole * 1e6).toLong()
        web.clearMarks()
        status = "示范中（$bpm / 分钟）"
        var cursor = -1
        robot?.play(span.start, msPerWhole, t0)
        // However the demo ends (finished or stopped), the hands go back to its start.
        try {
            while (true) {
                withFrameNanos { }
                val elapsed = (System.nanoTime() - t0) / 1e6 / msPerWhole
                for (n in queue.due(elapsed + LOOKAHEAD_MS / msPerWhole)) {
                    val vel = mix.velocity(n.channel) ?: continue
                    state.player.note(n.midi, vel, nanosOf(n.time), nanosOf(n.time + n.duration * GATE))
                }
                val i = steps.indexOfLast { it.time - span.start <= elapsed }
                if (i >= 0 && steps[i].index != cursor) {
                    cursor = steps[i].index
                    web.gotoStep(cursor)
                }
                playing = all.filter { it.channel != Channel.TEACHER && elapsed >= it.time && elapsed < it.time + it.duration * GATE }.mapTo(HashSet()) { it.midi }
                if (elapsed * msPerWhole > length * msPerWhole + 400) break
            }
        } finally {
            robot?.seek(span.start)
        }
        playing = emptySet()
        status = "示范结束"
        activity = Activity.IDLE
        restart++
    }

    // 回放: a recorded pass, with the cursor where it was.
    LaunchedEffect(activity) {
        if (activity != Activity.REPLAY) return@LaunchedEffect
        val events = replaying ?: return@LaunchedEffect
        val notes = Replay(events.filter { it !is RecEvent.Cursor })
        val cursors = Replay(events.filterIsInstance<RecEvent.Cursor>())
        val lights = Replay(events.filter { it is RecEvent.On && it.channel == Channel.STUDENT || it is RecEvent.Off && it.channel == Channel.STUDENT })
        val lit = HashSet<Int>()
        val mix = settings.mix
        val t0 = System.nanoTime() + 300_000_000L
        web.clearMarks()
        status = "回放中"
        while (true) {
            withFrameNanos { }
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            for (e in notes.due(elapsedMs + LOOKAHEAD_MS.toLong())) {
                val at = t0 + e.timeMs * 1_000_000L
                when (e) {
                    is RecEvent.On -> {
                        val vel = if (e.channel == Channel.STUDENT) e.velocity else mix.velocity(e.channel, e.velocity) ?: continue
                        state.player.on(e.midi, vel, at)
                    }
                    is RecEvent.Off -> state.player.off(e.midi, at)
                    is RecEvent.Cursor -> Unit
                }
            }
            cursors.due(elapsedMs).lastOrNull()?.let { web.gotoStep((it as RecEvent.Cursor).step) }
            for (e in lights.due(elapsedMs)) {
                if (e is RecEvent.On) lit += e.midi else if (e is RecEvent.Off) lit -= e.midi
            }
            playing = lit.toSet()
            if (notes.done && cursors.done && elapsedMs > notes.durationMs + 500) break
        }
        playing = emptySet()
        status = "回放结束"
        activity = Activity.IDLE
        restart++
    }

    OnInput(state) { e ->
        val l = loaded ?: return@OnInput
        if (activity == Activity.DEMO || activity == Activity.REPLAY) return@OnInput
        if (e is InputEvent.NoteOff) {
            tracker.recorder?.off(e.timeNanos, e.midi)
            return@OnInput
        }
        if (e !is InputEvent.NoteOn) return@OnInput
        if (tempoMode) {
            val t = tempo ?: return@OnInput
            if (activity != Activity.RUN) return@OnInput
            val count = l.score.beatsIn(l.score.firstMeasure(loop))
            val pos = state.audio.beatPositionAt(e.timeNanos) ?: return@OnInput
            val beats = pos - count
            if (beats < -0.5) return@OnInput
            tracker.recorder?.on(e.timeNanos, e.midi, e.velocity)
            when (val r = t.onNoteOn(e.midi, beats / l.score.beatUnit)) {
                is TempoEvent.Hit -> {
                    web.color(r.step, listOf(r.midi), colorHit)
                    tracker.scorer?.hit(r.deviationMs)
                    wrongKey = null
                    status = "${label(r.midi)} " + when {
                        abs(r.deviationMs) <= 40 -> "准"
                        r.deviationMs < 0 -> "快 ${abs(r.deviationMs).roundToInt()} ms"
                        else -> "慢 ${r.deviationMs.roundToInt()} ms"
                    }
                }
                is TempoEvent.Wrong -> {
                    web.tag(r.step, "wrong", "✗" + label(r.midi))
                    tracker.scorer?.wrong(r.step)
                    wrongKey = r.midi
                    status = "错音 ${label(r.midi)}"
                }
                else -> Unit
            }
            version++
            return@OnInput
        }
        val f = follower ?: return@OnInput
        if (tracker.recorder == null && !f.finished) {
            tracker.recorder = Recorder(e.timeNanos - 300_000_000L).also { it.cursor(e.timeNanos - 300_000_000L, f.position) }
        }
        tracker.recorder?.on(e.timeNanos, e.midi, e.velocity)
        onFollow(f.onNoteOn(e.midi), e.midi, e.timeNanos)
    }

    val f = remember(follower, version) { follower }
    val expected = if (!tempoMode && f != null && !f.finished && activity == Activity.IDLE) f.remaining else emptySet()
    val range = loaded?.score?.steps?.flatMap { s -> s.notes.filter { it.hand != com.nimrc.piano.practice.Hand.TEACHER }.map { it.midi } }?.let { all ->
        if (all.isEmpty()) null else (minOf(48, all.min() / 12 * 12))..(maxOf(84, (all.max() / 12 + 1) * 12))
    } ?: 36..84
    val busy = activity != Activity.IDLE
    val hasTeacher = loaded?.score?.hasTeacher == true
    val shownResult = lastResult ?: record.attempts.lastOrNull()?.result
    val lastRecording = record.attempts.lastOrNull { it.recording != null }
    val compact = LocalCompact.current

    var showPieces by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }

    fun skip() {
        val fl = follower ?: return
        if (!fl.finished) tracker.scorer?.missed(fl.position, fl.remaining.size)
        onFollow(fl.skip(), null, System.nanoTime())
    }

    fun hardSpot() {
        val same = record.attempts.filter { it.hands == hands }.ifEmpty { record.attempts }
        val m = hardestMeasure(same.map { it.result.measureErrors })
        if (m == null) {
            status = "最近几遍没有错误，换个地方练吧"
        } else {
            loopOn = true
            loopRange = m to m
            nextStatus = "练难点：最近几遍第 ${m + 1} 小节错得最多，已设成循环"
        }
    }

    // Only what is used while playing sits on the bar: piece, speed, start / stop, demo. Hands sit in the status row below; the rest is in 练习选项.
    TopBarActions {
        BoxWithConstraints(Modifier.weight(1f)) {
            // A tablet in portrait is too narrow for every label: shorten them before the piece name has to vanish.
            val tight = compact || maxWidth < 900.dp
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
                // The piece name takes only the room left over, so a long name can never push out start / stop.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
                    SoftPill(
                        piece?.name ?: "选曲",
                        onClick = { showPieces = true },
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = if (compact) 260.dp else 360.dp),
                        icon = COUIIcons.Music,
                        enabled = !busy,
                    )
                    piece?.course?.let { (book, ci) ->
                        if (!tight) {
                            SoftPill(null, { state.openCourse(book, ci - 1) }, desc = "上一首", icon = COUIIcons.ChevronBackward, enabled = !busy && ci > 0)
                            SoftPill(null, { state.openCourse(book, ci + 1) }, desc = "下一首", icon = COUIIcons.ChevronForward, enabled = !busy && ci + 1 < state.course(book).size)
                        }
                    }
                    SpeedControl(bpm, scale, enabled = !busy, compact = compact) { setBpm(it) }
                }
                when (activity) {
                    Activity.DEMO -> PrimaryPill("停止示范", { activity = Activity.IDLE }, icon = COUIIcons.Pause, accent = true)
                    Activity.REPLAY -> PrimaryPill("停止回放", { activity = Activity.IDLE }, icon = COUIIcons.Pause, accent = true)
                    else -> if (tempoMode) {
                        PrimaryPill(
                            if (activity == Activity.RUN) "停止" else "开始",
                            { activity = if (activity == Activity.RUN) Activity.IDLE else Activity.RUN },
                            icon = if (activity == Activity.RUN) COUIIcons.Pause else COUIIcons.Play,
                            enabled = loaded != null,
                        )
                    } else {
                        PrimaryPill(if (tight) "从头" else "从头开始", { restart++ }, icon = COUIIcons.Refresh, enabled = loaded != null)
                    }
                }
                if (!busy) SoftPill(if (tight) null else "示范", { activity = Activity.DEMO }, icon = COUIIcons.Play, enabled = loaded != null, desc = "示范")
                SoftPill(null, { showOptions = true }, icon = COUIIcons.More, desc = "练习选项")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Fixed height: a status that changes must not resize the score, which would re-render it and drop the marks.
        Row(
            Modifier.fillMaxWidth().height(if (compact) 48.dp else 72.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (oneHand) {
                Text(if (piece?.hand == com.nimrc.piano.practice.Hand.LEFT) "左手曲" else "右手曲", color = t.secondary, fontSize = 16.sp)
            } else {
                // Left, both, right: in the order the hands sit on the keyboard.
                val order = listOf(HandSelection.LEFT, HandSelection.BOTH, HandSelection.RIGHT)
                Segments(order.map { it.zh }, order.indexOf(hands), { handsChoice = order[it] }, Modifier.width(if (compact) 176.dp else 168.dp), enabled = !busy)
            }
            val tf = tempo
            val (text, mark) = when {
                error != null -> error!! to Mark.WRONG
                loaded == null -> "正在加载乐谱…" to Mark.INFO
                wrongKey != null -> status to Mark.WRONG
                status.startsWith("这一遍") || status.contains(" 准") -> status to Mark.CORRECT
                else -> status to Mark.INFO
            }
            Box(Modifier.weight(1f)) {
                val c = countIn
                if (c != null) {
                    Title("预备 $c", size = if (compact) 30.sp else 44.sp, color = t.accent)
                } else {
                    FeedbackLine(text.lineSequence().first(), mark, size = if (compact) 18.sp else 24.sp)
                }
            }
            if (tempoMode && tf != null && activity == Activity.RUN && !compact) {
                Figure("${tf.hits}", "✓ 命中", size = 28.sp, color = t.correct)
                Figure("${tf.misses}", "○ 漏弹", size = 28.sp, color = t.missed)
                Figure("${tf.wrongs}", "✗ 错音", size = 28.sp, color = t.wrong)
            } else if (shownResult != null && loaded != null) {
                if (!compact) {
                    Figure("${shownResult.pitch}", "音准", size = 28.sp)
                    shownResult.rhythm?.let { Figure("$it", "节奏", size = 28.sp) }
                }
                Figure("${shownResult.overall}", "总分", size = if (compact) 22.sp else 28.sp, color = t.accent)
                Heatmap(shownResult.measureErrors.take(measures), loop, onPick = { m ->
                    if (!busy) {
                        loopOn = true
                        loopRange = m to m
                    }
                }, Modifier.widthIn(max = if (compact) 240.dp else 360.dp))
            }
        }
        // The score stays sharp: no glass over it, ever.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                { web.view },
                Modifier.fillMaxSize().padding(horizontal = 4.dp).clip(RoundedCornerShape(t.radiusCard.coerceAtMost(22.dp))),
            )
            // Shown during the demo, where it was last put; otherwise the page stays loaded but unseen.
            robot?.let { r ->
                RobotHandsWindow(r, activity == Activity.DEMO, compact, settings.handsPlace) { p -> state.updateSettings { it.copy(handsPlace = p) } }
            }
        }
        val marks = buildMap<Int, Color> {
            if (keyHint) expected.forEach { put(it, t.accent.copy(alpha = 0.55f)) }
            playing.forEach { put(it, t.correct.copy(alpha = 0.6f)) }
            wrongKey?.let { put(it, t.wrong) }
        }
        val glyphs = buildMap {
            if (keyHint) expected.forEach { put(it, "•") }
            wrongKey?.let { put(it, "✗") }
        }
        Keyboard(state, low = range.first, high = range.last, marks = marks, glyphs = glyphs, height = 120.dp)
    }

    GlassSheet(showPieces, "曲目", { showPieces = false }) {
        PaperCard(padding = 0.dp) {
            CardListGroup {
                for (p in pieces) {
                    item {
                        BasicComponent(title = p.zh, summary = "${p.title} · ♩=${p.bpm}", onClick = {
                            showPieces = false
                            state.piece.value = builtInPiece(context, p)
                        })
                    }
                }
                item {
                    BasicComponent(title = "打开 MusicXML 文件…", summary = ".musicxml / .xml / .mxl", onClick = {
                        showPieces = false
                        picker.launch(arrayOf("*/*"))
                    })
                }
            }
        }
    }

    GlassSheet(showOptions, "练习选项", { showOptions = false }) {
        SheetSection("模式")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = "跟弹方式", summary = if (tempoMode) "跟着节拍器按速度弹，打音准和节奏分" else "等你弹对再往下走", endActions = {
                        Segments(listOf("等待", "按速度"), if (tempoMode) 1 else 0, { tempoMode = it == 1 }, Modifier.width(200.dp), enabled = !busy)
                    })
                }
                if (tempoMode) {
                    item {
                        SwitchPreference(settings.autoSpeedUp, { v -> state.updateSettings { it.copy(autoSpeedUp = v) } }, "渐进提速",
                            summary = "过 ${settings.ladder.passScore} 分后升一档，到原速为止")
                    }
                }
                if (!tempoMode) {
                    item { BasicComponent(title = "跳过当前音", summary = "卡住时往下走一步，记作漏弹", enabled = !busy, onClick = { skip(); showOptions = false }) }
                }
            }
        }
        SheetSection("段落")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { SwitchPreference(loopOn, { loopOn = it }, "循环小节", summary = if (loopOn && measures > 1) "第 ${loopRange.first + 1} – ${loopRange.second + 1} 小节" else null, enabled = measures > 1 && !busy) }
                if (loopOn && measures > 1) {
                    item {
                        BasicComponent(bottomAction = {
                            RangeSlider(
                                value = loopRange.first.toFloat()..loopRange.second.toFloat(),
                                onValueChange = { r -> loopRange = r.start.roundToInt() to r.endInclusive.roundToInt() },
                                valueRange = 0f..(measures - 1).toFloat(),
                                steps = (measures - 2).coerceAtLeast(0),
                                enabled = !busy,
                            )
                        }) { Text("拖动选择要循环的小节", color = t.secondary, fontSize = 14.sp) }
                    }
                }
                item {
                    BasicComponent(title = "练难点", summary = "把最近几遍错得最多的小节设成循环", enabled = !busy && record.attempts.isNotEmpty(), onClick = {
                        hardSpot()
                        showOptions = false
                    })
                }
            }
        }
        SheetSection("提示")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { SwitchPreference(keyHint, { keyHint = it }, "琴键提示", summary = "在屏幕键盘上标出下一个音") }
                item {
                    SwitchPreference(settings.showHands, { v -> state.updateSettings { it.copy(showHands = v) } }, "示范时显示机器手",
                        summary = "俯视的双手动画，琴键上方标出手指（1 是拇指；有谱面指法时照谱）")
                }
                if (hasTeacher) {
                    item {
                        SwitchPreference(settings.showTeacher, { v ->
                            state.updateSettings { it.copy(showTeacher = v) }
                            web.setTeacherVisible(v)
                        }, "显示老师声部")
                    }
                }
            }
        }
        SheetSection("伴奏音量")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { VolumeRow("另一只手（单手练习时 App 弹）", settings.otherHandVolume, !settings.otherHandMuted, { v -> state.updateSettings { it.copy(otherHandVolume = v) } }, { on -> state.updateSettings { it.copy(otherHandMuted = !on) } }) }
                item { VolumeRow(if (hasTeacher) "老师伴奏声部" else "老师伴奏声部（这首没有）", settings.teacherVolume, !settings.teacherMuted, { v -> state.updateSettings { it.copy(teacherVolume = v) } }, { on -> state.updateSettings { it.copy(teacherMuted = !on) } }) }
            }
        }
        SheetSection("记录")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = "回放上一遍", enabled = lastRecording != null && !busy, onClick = {
                        showOptions = false
                        replaying = lastRecording?.recording
                        activity = Activity.REPLAY
                    })
                }
                item { BasicComponent(title = "练习记录", endActions = { Text("${record.attempts.size} 遍", color = t.secondary, fontSize = 15.sp) }, onClick = { showOptions = false; showHistory = true }) }
            }
        }
    }

    HistorySheet(
        show = showHistory,
        attempts = record.attempts,
        measures = measures,
        onReplay = { a ->
            showHistory = false
            replaying = a.recording
            activity = Activity.REPLAY
        },
        onExport = { a ->
            exportBytes = SmfWriter.write(a.recording.orEmpty())
            exporter.launch("${piece?.name ?: "practice"}-${a.at}.mid")
        },
        onDismiss = { showHistory = false },
    )
}

/**
 * − ♩ 60 +, big enough to hit from the bench; steps along [TempoScale.stops]. Tapping the
 * readout toggles between 慢速 and 原速.
 */
@Composable
private fun SpeedControl(bpm: Int, scale: TempoScale, enabled: Boolean, compact: Boolean, onChange: (Int) -> Unit) {
    val t = LocalTokens.current
    val atTarget = bpm == scale.target
    val down = scale.down(bpm)
    val up = scale.up(bpm)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StepButton("−", { down?.let(onChange) }, enabled = enabled && down != null)
        Column(
            Modifier.widthIn(min = if (compact) 52.dp else 72.dp)
                .clickable(enabled = enabled) { onChange(if (atTarget) scale.slow else scale.target) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("♩ $bpm", color = if (atTarget) t.accent else t.ink, maxLines = 1,
                style = TextStyle(fontFamily = t.serif, fontWeight = t.figureWeight, fontSize = if (compact) 20.sp else 24.sp))
            if (!compact) Text(if (atTarget) "100% · 原速" else "${scale.percent(bpm)}% · 原速 ${scale.target}",
                color = if (atTarget) t.accent else t.secondary, fontSize = 12.sp, maxLines = 1)
        }
        StepButton("+", { up?.let(onChange) }, enabled = enabled && up != null)
    }
}
