package com.nimrc.piano.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.IntervalConfig
import com.nimrc.piano.practice.IntervalMode
import com.nimrc.piano.practice.IntervalQuestion
import com.nimrc.piano.practice.IntervalQuiz
import com.nimrc.piano.practice.IntervalResult
import com.nimrc.piano.ui.GrandStaff
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.NoteKind
import com.nimrc.piano.ui.StaffChord
import com.nimrc.piano.ui.Stats

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntervalScreen(state: AppState) {
    val settings by state.settings.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(IntervalMode.PLAY_SECOND) }
    var enabled by remember { mutableStateOf(Interval.BEGINNER) }
    var directions by remember { mutableStateOf(setOf(IntervalDirection.UP)) }
    var harmonic by rememberSaveable { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }
    val compact = LocalCompact.current
    val config = IntervalConfig(mode, enabled, directions, harmonic)
    val quiz = remember(config) { IntervalQuiz(config) }
    var version by remember { mutableIntStateOf(0) }
    var feedback by remember(quiz) { mutableStateOf<String?>(null) }
    var good by remember(quiz) { mutableStateOf(false) }
    var wrongKey by remember(quiz) { mutableStateOf<Int?>(null) }
    var solved by remember(quiz) { mutableStateOf<IntervalQuestion?>(null) }

    fun playQuestion(q: IntervalQuestion) {
        val pair = listOf(q.root.midi, q.second.midi)
        if (harmonic) state.playReference(pair, 1400.0) else state.playReference(pair, 800.0, 750.0)
    }

    fun onResult(r: IntervalResult?) {
        when (r) {
            is IntervalResult.Correct -> {
                good = true
                wrongKey = null
                solved = r.question
                feedback = "正确！${r.question.root.label(settings.naming)} → ${r.question.second.label(settings.naming)} 是${r.question.interval.zh}"
            }
            is IntervalResult.Wrong -> {
                good = false
                wrongKey = r.played
                feedback = when {
                    r.played != null -> "错音：${midiLabel(r.played, settings.naming, settings.preferFlat)}"
                    r.chosen != null -> "不是${r.chosen.zh}，" + if (mode == IntervalMode.EAR) "再听一次" else "再看一次"
                    else -> "再试一次"
                }
            }
            else -> Unit
        }
        version++
    }

    OnInput(state) { e -> if (e is InputEvent.NoteOn) onResult(quiz.onNote(e.midi)) }

    val q = remember(quiz, version) { quiz.question }
    LaunchedEffect(q, mode) { if (mode == IntervalMode.EAR) playQuestion(q) }

    val prompt = when (mode) {
        IntervalMode.PLAY_SECOND -> "从 ${q.root.label(settings.naming)} ${q.direction.zh}弹一个 ${q.interval.zh}"
        IntervalMode.NAME_SHOWN -> "谱上是什么音程？选出名称，或在键盘上弹出这两个音"
        IntervalMode.EAR -> "听两个音，判断音程"
    }
    val chords = buildList {
        solved?.let { s ->
            add(StaffChord(listOf(s.root, s.second), 0.02f, NoteKind.HIT, clef = s.clef))
        }
        when (mode) {
            IntervalMode.PLAY_SECOND -> {
                add(StaffChord(listOf(q.root), 0.3f, NoteKind.TARGET, clef = q.clef, label = q.root.label(settings.naming)))
                wrongKey?.let { add(StaffChord(listOf(SpelledNote.fromMidi(it, settings.preferFlat)), 0.55f, NoteKind.WRONG, clef = q.clef)) }
            }
            IntervalMode.NAME_SHOWN -> {
                if (harmonic) {
                    add(StaffChord(listOf(q.root, q.second), 0.4f, NoteKind.TARGET, clef = q.clef))
                } else {
                    add(StaffChord(listOf(q.root), 0.3f, NoteKind.TARGET, clef = q.clef))
                    add(StaffChord(listOf(q.second), 0.5f, NoteKind.TARGET, clef = q.clef))
                }
                wrongKey?.let { add(StaffChord(listOf(SpelledNote.fromMidi(it, settings.preferFlat)), 0.75f, NoteKind.WRONG, clef = q.clef)) }
            }
            IntervalMode.EAR -> Unit
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.width(if (compact) 360.dp else 480.dp)) {
                IntervalMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(mode == m, { mode = m }, SegmentedButtonDefaults.itemShape(i, IntervalMode.entries.size)) { Text(m.zh) }
                }
            }
            for (d in IntervalDirection.entries) {
                FilterChip(
                    d in directions,
                    { directions = if (d in directions && directions.size > 1) directions - d else directions + d },
                    label = { Text(d.zh) },
                )
            }
            if (compact) {
                OutlinedButton(onClick = { showRange = true }) { Text("音程范围 (${enabled.size})") }
            }
            if (mode != IntervalMode.PLAY_SECOND) {
                FilterChip(harmonic, { harmonic = !harmonic }, label = { Text(if (harmonic) "和声音程" else "旋律音程") })
            }
        }
        val rangeChips: @Composable () -> Unit = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (iv in Interval.entries) {
                    FilterChip(
                        iv in enabled,
                        { enabled = if (iv in enabled && enabled.size > 1) enabled - iv else enabled + iv },
                        label = { Text(iv.zh) },
                    )
                }
            }
        }
        if (compact) {
            if (showRange) {
                AlertDialog(
                    onDismissRequest = { showRange = false },
                    confirmButton = { TextButton(onClick = { showRange = false }) { Text("完成") } },
                    title = { Text("音程范围") },
                    text = { rangeChips() },
                )
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("音程范围", Modifier.padding(end = 6.dp), style = MaterialTheme.typography.labelMedium)
                rangeChips()
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Stats("正确" to "${quiz.correct}", "错误" to "${quiz.wrong}", "正确率" to percent(quiz.accuracy), "连对" to "${quiz.streak}")
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(prompt, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                feedback?.let { Text(it, color = if (good) Correct else Wrong) }
            }
            OutlinedButton(onClick = { playQuestion(q) }) { Text(if (mode == IntervalMode.EAR) "重播" else "听一听") }
            OutlinedButton(onClick = { quiz.nextQuestion(); solved = null; wrongKey = null; feedback = null; version++ }, Modifier.padding(start = 8.dp)) {
                Text("下一题")
            }
        }
        GrandStaff(
            chords,
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
            settings.showLandmarks,
            // The solved pair may sit on the other staff; keep the grand staff while it shows.
            only = if (compact && (solved == null || solved?.clef == q.clef)) q.clef else null,
        )
        if (mode != IntervalMode.PLAY_SECOND) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (iv in Interval.entries.filter { it in enabled }) {
                    Button(
                        onClick = { onResult(quiz.answer(iv)) },
                        colors = ButtonDefaults.buttonColors(),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.width(if (compact) 64.dp else 96.dp),
                    ) { Text(iv.zh, maxLines = 1) }
                }
            }
        }
        val marks = buildMap<Int, Color> {
            if (mode == IntervalMode.PLAY_SECOND) put(q.root.midi, Color(0xFF9DB4FF))
            wrongKey?.let { put(it, Wrong) }
        }
        // 听辨 is answered with the buttons; keys are ignored there.
        if (mode != IntervalMode.EAR) Keyboard(state, marks = marks, height = 120.dp)
    }
}
