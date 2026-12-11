package com.nimrc.piano.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.practice.Rhythm
import com.nimrc.piano.practice.RhythmHit
import com.nimrc.piano.practice.TapTempo
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.SettingSwitch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun MetronomeScreen(state: AppState) {
    var bpm by rememberSaveable { mutableIntStateOf(80) }
    var beats by rememberSaveable { mutableIntStateOf(4) }
    var unit by rememberSaveable { mutableIntStateOf(4) }
    var accent by rememberSaveable { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var detect by rememberSaveable { mutableStateOf(true) }
    var subdivision by rememberSaveable { mutableIntStateOf(1) }
    val tap = remember { TapTempo() }
    val compact = LocalCompact.current
    var position by remember { mutableDoubleStateOf(-1.0) }
    val hits = remember { mutableStateListOf<RhythmHit>() }

    LaunchedEffect(running) {
        if (running) {
            state.audio.startMetronome(bpm.toDouble(), beats, accent)
            hits.clear()
        } else {
            state.audio.stopMetronome()
            position = -1.0
        }
    }
    LaunchedEffect(bpm, beats, accent) {
        if (running) state.audio.updateMetronome(bpm.toDouble(), beats, accent)
    }
    DisposableEffect(Unit) { onDispose { state.audio.stopMetronome() } }
    LaunchedEffect(running) {
        while (running) {
            withFrameNanos { position = state.audio.beatPositionAt(System.nanoTime()) ?: -1.0 }
        }
    }

    OnInput(state) { e ->
        if (!running || !detect || e !is InputEvent.NoteOn) return@OnInput
        val pos = state.audio.beatPositionAt(e.timeNanos) ?: return@OnInput
        if (pos < -0.5) return@OnInput
        hits += Rhythm.deviation(pos, Rhythm.beatMs(bpm.toDouble()), subdivision)
        while (hits.size > 12) hits.removeAt(0)
    }

    val beatIndex = if (position >= 0) Math.floorMod(floor(position).toLong(), beats.toLong()).toInt() else -1
    val phase = if (position >= 0) position - floor(position) else 1.0

    Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().weight(1f).padding(if (compact) 12.dp else 20.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$bpm", fontSize = if (compact) 48.sp else 72.sp, fontWeight = FontWeight.Bold)
                Text(" BPM", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                Text("$beats/$unit", fontSize = if (compact) 28.sp else 40.sp, fontWeight = FontWeight.SemiBold)
                Button(onClick = { running = !running }, modifier = Modifier.padding(start = 16.dp).width(120.dp).height(52.dp)) {
                    Text(if (running) "停止" else "开始", fontSize = 20.sp)
                }
            }
            Slider(
                value = bpm.toFloat(),
                onValueChange = { bpm = it.roundToInt() },
                valueRange = TapTempo.MIN_BPM.toFloat()..TapTempo.MAX_BPM.toFloat(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in listOf(-5, -1, 1, 5)) {
                    OutlinedButton(onClick = { bpm = (bpm + d).coerceIn(TapTempo.MIN_BPM, TapTempo.MAX_BPM) }) {
                        Text(if (d > 0) "+$d" else "$d")
                    }
                }
                FilledTonalButton(onClick = { tap.tap(System.currentTimeMillis())?.let { bpm = it } }) { Text("Tap") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("每小节")
                OutlinedButton(onClick = { beats = (beats - 1).coerceAtLeast(1) }) { Text("−") }
                Text("$beats 拍", Modifier.width(48.dp))
                OutlinedButton(onClick = { beats = (beats + 1).coerceAtMost(12) }) { Text("+") }
                Text("以")
                SingleChoiceSegmentedButtonRow {
                    listOf(2, 4, 8).forEachIndexed { i, u ->
                        SegmentedButton(unit == u, { unit = u }, SegmentedButtonDefaults.itemShape(i, 3)) { Text("$u 分") }
                    }
                }
                Text("为一拍")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((b, u) in listOf(2 to 4, 3 to 4, 4 to 4, 6 to 8)) {
                    FilterChip(beats == b && unit == u, { beats = b; unit = u }, label = { Text("$b/$u") })
                }
            }
            SettingSwitch("首拍重音", accent) { accent = it }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until beats) {
                    val on = i == beatIndex
                    val fresh = on && phase < 0.25
                    val size = if (i == 0 && accent) 40.dp else 32.dp
                    Box(
                        Modifier.size(size).clip(CircleShape).background(
                            when {
                                fresh && i == 0 && accent -> MaterialTheme.colorScheme.tertiary
                                fresh -> MaterialTheme.colorScheme.primary
                                on -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    )
                }
            }
            SettingSwitch("节奏检测（比较按键和拍点）", detect) { detect = it }
            if (detect) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("对齐到")
                    SingleChoiceSegmentedButtonRow {
                        listOf(1 to "每拍", 2 to "半拍", 4 to "1/4 拍").forEachIndexed { i, (s, label) ->
                            SegmentedButton(subdivision == s, { subdivision = s }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                        }
                    }
                }
                val last = hits.lastOrNull()
                Text(
                    last?.verdict ?: if (running) "跟着拍子弹任意键" else "开始节拍器后弹键",
                    fontSize = if (compact) 28.sp else 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        last == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        abs(last.deviationMs) <= Rhythm.ON_TIME_MS -> Correct
                        abs(last.deviationMs) <= 60 -> MaterialTheme.colorScheme.tertiary
                        else -> Wrong
                    },
                )
                if (hits.isNotEmpty()) {
                    val mean = hits.map { it.deviationMs }.average()
                    val spread = hits.map { abs(it.deviationMs) }.average()
                    Text("最近 ${hits.size} 次：平均 ${if (mean < 0) "快" else "慢"} ${abs(mean).roundToInt()} ms，平均偏差 ${spread.roundToInt()} ms")
                    DeviationStrip(hits)
                }
            }
        }
    }
    Keyboard(state, low = 48, high = 72, height = 110.dp)
    }
}

@Composable
private fun DeviationStrip(hits: List<RhythmHit>) {
    // Each press as a dot: left of center is early, right is late, ±150 ms at the edges.
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(60.dp)) {
        val mid = size.width / 2
        drawLine(androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.geometry.Offset(mid, 0f), androidx.compose.ui.geometry.Offset(mid, size.height), 2f)
        hits.forEachIndexed { i, h ->
            val x = mid + (h.deviationMs / 150.0).coerceIn(-1.0, 1.0).toFloat() * (mid - 10)
            val y = size.height * (i + 1) / (hits.size + 1)
            val c = if (abs(h.deviationMs) <= Rhythm.ON_TIME_MS) Correct else if (h.deviationMs < 0) androidx.compose.ui.graphics.Color(0xFF2F5BD3) else Wrong
            drawCircle(c, 6f * density / 2, androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}
