package com.nimrc.piano.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.nimrc.piano.ui.TestTags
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.Piece
import com.nimrc.piano.R
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.AUTO_CHANNELS
import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.Channel
import com.nimrc.piano.practice.ElasticFollower
import com.nimrc.piano.practice.FollowEvent
import com.nimrc.piano.practice.FollowMode
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.HoldChecker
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
import com.nimrc.piano.score.MeasureNumbers
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.HandsWeb
import com.nimrc.piano.ui.isChineseLocale
import com.nimrc.piano.ui.labelRes
import com.nimrc.piano.ui.localizedLabel
import com.nimrc.piano.ui.localizedLine
import com.nimrc.piano.ui.localizedLoopPill
import com.nimrc.piano.ui.localizedMusicXmlMessage
import com.nimrc.piano.ui.localizedPhrase
import com.nimrc.piano.ui.localizedProgress
import com.nimrc.piano.ui.localizedProgressSpoken
import com.nimrc.piano.ui.localizedSpan
import com.nimrc.piano.ui.shortNameRes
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

private fun BuiltInScore.localizedName(isChinese: Boolean): String = if (isChinese) zh else title

private fun builtInPiece(context: Context, p: BuiltInScore) =
    Piece("builtin:${p.file}", p.localizedName(context.isChineseLocale()), context.assets.open("scores/${p.file}").bufferedReader().readText(), p.bpm)

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment ?: context.getString(R.string.score_default_name)

/** The pass in progress: its scorer, hold checker, and recording. Plain fields, not Compose state. */
private class PassTracker {
    var scorer: PassScorer? = null
    var recorder: Recorder? = null
    var holdChecker: HoldChecker? = null
    val scoredSteps = mutableSetOf<Int>()
    var holdAccompanied = false
    var timingStatusStep: Int? = null
    var skipping = false
    /** First measure tapped for a loop; the next tap on another measure sets the range. */
    var rangeStart: Int? = null
    /** True after two taps have set a range. The next tap then clears that range. */
    var tapRangeSet = false
    /** A cancelled loop leaves the cursor where it is and keeps the pass's marks. */
    var keepMarksNextRebuild = false
    /** Consumed once when constructing the next WaitFollower. */
    var pendingJumpMeasure: Int? = null
}

@Composable
fun ScoreScreen(state: AppState) {
    val context = LocalContext.current
    val settings by state.settings.collectAsStateWithLifecycle()
    val midi by state.midi.state.collectAsStateWithLifecycle()
    val t = LocalTokens.current
    val colorHit = t.correct.hex()
    val colorWrong = t.wrong.hex()
    val colorMissed = t.missed.hex()
    val pieces = remember { builtIns(context) }
    val piece by state.piece.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (state.piece.value == null) {
            val restored = state.loadSavedPiece { k ->
                val file = k.removePrefix("builtin:")
                pieces.firstOrNull { it.file == file }?.let { builtInPiece(context, it) }
            }
            state.setPiece(restored ?: builtInPiece(context, pieces.first()))
        }
    }

    var rawLoaded by remember {
        val xml = state.piece.value?.xml
        mutableStateOf(if (xml != null && xml == state.lastLoadedXml) state.lastLoadedScore else null)
    }
    var error by remember { mutableStateOf<String?>(null) }
    val web = remember {
        state.acquireScoreWeb(
            onLoaded = { rawLoaded = it; error = null },
            onError = { error = it },
        )
    }
    DisposableEffect(web) {
        onDispose {
            state.audio.stopMetronome()
            state.player.stopAll()
            state.releaseScoreWebCallbacks()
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
    LaunchedEffect(settings.scoreZoom) {
        val z = settings.scoreZoom / 100.0
        if (abs(web.zoom - z) > 1e-4) web.setZoom(z)
    }
    val compact = LocalCompact.current
    val activeBook by state.book.collectAsStateWithLifecycle()
    LaunchedEffect(settings.teacherShown) {
        web.setTeacherVisible(settings.teacherShown)
    }
    LaunchedEffect(compact) {
        // A landscape phone has no room for the score's own title; the top bar names the piece.
        web.setTitleShown(!compact)
    }
    LaunchedEffect(piece) {
        val p = piece ?: return@LaunchedEffect
        if (p.key != state.store.lastOpenedPieceKey) {
            state.store.lastOpenedPieceKey = p.key
        }
        val cached = state.loadScoreIfNeeded(web, p.xml)
        if (cached != null) {
            rawLoaded = cached
            error = null
        } else {
            rawLoaded = null
        }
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
            val xml = MusicXml.decode(bytes)
            val imported = state.store.importScore(name, xml)
            Piece(imported.key, imported.name, xml, imported.quarterBpm)
        }.fold({ state.setPiece(it) }, { error = context.getString(R.string.error_cannot_open_file, it.localizedMusicXmlMessage(context)) })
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

    val tracker = remember { PassTracker() }
    var handsChoice by rememberSaveable { mutableStateOf(HandSelection.BOTH) }
    val hands = if (oneHand) HandSelection.BOTH else handsChoice
    var loopOn by rememberSaveable(key) { mutableStateOf(false) }
    val measures = loaded?.score?.measureCount ?: 1
    val numbers = loaded?.numbers ?: MeasureNumbers()
    var loopRange by remember(loaded) {
        tracker.rangeStart = null
        tracker.tapRangeSet = false
        tracker.keepMarksNextRebuild = false
        tracker.pendingJumpMeasure = null
        mutableStateOf(0 to minOf(3, measures - 1))
    }
    var followMode by rememberSaveable { mutableStateOf(FollowMode.WAIT) }
    var keyHint by rememberSaveable { mutableStateOf(true) }
    var previewHands by rememberSaveable { mutableStateOf(false) }
    var activity by remember { mutableStateOf(Activity.IDLE) }
    var runId by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var statusMark by remember { mutableStateOf(Mark.INFO) }
    var timingStatusActive by remember { mutableStateOf(false) }
    // Shown instead of the default hint once the follower restarts (练难点 changes the loop, which restarts it).
    var nextStatus by remember { mutableStateOf<String?>(null) }
    var wrongKey by remember { mutableStateOf<Int?>(null) }
    var countIn by remember { mutableStateOf<Int?>(null) }
    var lastResult by remember(key) { mutableStateOf<PassResult?>(null) }
    var passedJustNow by remember(key) { mutableStateOf(false) }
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
                .onSuccess {
                    status = context.getString(R.string.score_exported_mid)
                    statusMark = Mark.INFO
                    timingStatusActive = false
                }
                .onFailure {
                    status = context.getString(R.string.score_export_failed, it.message.orEmpty())
                    statusMark = Mark.WRONG
                    timingStatusActive = false
                }
        }
    }

    val loop = if (loopOn && measures > 1) loopRange.first..loopRange.second else null
    var restart by remember { mutableIntStateOf(0) }
    val follower = remember(loaded, hands, loop, followMode, restart) {
        // A jump is for this rebuild only; later rebuilds go back to the range start.
        val jm = tracker.pendingJumpMeasure
        tracker.pendingJumpMeasure = null
        loaded?.let { l ->
            WaitFollower(
                l.score, hands, loop,
                toleranceMs = settings.timingTolerance.toleranceMs,
                holdFullBeats = settings.checkDuration,
                msPerWhole = msPerWhole,
            ).also { wf ->
                if (jm != null && (loop == null || jm in loop)) {
                    var guard = 0
                    while (!wf.finished && l.score.steps[wf.position].measure < jm && guard++ < l.score.steps.size) {
                        val prev = wf.position
                        wf.skip()
                        if (wf.position <= prev) break
                    }
                }
            }
        }
    }
    var tempo by remember { mutableStateOf<TempoFollower?>(null) }
    var elastic by remember { mutableStateOf<ElasticFollower?>(null) }
    var holdGen by remember { mutableIntStateOf(0) }

    fun label(m: Int) = midiLabel(m, settings.naming, settings.preferFlat)

    LaunchedEffect(follower, msPerWhole) { follower?.setMsPerWhole(msPerWhole) }
    LaunchedEffect(follower, settings.checkDuration, settings.timingTolerance) {
        follower?.setHoldFullBeats(settings.checkDuration)
        follower?.setToleranceMs(settings.timingTolerance.toleranceMs)
    }

    fun setStatus(text: String, mark: Mark = Mark.INFO, timingWarning: Boolean = false) {
        status = text
        statusMark = mark
        timingStatusActive = timingWarning
    }

    /** Saves the pass, applies the speed ladder and reports the result. */
    fun finishPass(strictTempo: Boolean, nanos: Long) {
        val sc = tracker.scorer ?: return
        val rec = tracker.recorder?.finish(nanos)
        val hc = tracker.holdChecker
        hc?.finish(nanos / 1e6)
        val holdAcc = hc?.holdAccuracy
        tracker.scorer = null
        tracker.recorder = null
        tracker.holdChecker = null
        if (sc.empty) return
        val r = sc.result(holdAcc)
        lastResult = r
        var msg = context.getString(R.string.score_pass_summary, r.localizedLine(context))
        val k = key
        if (k != null) {
            val attempt = Attempt(System.currentTimeMillis(), strictTempo, hands, loop, percent, bpm, r, rec)
            state.store.addAttempt(k, attempt)
            if (piece?.course != null && settings.pass.passes(attempt)) {
                passedJustNow = true
            }
            if (strictTempo && settings.autoSpeedUp) {
                val next = scale.next(bpm, r, complete = true, settings.ladder.passScore)
                if (next != bpm) {
                    setBpm(next)
                    msg += context.getString(if (next == targetBpm) R.string.score_speed_up_target else R.string.score_speed_up, next)
                } else if (bpm >= targetBpm && r.overall >= settings.ladder.passScore) {
                    msg += context.getString(R.string.score_reached_target)
                }
            }
        }
        setStatus(msg, Mark.CORRECT)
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
        tracker.scorer = if (followMode == FollowMode.WAIT) PassScorer(l.score, hands, loop, timed = false) else null
        tracker.recorder = null
        tracker.holdChecker = null
        tracker.scoredSteps.clear()
        tracker.holdAccompanied = false
        tracker.timingStatusStep = null
    }

    fun scoreStepOnce(step: Int) {
        val f = follower ?: return
        if (!tracker.scoredSteps.add(step)) return
        repeat(f.expected(step).size) { tracker.scorer?.hit() }
    }

    fun haltAccompaniment(nanos: Long) {
        state.player.stopAll()
        tracker.recorder?.cutAppNotes(nanos)
    }

    fun timingStatusVisible() = timingStatusActive

    fun onFollow(r: FollowEvent, midiNote: Int?, nanos: Long, velocity: Int = 0, wrapKeyToNewPass: Boolean = false) {
        val f = follower ?: return
        when (r) {
            is FollowEvent.Partial -> {
                midiNote?.let { web.color(r.step, listOf(it), colorHit) }
                wrongKey = null
            }
            is FollowEvent.Holding -> {
                web.color(r.step, f.expected(r.step), colorHit)
                accompanyWait(r.step, f.nextStudentStep(), nanos)
                tracker.holdAccompanied = true
                tracker.timingStatusStep = null
                setStatus(context.getString(R.string.score_hold))
                holdGen++
                wrongKey = null
            }
            is FollowEvent.Cut -> {
                haltAccompaniment(nanos)
                tracker.holdAccompanied = false
            }
            is FollowEvent.Advanced -> {
                if (!tracker.skipping) web.color(r.from, f.expected(r.from), colorHit)
                scoreStepOnce(r.from)
                // The step is over: stop what its hold started sounding — an early next key
                // or wrap key ends the hold before the written duration.
                if (tracker.holdAccompanied) {
                    haltAccompaniment(nanos)
                }
                if (!tracker.holdAccompanied && !f.holdFullBeats) {
                    accompanyWait(r.from, if (r.wrapped) null else r.to, nanos)
                }
                tracker.holdAccompanied = false
                web.gotoStep(r.to)
                if (!r.wrapped) tracker.recorder?.cursor(nanos, r.to)
                if (f.holding) holdGen++
                if (f.gateLocked) {
                    // A broken hold gate blocks later keys; keep 短了 visible until it is re-held.
                    setStatus(context.getString(R.string.score_short), Mark.WRONG, timingWarning = true)
                } else if (tracker.timingStatusStep == r.from) {
                    // Keep 短了 / 没同时按 until the next step passes.
                } else if (timingStatusVisible()) {
                    tracker.timingStatusStep = null
                    setStatus("")
                } else {
                    setStatus("")
                }
                if (r.wrapped) {
                    finishPass(strictTempo = false, nanos)
                    newWaitPass()
                    tracker.scoredSteps.clear()
                    web.clearMarks()
                    if (wrapKeyToNewPass) {
                        tracker.recorder = Recorder(nanos - 300_000_000L).also { rec ->
                            rec.cursor(nanos - 300_000_000L, r.to)
                            midiNote?.let { rec.on(nanos, it, velocity) }
                        }
                    }
                    status += "\n" + context.getString(R.string.score_loop_restart, numbers.localizedPhrase(context, loop?.first ?: 0))
                }
                wrongKey = null
            }
            is FollowEvent.Walked -> {
                web.gotoStep(r.step)
                tracker.recorder?.cursor(nanos, r.step)
            }
            is FollowEvent.Wrong -> {
                // Only the keys still owed are marked wrong: keys already struck stay green.
                val pending = if (r.step == f.position) f.remaining else f.expected(r.step)
                if (pending.isNotEmpty()) web.color(r.step, pending, colorWrong)
                web.tag(r.step, "wrong", "✗" + label(r.midi))
                tracker.scorer?.wrong(r.step)
                wrongKey = r.midi
                val want = pending.sorted().joinToString(" ") { label(it) }
                val msg = if (want.isEmpty()) {
                    context.getString(R.string.score_wrong_note, label(r.midi))
                } else {
                    context.getString(R.string.score_wrong_note_expected, label(r.midi), want)
                }
                setStatus(msg, Mark.WRONG)
            }
            is FollowEvent.Apart -> {
                web.color(r.step, f.expected(r.step), colorHit)
                web.tag(r.step, "wrong", context.getString(R.string.score_tag_not_together))
                tracker.scorer?.wrong(r.step)
                setStatus(context.getString(R.string.score_not_together), Mark.WRONG, timingWarning = true)
                tracker.timingStatusStep = r.step
                wrongKey = null
            }
            is FollowEvent.Short -> {
                web.color(r.step, f.expected(r.step), colorHit)
                web.tag(r.step, "wrong", context.getString(R.string.score_tag_short))
                tracker.scorer?.wrong(r.step)
                setStatus(context.getString(R.string.score_short), Mark.WRONG, timingWarning = true)
                tracker.timingStatusStep = r.step
                wrongKey = r.midi
            }
            is FollowEvent.SpanShort -> {
                web.tag(r.step, "wrong", context.getString(R.string.score_tag_short))
                tracker.scorer?.wrong(r.step)
                setStatus(context.getString(R.string.score_short), Mark.WRONG, timingWarning = true)
                tracker.timingStatusStep = r.step
                wrongKey = r.midi
            }
            is FollowEvent.Finished -> {
                if (!tracker.skipping) web.color(r.from, f.expected(r.from), colorHit)
                scoreStepOnce(r.from)
                if (!tracker.holdAccompanied && !f.holdFullBeats) accompanyWait(r.from, null, nanos)
                tracker.holdAccompanied = false
                finishPass(strictTempo = false, nanos)
                wrongKey = null
            }
            FollowEvent.Ignored -> Unit
        }
        version++
    }

    LaunchedEffect(follower, holdGen) {
        val f = follower ?: return@LaunchedEffect
        // A hold exists only in 等待 while idle. Stop before a tick if demo or replay has started.
        while (f.holding && activity == Activity.IDLE) {
            withFrameNanos { }
            if (activity != Activity.IDLE || !f.holding) break
            val now = System.nanoTime()
            for (e in f.tick(now / 1e6)) onFollow(e, null, now)
        }
    }

    LaunchedEffect(follower) {
        follower?.cancelHold()
        activity = Activity.IDLE
        tempo = null
        elastic = null
        if (tracker.keepMarksNextRebuild) {
            tracker.keepMarksNextRebuild = false
        } else {
            web.clearMarks()
        }
        wrongKey = null
        newWaitPass()
        val f = follower ?: return@LaunchedEffect
        if (f.cursor >= 0) web.gotoStep(f.cursor)
        setStatus(
            nextStatus ?: if (f.finished) {
                context.getString(R.string.score_no_notes_for_hand)
            } else {
                context.getString(
                    when (followMode) {
                        FollowMode.WAIT -> R.string.score_hint_wait
                        FollowMode.ELASTIC -> R.string.score_hint_elastic
                        FollowMode.TEMPO -> R.string.score_hint_tempo
                    },
                )
            },
        )
        nextStatus = null
        version++
    }

    // Stopping anything silences the app's notes and the metronome.
    LaunchedEffect(activity) {
        if (activity != Activity.IDLE && follower?.holding == true) {
            follower.cancelHold()
            haltAccompaniment(System.nanoTime())
            tracker.holdAccompanied = false
            holdGen++
        }
        if (activity == Activity.IDLE) {
            state.audio.stopMetronome()
            state.player.stopAll()
            countIn = null
            tracker.holdChecker = null
        } else if (activity == Activity.RUN) {
            passedJustNow = false
        }
    }

    // Tempo & Elastic modes: one pass per runId.
    LaunchedEffect(activity, runId) {
        if (activity != Activity.RUN) return@LaunchedEffect
        val l = loaded ?: return@LaunchedEffect
        val score = l.score
        val tol = settings.timingTolerance
        val mix = settings.mix
        web.clearMarks()
        tracker.holdChecker = if (settings.checkDuration) HoldChecker(score, hands, loop, msPerWhole = msPerWhole) else null

        if (followMode == FollowMode.ELASTIC) {
            val ef = ElasticFollower(score, hands, loop, msPerWhole = msPerWhole, toleranceMs = tol.toleranceMs)
            elastic = ef
            tempo = null
            tracker.scorer = PassScorer(score, hands, loop, timed = true, fullCreditMs = tol.fullCreditMs, toleranceMs = tol.toleranceMs)
            val startNanos = System.nanoTime()
            tracker.recorder = Recorder(startNanos)
            val queue = NoteQueue(playNotes(score, hands, loop, AUTO_CHANNELS))
            var lastNanos = startNanos
            var announcedStall = false
            score.stepsIn(loop).firstOrNull()?.index?.let {
                web.gotoStep(it)
                tracker.recorder?.cursor(startNanos, it)
            }
            setStatus(context.getString(R.string.score_elastic_running))
            while (true) {
                withFrameNanos { }
                val now = System.nanoTime()
                val dtWhole = ((now - lastNanos) / 1e6 / msPerWhole).coerceIn(0.0, 0.25)
                lastNanos = now
                val events = ef.advanceBy(dtWhole)
                for (n in queue.due(ef.virtualElapsed)) {
                    val vel = mix.velocity(n.channel) ?: continue
                    val on = now
                    val off = now + (n.duration * msPerWhole * GATE * 1e6).toLong()
                    state.player.note(n.midi, vel, on, off)
                    tracker.recorder?.on(on, n.midi, vel, n.channel)
                    tracker.recorder?.off(off, n.midi, n.channel)
                }
                for (e in events) {
                    if (e is TempoEvent.Moved) {
                        web.gotoStep(e.step)
                        tracker.recorder?.cursor(now, e.step)
                    }
                }
                if (ef.stalled) {
                    if (!announcedStall && wrongKey == null) {
                        setStatus(context.getString(R.string.score_elastic_waiting))
                        announcedStall = true
                    }
                } else {
                    announcedStall = false
                }
                version++
                if (ef.finished) {
                    finishPass(strictTempo = false, now)
                    if (loop != null) runId++ else activity = Activity.IDLE
                    break
                }
            }
            return@LaunchedEffect
        }

        // Strict tempo mode: the metronome's audio clock drives the cursor and the accompaniment.
        val tf = TempoFollower(score, hands, loop, msPerWhole = msPerWhole, toleranceMs = tol.toleranceMs)
        tempo = tf
        elastic = null
        tracker.scorer = PassScorer(score, hands, loop, timed = true, fullCreditMs = tol.fullCreditMs, toleranceMs = tol.toleranceMs)
        tracker.recorder = null
        val count = score.beatsIn(score.firstMeasure(loop))
        val downbeats = score.downbeats(loop)
        val queue = NoteQueue(playNotes(score, hands, loop, AUTO_CHANNELS))
        state.audio.startMetronome(bpm.toDouble(), count, accent = true) { b -> if (b < count) b == 0L else (b - count) in downbeats }
        // Put the cursor on the first step before the count-in, so the score scrolls to the
        // same readable position as 等待 and 弹性 while the count-in runs.
        score.stepsIn(loop).firstOrNull()?.index?.let { web.gotoStep(it) }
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
            for (e in tf.advanceTo(elapsed)) {
                when (e) {
                    is TempoEvent.Moved -> {
                        web.gotoStep(e.step)
                        tracker.recorder?.cursor(now, e.step)
                    }
                    is TempoEvent.Missed -> {
                        web.color(e.step, e.midis, colorMissed)
                        web.tag(e.step, "missed", context.getString(R.string.score_tag_missed, e.midis.joinToString("") { label(it) }))
                        tracker.scorer?.missed(e.step, e.midis.size)
                    }
                    else -> Unit
                }
            }
            version++
            if (tf.finished) {
                state.audio.stopMetronome()
                finishPass(strictTempo = true, now)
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
        setStatus(context.getString(R.string.score_demo_running, bpm))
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
        setStatus(context.getString(R.string.score_demo_finished))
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
        setStatus(context.getString(R.string.score_replay_running))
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
        setStatus(context.getString(R.string.score_replay_finished))
        activity = Activity.IDLE
        restart++
    }

    OnInput(state) { e ->
        val l = loaded ?: return@OnInput
        if (activity == Activity.DEMO || activity == Activity.REPLAY) return@OnInput
        if (e is InputEvent.NoteOff) {
            tracker.recorder?.off(e.timeNanos, e.midi)
            if (followMode == FollowMode.WAIT) {
                follower?.let { f ->
                    for (ev in f.onNoteOff(e.midi, e.timeNanos / 1e6)) onFollow(ev, e.midi, e.timeNanos)
                }
            } else if (followMode == FollowMode.ELASTIC) {
                elastic?.onNoteOff(e.midi)
            }
            if (activity == Activity.RUN && followMode != FollowMode.WAIT) {
                tracker.holdChecker?.onNoteOff(e.midi, e.timeNanos / 1e6)?.let { early ->
                    setStatus(context.getString(R.string.score_long_note_released_early, label(early.midi)), Mark.MISSED)
                    version++
                }
            }
            return@OnInput
        }
        if (e !is InputEvent.NoteOn) return@OnInput
        if (followMode != FollowMode.WAIT) {
            if (activity != Activity.RUN) return@OnInput
            val events: List<TempoEvent>
            if (followMode == FollowMode.TEMPO) {
                val tf = tempo ?: return@OnInput
                val count = l.score.beatsIn(l.score.firstMeasure(loop))
                val pos = state.audio.beatPositionAt(e.timeNanos) ?: return@OnInput
                val beats = pos - count
                if (beats < -0.5) return@OnInput
                tracker.recorder?.on(e.timeNanos, e.midi, e.velocity)
                events = listOfNotNull(tf.onNoteOn(e.midi, beats / l.score.beatUnit))
            } else {
                val ef = elastic ?: return@OnInput
                tracker.recorder?.on(e.timeNanos, e.midi, e.velocity)
                events = ef.onNoteOn(e.midi, e.timeNanos / 1e6)
            }
            for (r in events) {
                when (r) {
                    is TempoEvent.Hit -> {
                        web.color(r.step, listOf(r.midi), colorHit)
                        tracker.scorer?.hit(r.deviationMs)
                        tracker.holdChecker?.onNoteOn(r.step, r.midi, e.timeNanos / 1e6)
                        wrongKey = null
                        val onTime = abs(r.deviationMs) <= settings.timingTolerance.fullCreditMs
                        val hitMsg = when {
                            onTime -> context.getString(R.string.score_hit_on_time, label(r.midi))
                            r.deviationMs < 0 -> context.getString(R.string.score_hit_early, label(r.midi), abs(r.deviationMs).roundToInt())
                            else -> context.getString(R.string.score_hit_late, label(r.midi), r.deviationMs.roundToInt())
                        }
                        setStatus(hitMsg, if (onTime) Mark.CORRECT else Mark.INFO)
                    }
                    is TempoEvent.Wrong -> {
                        web.tag(r.step, "wrong", "✗" + label(r.midi))
                        tracker.scorer?.wrong(r.step)
                        wrongKey = r.midi
                        setStatus(context.getString(R.string.score_wrong_note, label(r.midi)), Mark.WRONG)
                    }
                    is TempoEvent.Apart -> {
                        web.tag(r.step, "wrong", context.getString(R.string.score_tag_not_together))
                        tracker.scorer?.wrong(r.step)
                        setStatus(context.getString(R.string.score_not_together), Mark.WRONG, timingWarning = true)
                    }
                    else -> Unit
                }
            }
            version++
            return@OnInput
        }
        val f = follower ?: return@OnInput
        val startPos = f.position
        val finishedBefore = f.finished
        val holdingBefore = f.holding
        val events = f.onNoteOn(e.midi, e.timeNanos / 1e6)
        val wrapping = events.any { it is FollowEvent.Advanced && it.wrapped }
        // Early-window wrap key, or an early wrap key after a short, belongs to the new pass.
        val wrapKeyToNewPass = wrapping && holdingBefore
        if (!wrapKeyToNewPass) {
            val ignored = events.size == 1 && events[0] == FollowEvent.Ignored
            if (tracker.recorder == null && !finishedBefore && !ignored) {
                tracker.recorder = Recorder(e.timeNanos - 300_000_000L).also { it.cursor(e.timeNanos - 300_000_000L, startPos) }
            }
            if (!ignored || tracker.recorder != null) tracker.recorder?.on(e.timeNanos, e.midi, e.velocity)
        }
        for (ev in events) onFollow(ev, e.midi, e.timeNanos, e.velocity, wrapKeyToNewPass)
    }

    val f = remember(follower, version) { follower }
    val expected = if (followMode == FollowMode.WAIT && f != null && !f.finished && activity == Activity.IDLE) f.remaining else emptySet()
    val measureNow = if (followMode == FollowMode.WAIT && f != null && loaded != null) {
        loaded.score.steps.getOrNull(f.cursor)?.measure ?: if (f.finished) loaded.score.steps.lastOrNull()?.measure else null
    } else null
    val progressText = if (measureNow != null && measures > 1) numbers.localizedProgress(context, measureNow, measures) else null
    val loopPillText = if (loopOn && measures > 1) numbers.localizedLoopPill(context, loopRange.first, loopRange.second) else null
    val range = loaded?.score?.steps?.flatMap { s -> s.notes.filter { it.hand != com.nimrc.piano.practice.Hand.TEACHER }.map { it.midi } }?.let { all ->
        if (all.isEmpty()) null else (minOf(48, all.min() / 12 * 12))..(maxOf(84, (all.max() / 12 + 1) * 12))
    } ?: 36..84
    val busy = activity != Activity.IDLE
    val hasTeacher = loaded?.score?.hasTeacher == true
    val shownResult = lastResult ?: record.attempts.lastOrNull()?.result
    val lastRecording = record.attempts.lastOrNull { it.recording != null }
    val kbHidden = isKeyboardHidden(compact, midi.connected != null)
    val imports = remember(storeVersion) { state.store.listImports() }

    LaunchedEffect(robot, previewHands, followMode, activity, loaded, f?.position) {
        if (robot != null && previewHands && followMode == FollowMode.WAIT && activity == Activity.IDLE) {
            val step = f?.position?.let { loaded?.score?.steps?.getOrNull(it) }
            if (step != null) robot.seek(step.time)
        }
    }

    fun setLoop(lo: Int, hi: Int) {
        tracker.rangeStart = lo
        tracker.pendingJumpMeasure = null
        if (loopRange == (lo to hi)) return
        loopRange = lo to hi
    }

    fun cancelLoop(leaveAt: Int) {
        if (!loopOn) return
        tracker.rangeStart = null
        tracker.tapRangeSet = false
        tracker.pendingJumpMeasure = leaveAt.coerceIn(0, (measures - 1).coerceAtLeast(0))
        tracker.keepMarksNextRebuild = true
        loopOn = false
    }

    fun setLoopOn(on: Boolean) {
        if (on) {
            tracker.rangeStart = null
            tracker.tapRangeSet = false
            loopOn = true
        } else if (loopOn) {
            val at = if (followMode == FollowMode.WAIT) (measureNow ?: loopRange.first) else loopRange.first
            cancelLoop(at)
        }
    }

    /**
     * Tap a measure: the first tap picks the start, the second one loops the span between them.
     * Any tap once a range is set clears it. The first tap puts the cursor on that measure;
     * completing a range starts at its first measure regardless of tap order, so the loop
     * always plays from the beginning. Selection stays silent.
     */
    fun measureTap(raw: Int) {
        // 等待 stays idle, so its taps still land. A running 按速度 or 弹性 pass does not.
        if (loaded == null || measures <= 1 || activity != Activity.IDLE) return
        val m = raw.coerceIn(0, measures - 1)
        setStatus("")
        nextStatus = ""
        if (tracker.tapRangeSet && loopOn && loopRange.first < loopRange.second) {
            cancelLoop(m)
            return
        }
        val a = tracker.rangeStart
        if (a != null) {
            if (a == m) {
                tracker.rangeStart = null
                if (loopOn) {
                    cancelLoop(m)
                } else {
                    tracker.pendingJumpMeasure = m
                    restart++
                }
                return
            }
            val lo = minOf(a, m)
            val hi = maxOf(a, m)
            tracker.rangeStart = lo
            // No jump here: the range's own start is where the loop should begin,
            // whichever endpoint was tapped first.
            setLoop(lo, hi)
            tracker.tapRangeSet = lo < hi
            if (!loopOn) loopOn = true
            return
        }
        // First tap selects that single measure right away: the heatmap outlines it and the
        // cursor sits on it, so the picked measure is always visible before the second tap.
        tracker.rangeStart = m
        tracker.tapRangeSet = false
        val sameLoop = loopOn && loopRange == (m to m)
        loopRange = m to m
        tracker.pendingJumpMeasure = m
        if (sameLoop) restart++ else loopOn = true
    }

    SideEffect {
        web.onMeasureTap = { rawM -> measureTap(rawM) }
    }

    var showPieces by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }

    fun skip() {
        val fl = follower ?: return
        fl.cancelHold()
        if (!fl.finished) {
            val step = fl.position
            tracker.scorer?.missed(step, fl.expected(step).size)
            tracker.scoredSteps += step
        }
        tracker.skipping = true
        onFollow(fl.skip(), null, System.nanoTime())
        tracker.skipping = false
    }

    fun hardSpot() {
        val same = record.attempts.filter { it.hands == hands }.ifEmpty { record.attempts }
        val m = hardestMeasure(same.map { it.result.measureErrors })
        if (m == null) {
            setStatus(context.getString(R.string.score_hard_spot_none))
        } else {
            nextStatus = context.getString(R.string.score_hard_spot_set, numbers.localizedPhrase(context, m))
            tracker.pendingJumpMeasure = null
            tracker.rangeStart = m
            tracker.tapRangeSet = false
            val sameLoop = loopOn && loopRange == (m to m)
            loopRange = m to m
            if (sameLoop) restart++ else loopOn = true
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
                        piece?.name ?: stringResource(R.string.score_pick_piece),
                        onClick = { showPieces = true },
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = if (compact) 260.dp else 360.dp),
                        icon = COUIIcons.Music,
                        enabled = !busy,
                    )
                    piece?.course?.let { (book, ci) ->
                        if (!tight) {
                            SoftPill(null, { state.openCourse(book, ci - 1) }, desc = stringResource(R.string.score_prev_piece), icon = COUIIcons.ChevronBackward, enabled = !busy && ci > 0)
                            SoftPill(null, { state.openCourse(book, ci + 1) }, desc = stringResource(R.string.score_next_piece), icon = COUIIcons.ChevronForward, enabled = !busy && ci + 1 < state.course(book).size)
                        }
                    }
                    SpeedControl(bpm, scale, enabled = !busy, compact = compact) { setBpm(it) }
                }
                when (activity) {
                    Activity.DEMO -> PrimaryPill(stringResource(R.string.score_stop_demo), { activity = Activity.IDLE }, icon = COUIIcons.Pause, accent = true)
                    Activity.REPLAY -> PrimaryPill(stringResource(R.string.score_stop_replay), { activity = Activity.IDLE }, icon = COUIIcons.Pause, accent = true)
                    else -> if (followMode != FollowMode.WAIT) {
                        PrimaryPill(
                            stringResource(if (activity == Activity.RUN) R.string.action_stop else R.string.action_start),
                            { activity = if (activity == Activity.RUN) Activity.IDLE else Activity.RUN },
                            icon = if (activity == Activity.RUN) COUIIcons.Pause else COUIIcons.Play,
                            enabled = loaded != null,
                        )
                    } else {
                        PrimaryPill(
                            stringResource(if (tight) R.string.score_restart_short else R.string.score_restart),
                            { tracker.pendingJumpMeasure = null; restart++ },
                            icon = COUIIcons.Refresh,
                            enabled = loaded != null,
                        )
                    }
                }
                if (!busy) SoftPill(if (tight) null else stringResource(R.string.score_demo), { activity = Activity.DEMO }, icon = COUIIcons.Play, enabled = loaded != null, desc = stringResource(R.string.score_demo))
                SoftPill(null, { showOptions = true }, icon = COUIIcons.More, desc = stringResource(R.string.score_options_title))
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
                Text(stringResource(if (piece?.hand == com.nimrc.piano.practice.Hand.LEFT) R.string.hand_left_piece else R.string.hand_right_piece), color = t.secondary, fontSize = 16.sp)
            } else {
                // Left, both, right: in the order the hands sit on the keyboard.
                val order = listOf(HandSelection.LEFT, HandSelection.BOTH, HandSelection.RIGHT)
                Segments(order.map { stringResource(it.labelRes) }, order.indexOf(hands), { handsChoice = order[it] }, Modifier.width(if (compact) 184.dp else 184.dp), enabled = !busy)
            }
            val tf = tempo
            val ef = elastic
            val (text, mark) = when {
                error != null -> error!! to Mark.WRONG
                loaded == null -> stringResource(R.string.score_loading) to Mark.INFO
                wrongKey != null -> status to Mark.WRONG
                else -> status to statusMark
            }
            Box(Modifier.weight(1f).testTag(TestTags.FEEDBACK_LINE)) {
                val c = countIn
                if (c != null) {
                    Title(stringResource(R.string.score_count_in, c), size = if (compact) 30.sp else 44.sp, color = t.accent)
                } else {
                    FeedbackLine(text.lineSequence().first(), mark, size = if (compact) 18.sp else 24.sp)
                }
            }
            if (measureNow != null && progressText != null) {
                Text(
                    progressText,
                    modifier = Modifier
                        .testTag(TestTags.SCORE_PROGRESS)
                        .semantics { contentDescription = numbers.localizedProgressSpoken(context, measureNow, measures) },
                    color = t.secondary,
                    fontSize = if (compact) 14.sp else 16.sp,
                    maxLines = 1,
                )
            }
            if (loopPillText != null) {
                SoftPill(
                    loopPillText,
                    { setLoopOn(false) },
                    Modifier.testTag(TestTags.LOOP_PILL),
                    enabled = !busy,
                )
            }
            val nextCourse = piece?.course?.takeIf { passedJustNow && it.index + 1 < state.course(it.book).size }
            if (nextCourse != null && !busy) {
                SoftPill(
                    stringResource(R.string.score_next_piece_pill),
                    { state.openCourse(nextCourse.book, nextCourse.index + 1) },
                    Modifier.testTag(TestTags.NEXT_PIECE_PILL),
                )
            }
            if (followMode == FollowMode.TEMPO && tf != null && activity == Activity.RUN && !compact) {
                Figure("${tf.hits}", stringResource(R.string.score_stat_hits), size = 28.sp, color = t.correct)
                Figure("${tf.misses}", stringResource(R.string.score_stat_misses), size = 28.sp, color = t.missed)
                Figure("${tf.wrongs}", stringResource(R.string.score_stat_wrongs), size = 28.sp, color = t.wrong)
            } else if (followMode == FollowMode.ELASTIC && ef != null && activity == Activity.RUN && !compact) {
                Figure("${ef.hits}", stringResource(R.string.score_stat_hits), size = 28.sp, color = t.correct)
                Figure("${ef.hesitations}", stringResource(R.string.score_stat_hesitations), size = 28.sp, color = t.missed)
                Figure("${ef.wrongs}", stringResource(R.string.score_stat_wrongs), size = 28.sp, color = t.wrong)
            } else if (shownResult != null && loaded != null) {
                if (!compact) {
                    Figure("${shownResult.pitch}", stringResource(R.string.score_stat_pitch), size = 28.sp)
                    shownResult.rhythm?.let { Figure("$it", stringResource(R.string.score_stat_rhythm), size = 28.sp) }
                }
                Figure("${shownResult.overall}", stringResource(R.string.score_stat_overall), size = if (compact) 22.sp else 28.sp, color = t.accent)
                Heatmap(
                    shownResult.measureErrors.take(measures),
                    loop,
                    onPick = { m -> measureTap(m) },
                    Modifier.widthIn(max = if (compact) 240.dp else 360.dp),
                    numbers = numbers,
                )
            }
        }
        // The score stays sharp: no glass over it, ever.
        val scoreStateDesc = if (loaded == null) stringResource(R.string.score_loading_state) else stringResource(R.string.score_total_bars_state, numbers.total(measures))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = {
                    (web.view.parent as? ViewGroup)?.removeView(web.view)
                    web.view
                },
                modifier = Modifier
                    .testTag(TestTags.SCORE_WEB)
                    .semantics { stateDescription = scoreStateDesc }
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(t.radiusCard.coerceAtMost(22.dp))),
            )
            // Shown during the demo or Wait-mode hand preview, where it was last put; otherwise the page stays loaded but unseen.
            val showRobot = activity == Activity.DEMO || (previewHands && followMode == FollowMode.WAIT && activity == Activity.IDLE)
            robot?.let { r ->
                RobotHandsWindow(r, showRobot, compact, settings.handsPlace) { p -> state.updateSettings { it.copy(handsPlace = p) } }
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

    val isZh = context.isChineseLocale()
    val piecesBook = piece?.course?.book ?: activeBook
    val courseEntries = remember(piecesBook) { state.course(piecesBook) }
    val currentKey = piece?.key
    val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.65f).dp.coerceIn(240.dp, 520.dp)
    GlassSheet(
        show = showPieces,
        title = stringResource(piecesBook.shortNameRes),
        onDismiss = { showPieces = false },
        scrollable = false,
        endAction = { SoftPill(stringResource(R.string.action_done), { showPieces = false }) },
    ) {
        val courseListState = rememberLazyListState()
        LaunchedEffect(showPieces, piecesBook) {
            if (showPieces && currentKey != null) {
                val idx = courseEntries.indexOfFirst { it.storeKey == currentKey }
                if (idx >= 0) courseListState.scrollToItem((idx - 2).coerceAtLeast(0))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(sheetHeight)) {
            val leftWidth = (maxWidth * 0.36f).coerceIn(150.dp, 280.dp)
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(leftWidth)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(R.string.score_section_imported_short), Modifier.padding(horizontal = 14.dp, vertical = 6.dp), color = t.secondary, fontSize = 13.sp)
                    for (imp in imports) {
                        val selected = currentKey == imp.key
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) t.accent.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable {
                                        val xml = state.store.loadImportedXml(imp.key)
                                        if (xml != null) {
                                            state.setPiece(Piece(imp.key, imp.name, xml, imp.quarterBpm))
                                        } else {
                                            error = context.getString(R.string.error_imported_score_gone)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(imp.name, color = t.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            SoftPill(stringResource(R.string.action_delete), { state.store.deleteImport(imp.key) })
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { picker.launch(arrayOf("*/*")) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(stringResource(R.string.score_import_button), color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(stringResource(R.string.score_section_builtin), Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp), color = t.secondary, fontSize = 13.sp)
                    for (p in pieces) {
                        val selected = currentKey == "builtin:${p.file}"
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) t.accent.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { state.setPiece(builtInPiece(context, p)) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(p.localizedName(isZh), color = t.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Box(Modifier.width(1.dp).fillMaxHeight().background(t.hairline))

                LazyColumn(
                    state = courseListState,
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(courseEntries, key = { _, e -> e.storeKey }) { idx, e ->
                        val selected = e.storeKey == currentKey
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) t.accent.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { state.openCourse(piecesBook, idx) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "${idx + 1}",
                                Modifier.width(26.dp),
                                color = t.secondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.End,
                            )
                            Text(e.localizedLabel(isZh), Modifier.weight(1f), color = t.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (selected) {
                                Text("✓", color = t.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    GlassSheet(showOptions, stringResource(R.string.score_options_title), { showOptions = false }) {
        SheetSection(stringResource(R.string.score_section_mode))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    val modeSummary = stringResource(
                        when (followMode) {
                            FollowMode.WAIT -> R.string.score_follow_mode_wait_summary
                            FollowMode.ELASTIC -> R.string.score_follow_mode_elastic_summary
                            FollowMode.TEMPO -> R.string.score_follow_mode_tempo_summary
                        },
                    )
                    BasicComponent(title = stringResource(R.string.score_follow_mode_title), summary = modeSummary, endActions = {
                        Segments(
                            FollowMode.entries.map { stringResource(it.labelRes) },
                            followMode.ordinal,
                            {
                                followMode = FollowMode.entries[it]
                                tracker.pendingJumpMeasure = null
                                tracker.rangeStart = null
                                tracker.tapRangeSet = false
                            },
                            Modifier.width(240.dp),
                            enabled = !busy,
                        )
                    })
                }
                if (followMode == FollowMode.TEMPO) {
                    item {
                        SwitchPreference(
                            settings.autoSpeedUp,
                            { v -> state.updateSettings { it.copy(autoSpeedUp = v) } },
                            stringResource(R.string.score_auto_speed_up),
                            summary = stringResource(R.string.score_auto_speed_up_summary, settings.ladder.passScore),
                        )
                    }
                }
                if (followMode == FollowMode.WAIT) {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.score_skip_note),
                            summary = stringResource(R.string.score_skip_note_summary),
                            enabled = !busy,
                            onClick = { skip(); showOptions = false },
                        )
                    }
                }
            }
        }
        SheetSection(stringResource(R.string.score_section_loop))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    SwitchPreference(
                        loopOn,
                        { setLoopOn(it) },
                        stringResource(R.string.score_loop_measures),
                        summary = if (loopOn && measures > 1) numbers.localizedSpan(context, loopRange.first, loopRange.second, dash = " – ") else null,
                        enabled = measures > 1 && !busy,
                    )
                }
                if (loopOn && measures > 1) {
                    item {
                        BasicComponent(bottomAction = {
                            RangeSlider(
                                value = loopRange.first.toFloat()..loopRange.second.toFloat(),
                                onValueChange = { r -> setLoop(r.start.roundToInt(), r.endInclusive.roundToInt()) },
                                valueRange = 0f..(measures - 1).toFloat(),
                                steps = (measures - 2).coerceAtLeast(0),
                                enabled = !busy,
                            )
                        }) { Text(stringResource(R.string.score_loop_slider_hint), color = t.secondary, fontSize = 14.sp) }
                    }
                }
                item {
                    BasicComponent(
                        title = stringResource(R.string.score_hard_spot),
                        summary = stringResource(R.string.score_hard_spot_summary),
                        enabled = !busy && record.attempts.isNotEmpty(),
                        onClick = {
                            hardSpot()
                            showOptions = false
                        },
                    )
                }
            }
        }
        SheetSection(stringResource(R.string.score_section_hints))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    SwitchPreference(
                        keyHint,
                        { keyHint = it },
                        stringResource(R.string.score_key_hint),
                        summary = stringResource(if (kbHidden) R.string.score_key_hint_hidden_summary else R.string.score_key_hint_summary),
                        enabled = !kbHidden,
                    )
                }
                if (robot != null && followMode == FollowMode.WAIT) {
                    item {
                        SwitchPreference(
                            previewHands,
                            { previewHands = it },
                            stringResource(R.string.score_preview_hands),
                            summary = stringResource(R.string.score_preview_hands_summary),
                        )
                    }
                }
            }
        }
        if (hasTeacher) {
            SheetSection(stringResource(R.string.score_section_teacher))
            PaperCard(padding = 0.dp) {
                CardListGroup {
                    item {
                        SwitchPreference(settings.teacherShown, { v ->
                            state.updateSettings { it.copy(teacherShown = v) }
                        }, stringResource(R.string.score_teacher_show))
                    }
                    item {
                        VolumeRow(stringResource(R.string.score_teacher_sound), settings.teacherVolume, settings.teacherSound, { v -> state.updateSettings { it.copy(teacherVolume = v) } }, { on -> state.updateSettings { it.copy(teacherSound = on) } })
                    }
                }
            }
        }
        SheetSection(stringResource(R.string.score_section_accompaniment))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { VolumeRow(stringResource(R.string.score_other_hand_volume), settings.otherHandVolume, !settings.otherHandMuted, { v -> state.updateSettings { it.copy(otherHandVolume = v) } }, { on -> state.updateSettings { it.copy(otherHandMuted = !on) } }) }
            }
        }
        SheetSection(stringResource(R.string.score_section_history))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = stringResource(R.string.score_replay_last), enabled = lastRecording != null && !busy, onClick = {
                        showOptions = false
                        replaying = lastRecording?.recording
                        activity = Activity.REPLAY
                    })
                }
                item {
                    BasicComponent(
                        title = stringResource(R.string.score_history_title),
                        endActions = { Text(stringResource(R.string.score_history_count, record.attempts.size), color = t.secondary, fontSize = 15.sp) },
                        onClick = { showOptions = false; showHistory = true },
                    )
                }
            }
        }
    }

    HistorySheet(
        show = showHistory,
        attempts = record.attempts,
        measures = measures,
        numbers = numbers,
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
        StepButton("−", { down?.let(onChange) }, Modifier.testTag(TestTags.SPEED_DOWN), enabled = enabled && down != null)
        Column(
            Modifier.testTag(TestTags.SPEED_READOUT)
                .widthIn(min = if (compact) 52.dp else 72.dp)
                .clickable(enabled = enabled) { onChange(if (atTarget) scale.slow else scale.target) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("♩ $bpm", color = if (atTarget) t.accent else t.ink, maxLines = 1,
                style = TextStyle(fontFamily = t.serif, fontWeight = t.figureWeight, fontSize = if (compact) 20.sp else 24.sp))
            if (!compact) Text(
                if (atTarget) stringResource(R.string.score_speed_at_target) else stringResource(R.string.score_speed_below_target, scale.percent(bpm), scale.target),
                color = if (atTarget) t.accent else t.secondary,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        StepButton("+", { up?.let(onChange) }, Modifier.testTag(TestTags.SPEED_UP), enabled = enabled && up != null)
    }
}
