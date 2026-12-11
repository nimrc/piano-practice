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
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.FollowEvent
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.TempoEvent
import com.nimrc.piano.practice.TempoFollower
import com.nimrc.piano.practice.WaitFollower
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

private fun builtIns(context: Context): List<BuiltInScore> {
    val json = context.assets.open("scores/index.json").bufferedReader().readText()
    val arr = JSONArray(json)
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        BuiltInScore(o.getString("file"), o.getString("title"), o.getString("zh"), o.getInt("bpm"))
    }
}

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment ?: "乐谱"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScoreScreen(state: AppState) {
    val context = LocalContext.current
    val settings by state.settings.collectAsStateWithLifecycle()
    val pieces = remember { builtIns(context) }
    var sourceName by rememberSaveable { mutableStateOf(pieces.first().zh) }
    var loaded by remember { mutableStateOf<LoadedScore?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val web = remember { ScoreWeb(context, onLoaded = { loaded = it; error = null }, onError = { error = it }) }
    DisposableEffect(web) {
        onDispose {
            state.audio.stopMetronome()
            web.destroy()
        }
    }

    fun load(name: String, xml: String) {
        sourceName = name
        loaded = null
        web.load(xml)
    }
    LaunchedEffect(Unit) {
        val p = pieces.firstOrNull { it.zh == sourceName } ?: pieces.first()
        load(p.zh, context.assets.open("scores/${p.file}").bufferedReader().readText())
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            displayName(context, uri) to MusicXml.decode(bytes)
        }.fold({ (name, xml) -> load(name, xml) }, { error = "打不开这个文件：${it.message}" })
    }

    var hands by rememberSaveable { mutableStateOf(HandSelection.BOTH) }
    var loopOn by rememberSaveable { mutableStateOf(false) }
    val measures = loaded?.measures ?: 1
    var loopRange by remember(loaded) { mutableStateOf(0 to minOf(3, measures - 1)) }
    var tempoMode by rememberSaveable { mutableStateOf(false) }
    val defaultBpm = loaded?.let { l ->
        pieces.firstOrNull { it.zh == sourceName }?.bpm?.toDouble() ?: l.quarterBpm.takeIf { it > 0 }
    }?.let { q -> (q * (loaded?.score?.beatUnit ?: 4) / 4).roundToInt() } ?: 80
    var bpm by remember(loaded) { mutableIntStateOf(defaultBpm) }
    var keyHint by rememberSaveable { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var wrongKey by remember { mutableStateOf<Int?>(null) }
    var countIn by remember { mutableStateOf<Int?>(null) }

    val loop = if (loopOn && measures > 1) loopRange.first..loopRange.second else null
    var restart by remember { mutableIntStateOf(0) }
    val follower = remember(loaded, hands, loop, tempoMode, restart) { loaded?.let { WaitFollower(it.score, hands, loop) } }
    var tempo by remember { mutableStateOf<TempoFollower?>(null) }

    fun label(m: Int) = midiLabel(m, settings.naming, settings.preferFlat)

    LaunchedEffect(follower) {
        running = false
        tempo = null
        web.clearMarks()
        wrongKey = null
        val f = follower ?: return@LaunchedEffect
        if (f.position >= 0) web.gotoStep(f.position)
        status = if (f.finished) "所选的手在这段没有音符" else if (tempoMode) "按「开始」后先数一小节预备拍" else "弹出光标处的音"
        version++
    }

    // Tempo mode: the metronome's audio clock drives the cursor.
    LaunchedEffect(running) {
        val l = loaded ?: return@LaunchedEffect
        if (!running) {
            state.audio.stopMetronome()
            countIn = null
            return@LaunchedEffect
        }
        val score = l.score
        val beatMs = 60_000.0 / bpm
        val t = TempoFollower(score, hands, loop, msPerWhole = beatMs * score.beatUnit)
        tempo = t
        web.clearMarks()
        state.audio.startMetronome(bpm.toDouble(), score.beatsPerBar, accent = true)
        while (running) {
            withFrameNanos { }
            val pos = state.audio.beatPositionAt(System.nanoTime()) ?: continue
            val beats = pos - score.beatsPerBar
            if (beats < 0) {
                countIn = ceil(-beats).toInt().coerceAtLeast(1)
                continue
            }
            countIn = null
            for (e in t.advanceTo(beats / score.beatUnit)) {
                when (e) {
                    is TempoEvent.Moved -> {
                        if (e.wrapped) web.clearMarks()
                        web.gotoStep(e.step)
                    }
                    is TempoEvent.Missed -> {
                        web.color(e.step, e.midis, AMBER)
                        web.tag(e.step, "missed", "漏" + e.midis.joinToString("") { label(it) })
                    }
                    else -> Unit
                }
            }
            version++
            if (t.finished) {
                running = false
                status = "完成：命中 ${t.hits}，漏弹 ${t.misses}，错音 ${t.wrongs}"
            }
        }
    }

    OnInput(state) { e ->
        if (e !is InputEvent.NoteOn) return@OnInput
        val l = loaded ?: return@OnInput
        if (tempoMode) {
            val t = tempo ?: return@OnInput
            if (!running) return@OnInput
            val pos = state.audio.beatPositionAt(e.timeNanos) ?: return@OnInput
            val beats = pos - l.score.beatsPerBar
            if (beats < -0.5) return@OnInput
            when (val r = t.onNoteOn(e.midi, beats / l.score.beatUnit)) {
                is TempoEvent.Hit -> {
                    web.color(r.step, listOf(r.midi), GREEN)
                    wrongKey = null
                    status = "${label(r.midi)} " + when {
                        abs(r.deviationMs) <= 40 -> "准"
                        r.deviationMs < 0 -> "快 ${abs(r.deviationMs).roundToInt()} ms"
                        else -> "慢 ${r.deviationMs.roundToInt()} ms"
                    }
                }
                is TempoEvent.Wrong -> {
                    web.tag(r.step, "wrong", "✗" + label(r.midi))
                    wrongKey = r.midi
                    status = "错音 ${label(r.midi)}"
                }
                else -> Unit
            }
            version++
            return@OnInput
        }
        val f = follower ?: return@OnInput
        when (val r = f.onNoteOn(e.midi)) {
            is FollowEvent.Partial -> {
                web.color(r.step, listOf(e.midi), GREEN)
                wrongKey = null
            }
            is FollowEvent.Advanced -> {
                web.color(r.from, listOf(e.midi), GREEN)
                if (r.wrapped) {
                    web.clearMarks()
                    status = "从第 ${(loop?.first ?: 0) + 1} 小节再来一遍"
                } else {
                    status = ""
                }
                web.gotoStep(r.to)
                wrongKey = null
            }
            is FollowEvent.Wrong -> {
                web.color(r.step, f.expected(r.step), RED)
                web.tag(r.step, "wrong", "✗" + label(r.midi))
                wrongKey = r.midi
                status = "错音 ${label(r.midi)}，应弹 ${f.remaining.sorted().joinToString(" ") { label(it) }}"
            }
            is FollowEvent.Finished -> {
                web.color(r.from, listOf(e.midi), GREEN)
                status = "弹完了！一次弹对 ${f.correctSteps} 处，错音 ${f.mistakes.size} 次"
                wrongKey = null
            }
            FollowEvent.Ignored -> Unit
        }
        version++
    }

    val f = remember(follower, version) { follower }
    val expected = if (!tempoMode && f != null && !f.finished) f.remaining else emptySet()
    val range = loaded?.score?.steps?.flatMap { s -> s.notes.map { it.midi } }?.let { all ->
        if (all.isEmpty()) null else (minOf(48, all.min() / 12 * 12))..(maxOf(84, (all.max() / 12 + 1) * 12))
    } ?: 36..84

    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            var menu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { menu = true }) { Text("曲目：$sourceName") }
                DropdownMenu(menu, { menu = false }) {
                    for (p in pieces) {
                        DropdownMenuItem(text = { Text("${p.zh} · ${p.title}") }, onClick = {
                            menu = false
                            load(p.zh, context.assets.open("scores/${p.file}").bufferedReader().readText())
                        })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("打开 MusicXML 文件（.musicxml / .xml / .mxl）…") }, onClick = {
                        menu = false
                        picker.launch(arrayOf("*/*"))
                    })
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterVertically)) {
                HandSelection.entries.forEachIndexed { i, h ->
                    SegmentedButton(hands == h, { hands = h }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(h.zh) }
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterVertically).width(260.dp)) {
                SegmentedButton(!tempoMode, { tempoMode = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("等待模式") }
                SegmentedButton(tempoMode, { tempoMode = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("按速度") }
            }
            FilterChip(loopOn, { loopOn = !loopOn }, label = { Text("循环小节") }, enabled = measures > 1)
            FilterChip(keyHint, { keyHint = !keyHint }, label = { Text("琴键提示") })
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (loopOn && measures > 1) {
                Column(Modifier.width(240.dp)) {
                    Text("第 ${loopRange.first + 1} – ${loopRange.second + 1} 小节", style = MaterialTheme.typography.labelMedium)
                    RangeSlider(
                        value = loopRange.first.toFloat()..loopRange.second.toFloat(),
                        onValueChange = { r -> loopRange = r.start.roundToInt() to r.endInclusive.roundToInt() },
                        valueRange = 0f..(measures - 1).toFloat(),
                        steps = (measures - 2).coerceAtLeast(0),
                    )
                }
            }
            if (tempoMode) {
                Column(Modifier.width(220.dp)) {
                    Text("速度 $bpm（每分钟 ${loaded?.score?.beatUnit ?: 4} 分音符）", style = MaterialTheme.typography.labelMedium)
                    Slider(bpm.toFloat(), { bpm = it.roundToInt() }, valueRange = 30f..240f, enabled = !running)
                }
                Button(onClick = { running = !running }, enabled = loaded != null) { Text(if (running) "停止" else "开始") }
            } else {
                OutlinedButton(onClick = {
                    follower?.skip()?.let { r -> if (r is FollowEvent.Advanced) web.gotoStep(r.to) }
                    version++
                }) { Text("跳过") }
                OutlinedButton(onClick = { restart++ }) { Text("从头开始") }
            }
            val t = tempo
            val text = when {
                countIn != null -> "预备 $countIn"
                error != null -> error!!
                loaded == null -> "正在加载乐谱…"
                tempoMode && t != null -> "命中 ${t.hits} · 漏弹 ${t.misses} · 错音 ${t.wrongs}   $status"
                f != null -> "错音 ${f.mistakes.size} 次   $status"
                else -> status
            }
            Text(
                text,
                Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold,
                color = if (wrongKey != null || error != null) Wrong else MaterialTheme.colorScheme.onSurface,
            )
        }
        AndroidView({ web.view }, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp))
        val marks = buildMap<Int, Color> {
            if (keyHint) expected.forEach { put(it, Color(0xFF9DB4FF)) }
            wrongKey?.let { put(it, Wrong) }
        }
        Keyboard(state, low = range.first, high = range.last, marks = marks, height = 112.dp)
    }
}
