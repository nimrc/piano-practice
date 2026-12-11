package com.nimrc.piano.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.course.BeyerEntry
import com.nimrc.piano.course.BeyerIndex
import com.nimrc.piano.course.Progress
import com.nimrc.piano.course.Status
import com.nimrc.piano.course.currentEntry
import com.nimrc.piano.course.progressOf

private val STATUS_COLOR = mapOf(
    Status.NOT_STARTED to Color(0xFFE4E4E4),
    Status.PRACTICING to Color(0xFFFFE08A),
    Status.PASSED to Color(0xFFBFE5CB),
)

/** 拜厄 Op.101: every exercise from index.json with its progress; tapping one opens it in 跟弹. */
@Composable
fun BeyerScreen(state: AppState, onOpen: () -> Unit) {
    val entries = state.beyer
    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("谱子还没导入", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text("没有找到 ${BeyerIndex.PATH}，或者里面没有练习。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val settings by state.settings.collectAsStateWithLifecycle()
    val version by state.store.version.collectAsStateWithLifecycle()
    val course = remember(version) { state.store.course(BeyerIndex.COURSE) }
    val progress = remember(version, settings.pass) {
        entries.mapIndexed { i, e -> progressOf(i, state.store.piece(e.storeKey), course, settings.pass) }
    }
    val current = currentEntry(entries, course) { progress[it] }
    val passed = progress.count { it.status == Status.PASSED }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val groups = remember(entries) { BeyerIndex.groups(entries) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        val i = current ?: return@LaunchedEffect
        list.scrollToItem(groups.indexOfFirst { g -> g.second.any { it.index == i } }.coerceAtLeast(0))
    }

    fun open(i: Int) {
        if (state.openBeyer(i)) onOpen() else error = "打不开 ${entries[i].file}"
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("拜厄钢琴基本教程 Op.101", fontWeight = FontWeight.SemiBold)
                Text(
                    "已过关 $passed / ${entries.size} · 过关标准：${if (settings.pass.requireBothHands) "双手、" else ""}" +
                        "${settings.pass.percent}% 速度、总分 ≥ ${settings.pass.score}（设置里可改）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { Text(it, color = Wrong) }
            }
            OutlinedButton(onClick = { picking = true }) { Text("已学到…") }
            Button(onClick = { current?.let(::open) }, enabled = current != null) {
                Text(current?.let { "继续：${entries[it].label}" } ?: "全部过关")
            }
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            items(groups, key = { g -> g.second.first().value.id }) { (number, members) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    if (members.size > 1) {
                        Text(
                            if (number == null) "预备练习" else "第 $number 条",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        )
                    }
                    members.forEach { (i, e) -> EntryRow(e, progress[i], i == current) { open(i) } }
                }
            }
        }
    }

    if (picking) {
        LearnedDialog(
            entries = entries,
            learnedThrough = course.learnedThrough,
            onPick = { i ->
                state.store.saveCourse(BeyerIndex.COURSE, course.copy(learnedThrough = i))
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun EntryRow(e: BeyerEntry, p: Progress, current: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        tonalElevation = if (current) 3.dp else 0.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text((if (current) "▶ " else "") + e.label, Modifier.width(150.dp), fontWeight = FontWeight.SemiBold)
            Text("${e.key} · ${e.time} · ♩=${e.bpm}", Modifier.width(130.dp), style = MaterialTheme.typography.bodySmall)
            Column(Modifier.weight(1f)) {
                Text(e.focus ?: "", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                val tags = listOfNotNull(
                    if (e.teacherPart) "老师伴奏" else null,
                    when (e.studentHand) {
                        com.nimrc.piano.practice.Hand.LEFT -> "左手曲"
                        com.nimrc.piano.practice.Hand.RIGHT -> "右手曲"
                        else -> null
                    },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(p.bestScore?.let { "最高 $it 分" } ?: "", Modifier.width(80.dp), style = MaterialTheme.typography.bodySmall)
            Text(if (p.manual) "手动标记" else p.bestPercent?.let { "速度 $it%" } ?: "", Modifier.width(80.dp), style = MaterialTheme.typography.bodySmall)
            Text(
                p.status.zh,
                Modifier.clip(RoundedCornerShape(10.dp)).background(STATUS_COLOR.getValue(p.status)).padding(horizontal = 10.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** 已学到第 N 条: everything up to the chosen entry counts as passed. */
@Composable
private fun LearnedDialog(entries: List<BeyerEntry>, learnedThrough: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        dismissButton = { TextButton(onClick = { onPick(-1) }) { Text("清除标记") } },
        title = { Text("已学到哪一条？") },
        text = {
            Column {
                Text("选中的这一条和它前面的都会标成已过关。", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(entries.size) { i ->
                        Text(
                            (if (i <= learnedThrough) "✓ " else "    ") + entries[i].label,
                            Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 8.dp),
                            fontWeight = if (i == learnedThrough) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
    )
}
