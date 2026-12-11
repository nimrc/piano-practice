package com.nimrc.piano.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.nimrc.piano.practice.WaitFollower
import com.nimrc.piano.practice.hardestMeasure
import com.nimrc.piano.practice.nextTempoPercent
import com.nimrc.piano.practice.playNotes
import com.nimrc.piano.practice.waitAccompaniment
import com.nimrc.piano.score.LoadedScore
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.ScoreWeb
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

data class BuiltInScore(val file: String, val title: String, val zh: String, val bpm: Int)

private const val GREEN = "#2e9e5b"
private const val RED = "#d64545"
private const val AMBER = "#b0721a"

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScoreScreen(state: AppState) {
    val context = LocalContext.current
    val settings by state.settings.collectAsStateWithLifecycle()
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
    var percent by remember(key) { mutableIntStateOf(key?.let { state.store.piece(it).tempoPercent } ?: settings.ladder.start) }
    fun setPercent(p: Int) {
        percent = p.coerceIn(20, 150)
        key?.let { state.store.setTempoPercent(it, percent) }
    }
    val beatUnit = loaded?.score?.beatUnit ?: 4
    val targetQuarter = piece?.quarterBpm?.toDouble() ?: loaded?.quarterBpm?.takeIf { it > 0 } ?: 80.0
    val targetBpm = (targetQuarter * beatUnit / 4).roundToInt()
    val bpm = (targetBpm * percent / 100.0).roundToInt().coerceIn(20, 300)
    val msPerWhole = 60_000.0 / bpm * beatUnit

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
                val next = nextTempoPercent(percent, r, complete = true, settings.ladder)
                if (next != percent) {
                    setPercent(next)
                    msg += "  → 速度提到 $next%"
                } else if (percent >= settings.ladder.max && r.overall >= settings.ladder.passScore) {
                    msg += "  ✓ 已达目标速度"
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
                midi?.let { web.color(r.step, listOf(it), GREEN) }
                tracker.scorer?.hit()
                wrongKey = null
            }
            is FollowEvent.Advanced -> {
                midi?.let { web.color(r.from, listOf(it), GREEN); tracker.scorer?.hit() }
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
                web.color(r.step, f.expected(r.step), RED)
                web.tag(r.step, "wrong", "✗" + label(r.midi))
                tracker.scorer?.wrong(r.step)
                wrongKey = r.midi
                status = "错音 ${label(r.midi)}，应弹 ${f.remaining.sorted().joinToString(" ") { label(it) }}"
            }
            is FollowEvent.Finished -> {
                midi?.let { web.color(r.from, listOf(it), GREEN); tracker.scorer?.hit() }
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
                        web.color(e.step, e.midis, AMBER)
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
                    web.color(r.step, listOf(r.midi), GREEN)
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

    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            var menu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !busy) { Text("曲目：${piece?.name ?: ""}") }
                DropdownMenu(menu, { menu = false }) {
                    for (p in pieces) {
                        DropdownMenuItem(text = { Text("${p.zh} · ${p.title}") }, onClick = {
                            menu = false
                            state.piece.value = builtInPiece(context, p)
                        })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("打开 MusicXML 文件（.musicxml / .xml / .mxl）…") }, onClick = {
                        menu = false
                        picker.launch(arrayOf("*/*"))
                    })
                }
            }
            piece?.courseIndex?.let { ci ->
                Row(Modifier.align(Alignment.CenterVertically)) {
                    TextButton(onClick = { state.openBeyer(ci - 1) }, enabled = !busy && ci > 0) { Text("‹ 上一条") }
                    TextButton(onClick = { state.openBeyer(ci + 1) }, enabled = !busy && ci + 1 < state.beyer.size) { Text("下一条 ›") }
                }
            }
            if (oneHand) {
                Text(
                    if (piece?.hand == com.nimrc.piano.practice.Hand.LEFT) "左手曲" else "右手曲",
                    Modifier.align(Alignment.CenterVertically),
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterVertically)) {
                    HandSelection.entries.forEachIndexed { i, h ->
                        SegmentedButton(hands == h, { handsChoice = h }, SegmentedButtonDefaults.itemShape(i, 3), enabled = !busy) { Text(h.zh) }
                    }
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterVertically).width(240.dp)) {
                SegmentedButton(!tempoMode, { tempoMode = false }, SegmentedButtonDefaults.itemShape(0, 2), enabled = !busy) { Text("等待模式") }
                SegmentedButton(tempoMode, { tempoMode = true }, SegmentedButtonDefaults.itemShape(1, 2), enabled = !busy) { Text("按速度") }
            }
            FilterChip(loopOn, { loopOn = !loopOn }, label = { Text("循环小节") }, enabled = measures > 1 && !busy)
            FilterChip(keyHint, { keyHint = !keyHint }, label = { Text("琴键提示") })
            if (hasTeacher) {
                FilterChip(settings.showTeacher, {
                    val v = !settings.showTeacher
                    state.updateSettings { it.copy(showTeacher = v) }
                    web.setTeacherVisible(v)
                }, label = { Text("显示老师声部") })
            }
            SoundMenu(settings, hasTeacher, state::updateSettings)
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (loopOn && measures > 1) {
                Column(Modifier.width(220.dp)) {
                    Text("第 ${loopRange.first + 1} – ${loopRange.second + 1} 小节", style = MaterialTheme.typography.labelMedium)
                    RangeSlider(
                        value = loopRange.first.toFloat()..loopRange.second.toFloat(),
                        onValueChange = { r -> loopRange = r.start.roundToInt() to r.endInclusive.roundToInt() },
                        valueRange = 0f..(measures - 1).toFloat(),
                        steps = (measures - 2).coerceAtLeast(0),
                        enabled = !busy,
                    )
                }
            }
            Column(Modifier.width(220.dp)) {
                Text("速度 $percent%（$bpm / $targetBpm，${beatUnit} 分音符）", style = MaterialTheme.typography.labelMedium)
                Slider(percent.toFloat(), { percent = (it / 5).roundToInt() * 5 }, valueRange = 30f..120f,
                    onValueChangeFinished = { setPercent(percent) }, enabled = !busy)
            }
            if (tempoMode) {
                FilterChip(settings.autoSpeedUp, { state.updateSettings { it.copy(autoSpeedUp = !it.autoSpeedUp) } },
                    label = { Text("渐进提速 +${settings.ladder.step}%") }, modifier = Modifier.align(Alignment.CenterVertically))
                Button(
                    onClick = { activity = if (activity == Activity.RUN) Activity.IDLE else Activity.RUN },
                    enabled = loaded != null && (activity == Activity.IDLE || activity == Activity.RUN),
                    modifier = Modifier.align(Alignment.CenterVertically),
                ) { Text(if (activity == Activity.RUN) "停止" else "开始") }
            } else {
                OutlinedButton(onClick = {
                    val fl = follower ?: return@OutlinedButton
                    if (!fl.finished) tracker.scorer?.missed(fl.position, fl.remaining.size)
                    onFollow(fl.skip(), null, System.nanoTime())
                }, enabled = !busy, modifier = Modifier.align(Alignment.CenterVertically)) { Text("跳过") }
                OutlinedButton(onClick = { restart++ }, enabled = !busy, modifier = Modifier.align(Alignment.CenterVertically)) { Text("从头开始") }
            }
            OutlinedButton(
                onClick = { activity = if (activity == Activity.DEMO) Activity.IDLE else Activity.DEMO },
                enabled = loaded != null && (activity == Activity.IDLE || activity == Activity.DEMO),
                modifier = Modifier.align(Alignment.CenterVertically),
            ) { Text(if (activity == Activity.DEMO) "停止示范" else "示范") }
            OutlinedButton(
                onClick = {
                    if (activity == Activity.REPLAY) {
                        activity = Activity.IDLE
                    } else {
                        replaying = lastRecording?.recording
                        activity = Activity.REPLAY
                    }
                },
                enabled = (lastRecording != null && activity == Activity.IDLE) || activity == Activity.REPLAY,
                modifier = Modifier.align(Alignment.CenterVertically),
            ) { Text(if (activity == Activity.REPLAY) "停止回放" else "回放上一遍") }
            OutlinedButton(onClick = {
                val same = record.attempts.filter { it.hands == hands }.ifEmpty { record.attempts }
                val m = hardestMeasure(same.map { it.result.measureErrors })
                if (m == null) {
                    status = "最近几遍没有错误，换个地方练吧"
                } else {
                    loopOn = true
                    loopRange = m to m
                    nextStatus = "练难点：最近几遍第 ${m + 1} 小节错得最多，已设成循环"
                }
            }, enabled = !busy && record.attempts.isNotEmpty(), modifier = Modifier.align(Alignment.CenterVertically)) { Text("练难点") }
            TextButton(onClick = { showHistory = true }, modifier = Modifier.align(Alignment.CenterVertically)) {
                Text("记录 ${record.attempts.size}")
            }
        }
        // Fixed height: a status that wraps must not resize the score, which would re-render it and drop the marks.
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val t = tempo
            val text = when {
                countIn != null -> "预备 $countIn"
                error != null -> error!!
                loaded == null -> "正在加载乐谱…"
                tempoMode && t != null && activity == Activity.RUN -> "命中 ${t.hits} · 漏弹 ${t.misses} · 错音 ${t.wrongs}   $status"
                else -> status
            }
            Text(
                text,
                Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold,
                color = if (wrongKey != null || error != null) Wrong else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (shownResult != null && loaded != null) {
                Heatmap(shownResult.measureErrors.take(measures), loop, onPick = { m ->
                    if (!busy) {
                        loopOn = true
                        loopRange = m to m
                    }
                }, Modifier.weight(1f, fill = false))
            }
        }
        AndroidView({ web.view }, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp))
        val marks = buildMap<Int, Color> {
            if (keyHint) expected.forEach { put(it, Color(0xFF9DB4FF)) }
            playing.forEach { put(it, Color(0xFF8FD3A8)) }
            wrongKey?.let { put(it, Wrong) }
        }
        Keyboard(state, low = range.first, high = range.last, marks = marks, height = 112.dp)
    }

    if (showHistory) {
        HistoryDialog(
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
}
