package com.nimrc.piano.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseEntry
import com.nimrc.piano.course.CourseGroup
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.course.Progress
import com.nimrc.piano.course.Status
import com.nimrc.piano.course.currentEntry
import com.nimrc.piano.course.missingLine
import com.nimrc.piano.course.practiceLine
import com.nimrc.piano.course.progressOf
import com.nimrc.piano.course.resultLine
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.Figure
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.LocalChrome
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.PaperCard
import com.nimrc.piano.ui.PrimaryPill
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.Touch
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Play
import kotlinx.coroutines.launch

/** Shape first, colour second: ✓ passed, ◐ practising, ○ not started. */
private val Status.glyph get() = when (this) {
    Status.PASSED -> "✓"
    Status.PRACTICING -> "◐"
    Status.NOT_STARTED -> "○"
}

/** 教程: the chosen book's pieces from its index.json with their progress; tapping one opens it in 跟弹. */
@Composable
fun CourseScreen(state: AppState, onOpen: () -> Unit) {
    val t = LocalTokens.current
    val chrome = LocalChrome.current
    val book by state.book.collectAsStateWithLifecycle()
    val entries = remember(book) { state.course(book) }
    val settings by state.settings.collectAsStateWithLifecycle()
    val version by state.store.version.collectAsStateWithLifecycle()
    val course = remember(version, book) { state.store.course(book.id) }
    val progress = remember(version, settings.pass, entries) {
        entries.mapIndexed { i, e -> progressOf(i, state.store.piece(e.storeKey), course, settings.pass, e.targetBpm) }
    }
    val current = currentEntry(entries, course) { progress[it] }
    val passed = progress.count { it.status == Status.PASSED }
    var error by remember(book) { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val groups = remember(entries) { CourseIndex.groups(entries) }
    val list = remember(book) { LazyGridState() }
    // Grid position of each group's first item (its heading, or its lone card); item 0 is the hero.
    val starts = remember(groups) { groups.runningFold(1) { at, g -> at + g.members.size + if (g.headed) 1 else 0 }.dropLast(1) }
    // The group under the top bar: the first item not scrolled behind the content padding. Null while the hero shows.
    val inView by remember(starts) {
        derivedStateOf {
            val top = list.layoutInfo.visibleItemsInfo.firstOrNull { it.offset.y + it.size.height > 0 }?.index ?: 0
            starts.indexOfLast { it <= top }.takeIf { it >= 0 }
        }
    }
    var jumping by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun open(i: Int) {
        if (state.openCourse(book, i)) onOpen() else error = "打不开 ${entries[i].file}"
    }

    TopBarActions(keepTitle = true) {
        val compact = LocalCompact.current
        Segments(Book.entries.map { it.zh }, book.ordinal, { state.selectBook(Book.entries[it]) }, Modifier.width(if (compact) 150.dp else 176.dp))
        // A phone bar has no room for the words; the hero card says what the numbers are.
        Text(if (compact) "$passed/${entries.size}" else "已过关 $passed / ${entries.size}", color = t.secondary, fontSize = 16.sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        SoftPill((inView?.let { groups[it].title } ?: "目录") + " ▾", { jumping = true }, enabled = groups.isNotEmpty())
        SoftPill("已学到…", { picking = true }, enabled = entries.isNotEmpty())
    }

    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(chrome.content), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Title("谱子还没导入", size = 30.sp)
                Text("没有找到 ${book.indexPath}，或者里面没有曲子。", color = t.secondary, fontSize = 16.sp)
            }
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth > 1000.dp) 2 else 1
        val pad = chrome.content
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(
                start = pad.calculateLeftPadding(chrome.ltr) + 4.dp,
                top = pad.calculateTopPadding() + 4.dp,
                end = pad.calculateRightPadding(chrome.ltr) + 4.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                Hero(book, entries, progress, current, passed, settings.pass.let { p ->
                    "过关标准：按速度模式${if (p.requireBothHands) "、双手" else ""}、${if (p.percent == 100) "原速" else "${p.percent}% 速度"}、总分 ≥ ${p.score}"
                }, error) { current?.let(::open) }
            }
            for (g in groups) {
                if (g.headed) {
                    item(key = "h-" + g.members.first().value.id, span = { GridItemSpan(maxLineSpan) }) {
                        Title(g.title, Modifier.padding(start = 8.dp, top = 10.dp), size = 22.sp)
                    }
                }
                items(g.members, key = { it.value.id }) { (i, e) -> EntryCard(e, progress[i], i == current, Modifier) { open(i) } }
            }
        }
    }

    GlassSheet(jumping, "跳到", { jumping = false }) {
        SectionGrid(groups, progress, inView) { g ->
            jumping = false
            scope.launch { list.scrollToItem(starts[g]) }
        }
    }

    GlassSheet(picking, "已学到哪一首？", { picking = false }) {
        Text("选中的这一首和它前面的都会标成已过关。", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = t.secondary, fontSize = 15.sp)
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = "清除标记", onClick = {
                        state.store.saveCourse(book.id, course.copy(learnedThrough = -1))
                        picking = false
                    })
                }
                entries.forEachIndexed { i, e ->
                    item {
                        BasicComponent(
                            title = e.label,
                            endActions = { if (i <= course.learnedThrough) Text("✓", color = t.correct, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                state.store.saveCourse(book.id, course.copy(learnedThrough = i))
                                picking = false
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun groupStatus(g: CourseGroup, progress: List<Progress>): Status = when {
    g.members.all { progress[it.index].status == Status.PASSED } -> Status.PASSED
    g.members.any { progress[it.index].status != Status.NOT_STARTED } -> Status.PRACTICING
    else -> Status.NOT_STARTED
}

/**
 * Every heading of the book as a tile: numbered groups in rows of ten (1–10, 11–20, …), named ones as wide tiles in
 * order. Status glyph per tile; the group in view has the steel ring.
 */
@Composable
private fun SectionGrid(groups: List<CourseGroup>, progress: List<Progress>, inView: Int?, onPick: (Int) -> Unit) {
    // Consecutive numbered groups form one grid; anything else breaks the run.
    val runs = mutableListOf<MutableList<Int>>()
    groups.indices.forEach { i ->
        val numbered = groups[i].kind == CourseGroup.Kind.NUMBERED
        val last = runs.lastOrNull()
        if (last != null && (groups[last.last()].kind == CourseGroup.Kind.NUMBERED) == numbered) last += i else runs += mutableListOf(i)
    }
    val gap = 6.dp
    PaperCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (run in runs) {
                if (groups[run.first()].kind == CourseGroup.Kind.NUMBERED) {
                    for (row in run.chunked(10)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (i in row) SectionTile("${groups[i].number}", groupStatus(groups[i], progress), i == inView, Modifier.weight(1f)) { onPick(i) }
                            repeat(10 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                        for (i in run) SectionTile(groups[i].title, groupStatus(groups[i], progress), i == inView, Modifier, wide = true) { onPick(i) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTile(label: String, status: Status, here: Boolean, modifier: Modifier, wide: Boolean = false, onClick: () -> Unit) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(14.dp)
    val glyph = when (status) {
        Status.PASSED -> "✓"
        Status.PRACTICING -> "◐"
        Status.NOT_STARTED -> null
    }
    val glyphColor = if (status == Status.PASSED) t.correct else t.missed
    Box(
        modifier
            .heightIn(min = Touch)
            .clip(shape)
            .background(t.chip, shape)
            .then(if (here) Modifier.border(2.dp, t.accent, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = if (wide) 16.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = if (here) t.accent else t.ink
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (glyph != null) Text(glyph, color = glyphColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(label, color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        } else {
            Text(label, color = color, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            if (glyph != null) Text(glyph, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp), color = glyphColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The one glowing object on the page: where you are in the course, and the way back in. */
@Composable
private fun Hero(book: Book, entries: List<CourseEntry>, progress: List<Progress>, current: Int?, passed: Int, criteria: String, error: String?, onContinue: () -> Unit) {
    val t = LocalTokens.current
    val compact = LocalCompact.current
    PaperCard(Modifier.fillMaxWidth(), padding = if (compact) 16.dp else 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(book.title, color = t.secondary, fontSize = 15.sp)
                val e = current?.let { entries[it] }
                Title(e?.let { "接下来：${it.label}" } ?: "全部过关", size = if (compact) 26.sp else 34.sp)
                if (e != null) {
                    Text(
                        listOfNotNull("${e.key} · ${e.time} · ♩=${e.bpm}", e.focus).joinToString(" · "),
                        color = t.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    current?.let { progress[it].missingLine() }?.let { Text(it, color = t.missed, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                }
                error?.let { FeedbackLine(it, Mark.WRONG, size = 16.sp) }
            }
            if (!compact) {
                Figure("$passed", "已过关", size = 40.sp)
                Figure("${entries.size}", book.unit, size = 40.sp, color = t.secondary)
            }
            PrimaryPill(if (current != null) "继续练习" else "复习", onContinue, icon = COUIIcons.Play, enabled = current != null)
        }
        Spacer(Modifier.height(18.dp))
        Ruler(progress, current)
        Spacer(Modifier.height(6.dp))
        Row {
            Text("✓ 已过关  ◐ 练习中  ○ 未开始", color = t.secondary, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(criteria + "（设置里可改）", color = t.secondary, fontSize = 13.sp, maxLines = 1)
        }
    }
}

/** One tick per exercise: passed ticks are tall, practising ones mid, the current one carries the accent caret. */
@Composable
private fun Ruler(progress: List<Progress>, current: Int?) {
    val t = LocalTokens.current
    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
        val n = progress.size.coerceAtLeast(1)
        val pitch = size.width / n
        val w = (pitch * 0.45f).coerceIn(1.5f, 6f)
        progress.forEachIndexed { i, p ->
            val h = when (p.status) {
                Status.PASSED -> size.height * 0.62f
                Status.PRACTICING -> size.height * 0.45f
                Status.NOT_STARTED -> size.height * 0.28f
            }
            val c = when (p.status) {
                Status.PASSED -> t.correct
                Status.PRACTICING -> t.missed
                Status.NOT_STARTED -> t.tertiary.copy(alpha = 0.6f)
            }
            val x = i * pitch + pitch / 2
            drawLine(c, Offset(x, size.height), Offset(x, size.height - h), strokeWidth = w)
        }
        current?.let { i ->
            val x = i * pitch + pitch / 2
            drawLine(t.accent, Offset(x, size.height), Offset(x, size.height * 0.2f), strokeWidth = (w * 1.4f).coerceAtLeast(3f))
            val caret = Path().apply {
                moveTo(x - 9f, 0f); lineTo(x + 9f, 0f); lineTo(x, size.height * 0.2f); close()
            }
            drawPath(caret, t.accent)
        }
    }
}

@Composable
private fun EntryCard(e: CourseEntry, p: Progress, current: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTokens.current
    val statusColor = when (p.status) {
        Status.PASSED -> t.correct
        Status.PRACTICING -> t.missed
        Status.NOT_STARTED -> t.tertiary
    }
    PaperCard(modifier.heightIn(min = 72.dp), padding = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val ring = RoundedCornerShape(t.radiusControl.coerceAtMost(24.dp))
            Box(
                Modifier.width(Touch).height(Touch).background(t.chip, ring).then(if (current) Modifier.border(2.dp, t.accent, ring) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (current) "▶" else p.status.glyph, color = if (current) t.accent else statusColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title(e.label, Modifier.weight(1f, fill = false), size = 20.sp)
                    Text("  ${e.key} · ${e.time} · ♩=${e.bpm}", color = t.secondary, fontSize = 14.sp, maxLines = 1)
                }
                val tags = listOfNotNull(
                    e.title,
                    e.focus,
                    if (e.teacherPart) "老师伴奏" else null,
                    when (e.studentHand) {
                        Hand.LEFT -> "左手曲"
                        Hand.RIGHT -> "右手曲"
                        else -> null
                    },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), color = t.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${p.status.glyph} ${p.status.zh}", color = statusColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                // Only attempts that could pass get the main line; practice that can't is muted and only shown until one does.
                val result = p.resultLine()
                when {
                    p.manual -> Text(listOfNotNull(result, "手动标记").joinToString(" · "), color = t.secondary, fontSize = 13.sp)
                    result != null -> Text(result, color = t.secondary, fontSize = 13.sp)
                    else -> p.practiceLine()?.let { Text(it, color = t.tertiary, fontSize = 12.sp) }
                }
                p.missingLine()?.let { Text(it, color = t.missed, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            }
        }
    }
}
