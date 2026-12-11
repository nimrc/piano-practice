package com.nimrc.piano.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nimrc.piano.Settings
import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.PassResult
import com.nimrc.piano.practice.heatLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val HEAT = listOf(Color(0xFFE6F2EA), Color(0xFFFFE08A), Color(0xFFF5A05A), Color(0xFFD64545))

/** One line of a pass result: the two scores and how far off the beat. */
fun resultLine(r: PassResult): String = buildString {
    append("音准 ${r.pitch}")
    r.rhythm?.let { append(" · 节奏 $it") }
    append(" · 总分 ${r.overall}")
    append("（漏 ${r.misses} 错 ${r.wrongs}")
    r.meanAbsDeviationMs?.let { append("，平均偏差 $it ms") }
    append("）")
}

/** Errors per measure as coloured cells; tapping one loops that measure. */
@Composable
fun Heatmap(errors: List<Int>, loop: IntRange?, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        errors.forEachIndexed { m, e ->
            val inLoop = loop != null && m in loop
            Column(
                Modifier
                    .size(width = 26.dp, height = 32.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(HEAT[heatLevel(e)])
                    .then(if (inLoop) Modifier.border(2.dp, Color(0xFF2F5BD3), RoundedCornerShape(4.dp)) else Modifier)
                    .clickable { onPick(m) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Measure number on top, error count below.
                Text("${m + 1}", fontSize = 9.sp, lineHeight = 10.sp, color = Color(0xFF55605A))
                Text(if (e > 0) "$e" else "·", fontSize = 11.sp, lineHeight = 12.sp, color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Volume and mute for the other hand and the teacher part. */
@Composable
fun SoundMenu(settings: Settings, hasTeacher: Boolean, onChange: ((Settings) -> Settings) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("伴奏音量") }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.width(320.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("单手练习时 App 弹另一只手", style = MaterialTheme.typography.labelLarge)
                VolumeRow(settings.otherHandVolume, !settings.otherHandMuted,
                    { v -> onChange { it.copy(otherHandVolume = v) } }, { on -> onChange { it.copy(otherHandMuted = !on) } })
                HorizontalDivider()
                Text(if (hasTeacher) "老师伴奏声部" else "老师伴奏声部（这首没有）", style = MaterialTheme.typography.labelLarge)
                VolumeRow(settings.teacherVolume, !settings.teacherMuted,
                    { v -> onChange { it.copy(teacherVolume = v) } }, { on -> onChange { it.copy(teacherMuted = !on) } })
            }
        }
    }
}

@Composable
private fun VolumeRow(volume: Int, on: Boolean, onVolume: (Int) -> Unit, onToggle: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(volume.toFloat(), { onVolume(it.roundToInt()) }, Modifier.weight(1f), valueRange = 0f..100f, enabled = on)
        Text(if (on) "$volume" else "静音", Modifier.width(44.dp).padding(start = 6.dp))
        Switch(on, onToggle)
    }
}

/** Every saved pass of the piece, newest first, with replay and .mid export. */
@Composable
fun HistoryDialog(
    attempts: List<Attempt>,
    measures: Int,
    onReplay: (Attempt) -> Unit,
    onExport: (Attempt) -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = remember { SimpleDateFormat("M/d HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        title = { Text("练习记录（${attempts.size} 遍）") },
        text = {
            if (attempts.isEmpty()) {
                Text("还没有记录。弹完一遍后会自动保存。")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(attempts.asReversed()) { a ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${fmt.format(Date(a.at))} · ${if (a.tempoMode) "按速度 ${a.percent}%" else "等待模式"} · ${a.hands.zh}" +
                                            (a.loop?.let { " · 第 ${it.first + 1}–${it.last + 1} 小节" } ?: ""),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Text(resultLine(a.result), fontWeight = FontWeight.SemiBold)
                                }
                                if (a.recording != null) {
                                    TextButton(onClick = { onReplay(a) }) { Text("回放") }
                                    TextButton(onClick = { onExport(a) }) { Text(".mid") }
                                }
                            }
                            Heatmap(a.result.measureErrors.take(measures), a.loop, onPick = {})
                        }
                    }
                }
            }
        },
    )
}
