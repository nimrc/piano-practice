package com.nimrc.piano.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.PassResult
import com.nimrc.piano.practice.heatLevel
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.PaperCard
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.TestTags
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** One line of a pass result: the two scores and how far off the beat. */
fun resultLine(r: PassResult): String = buildString {
    append("音准 ${r.pitch}")
    r.rhythm?.let { append(" · 节奏 $it") }
    r.holdAccuracy?.let { append(" · 保持 $it%") }
    append(" · 总分 ${r.overall}")
    append("（漏 ${r.misses} 错 ${r.wrongs}")
    r.meanAbsDeviationMs?.let { append("，平均偏差 $it ms") }
    append("）")
}

/**
 * Errors per measure; tapping one loops that measure. The ramp runs from paper to the wrong colour in one hue,
 * and every cell prints its count, so it reads without telling colours apart.
 */
@Composable
fun Heatmap(errors: List<Int>, loop: IntRange?, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    Row(
        modifier.testTag(TestTags.HEATMAP).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        errors.forEachIndexed { m, e ->
            val level = heatLevel(e)
            val fill = lerp(t.chip, t.wrong, listOf(0f, 0.3f, 0.6f, 0.95f)[level])
            val shape = RoundedCornerShape(6.dp)
            Column(
                Modifier
                    .testTag(TestTags.heatmapCell(m))
                    .size(48.dp)
                    .clip(shape)
                    .background(fill)
                    .then(if (loop != null && m in loop) Modifier.border(2.5.dp, t.accent, shape) else Modifier)
                    .clickable { onPick(m) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val ink = if (level >= 2) Color.White else t.ink
                Text("${m + 1}", fontSize = 11.sp, lineHeight = 12.sp, color = ink.copy(alpha = 0.75f))
                Text(if (e > 0) "$e" else "·", fontSize = 16.sp, lineHeight = 17.sp, color = ink, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Volume and mute for one accompaniment part. */
@Composable
fun VolumeRow(title: String, volume: Int, on: Boolean, onVolume: (Int) -> Unit, onToggle: (Boolean) -> Unit) {
    val t = LocalTokens.current
    BasicComponent(
        title = title,
        endActions = {
            Text(if (on) "$volume" else "静音", Modifier.width(44.dp), color = t.secondary, fontSize = 15.sp)
            Switch(on, onToggle)
        },
        bottomAction = {
            Slider(volume.toFloat(), { onVolume(it.roundToInt()) }, Modifier.fillMaxWidth(), valueRange = 0f..100f, enabled = on, showKeyPoints = false)
        },
    )
}

/** Every saved pass of the piece, newest first, with replay and .mid export. */
@Composable
fun HistorySheet(
    show: Boolean,
    attempts: List<Attempt>,
    measures: Int,
    onReplay: (Attempt) -> Unit,
    onExport: (Attempt) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = LocalTokens.current
    val fmt = remember { SimpleDateFormat("M/d HH:mm", Locale.getDefault()) }
    GlassSheet(show, "练习记录（${attempts.size} 遍）", onDismiss) {
        if (attempts.isEmpty()) {
            Text("还没有记录。弹完一遍后会自动保存。", Modifier.padding(16.dp), color = t.secondary, fontSize = 16.sp)
        }
        for (a in attempts.asReversed().take(60)) {
            PaperCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val modeText = when {
                            a.tempoMode -> "按速度 ${a.percent}%"
                            a.result.rhythm != null -> "弹性 ${a.percent}%"
                            else -> "等待模式"
                        }
                        Text(
                            "${fmt.format(Date(a.at))} · $modeText · ${a.hands.zh}" +
                                (a.loop?.let { " · 第 ${it.first + 1}–${it.last + 1} 小节" } ?: ""),
                            color = t.secondary,
                            fontSize = 13.sp,
                        )
                        Text(resultLine(a.result), color = t.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (a.recording != null) {
                        SoftPill("回放", { onReplay(a) })
                        SoftPill(".mid", { onExport(a) }, Modifier.padding(start = 6.dp))
                    }
                }
                Heatmap(a.result.measureErrors.take(measures), a.loop, onPick = {}, Modifier.padding(top = 8.dp))
            }
        }
    }
}
