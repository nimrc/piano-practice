package com.nimrc.piano.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.Piece
import com.nimrc.piano.R
import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseBook
import com.nimrc.piano.course.CourseEntry
import com.nimrc.piano.course.CourseGroup
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.course.CoursePacks
import com.nimrc.piano.course.Progress
import com.nimrc.piano.course.Status
import com.nimrc.piano.course.currentEntry
import com.nimrc.piano.course.progressOf
import com.nimrc.piano.course.reviewEntry
import com.nimrc.piano.course.toCourseBook
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.PracticeStats
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.Figure
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.LocalChrome
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.PaperCard
import com.nimrc.piano.ui.PrimaryPill
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SheetSection
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.TestTags
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.Touch
import com.nimrc.piano.ui.isChineseLocale
import com.nimrc.piano.ui.labelRes
import com.nimrc.piano.ui.localizedLabel
import com.nimrc.piano.ui.localizedMissingLine
import com.nimrc.piano.ui.localizedPracticeLine
import com.nimrc.piano.ui.localizedResultLine
import com.nimrc.piano.ui.localizedShortName
import com.nimrc.piano.ui.localizedTitle
import com.nimrc.piano.ui.localizedUnit
import com.nimrc.piano.ui.shortNameRes
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.Play
import kotlinx.coroutines.launch
import java.io.File

/** Shape first, colour second: ✓ passed, ◐ practising, ○ not started. */
private val Status.glyph get() = when (this) {
    Status.PASSED -> "✓"
    Status.PRACTICING -> "◐"
    Status.NOT_STARTED -> "○"
}

private fun packDisplayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment ?: "course-pack.zip"

/** 教程: the chosen book's pieces from its index.json with their progress; tapping one opens it in 跟弹. */
@Composable
fun CourseScreen(state: AppState, onOpen: () -> Unit) {
    val t = LocalTokens.current
    val chrome = LocalChrome.current
    val context = LocalContext.current
    val packs = remember { CoursePacks(File(context.filesDir, "courses")) }
    var packVersion by remember { mutableIntStateOf(0) }
    val allBooks = remember(packVersion) { packs.list() }
    val builtinBook by state.book.collectAsStateWithLifecycle()
    val coursePrefs = remember { context.getSharedPreferences("course_prefs", Context.MODE_PRIVATE) }
    var selectedPackId by remember { mutableStateOf(coursePrefs.getString("selected_pack_id", null)) }
    // A stored pack id that is now a built-in book (e.g. thompson2 imported before it shipped) opens the built-in.
    val storedBuiltin = Book.of(selectedPackId)
    val activeBook = storedBuiltin?.toCourseBook()
        ?: allBooks.firstOrNull { it.id == selectedPackId }
        ?: builtinBook.toCourseBook()

    var error by remember { mutableStateOf<String?>(null) }

    fun selectBook(cb: CourseBook) {
        error = null
        if (cb.builtin != null) {
            selectedPackId = null
            coursePrefs.edit().remove("selected_pack_id").apply()
            state.selectBook(cb.builtin)
        } else {
            selectedPackId = cb.id
            coursePrefs.edit().putString("selected_pack_id", cb.id).apply()
        }
    }

    val entries = remember(activeBook, packVersion) {
        val builtin = activeBook.builtin
        if (builtin != null) {
            state.course(builtin)
        } else {
            packs.entries(activeBook) { path ->
                runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()
            }
        }
    }
    val settings by state.settings.collectAsStateWithLifecycle()
    val version by state.store.version.collectAsStateWithLifecycle()
    val course = remember(version, activeBook.id) { state.store.course(activeBook.id) }
    val stats = remember(version) { state.store.stats() }
    val progress = remember(version, settings.pass, entries) {
        entries.mapIndexed { i, e -> progressOf(i, state.store.piece(e.storeKey), course, settings.pass, e.targetBpm) }
    }
    val current = currentEntry(entries, course) { progress[it] }
    val targetIndex = current ?: reviewEntry(entries, { state.store.piece(it.storeKey) }, settings.pass)
    val passed = progress.count { it.status == Status.PASSED }
    var picking by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }
    val groups = remember(entries) { CourseIndex.groups(entries) }
    val list = remember(activeBook.id) { LazyGridState() }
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

    val importPack = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = packDisplayName(context, uri)
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(context.getString(R.string.course_error_unreadable_file))
            packs.importZip(name, bytes)
        }.onSuccess { imported ->
            error = null
            packVersion++
            selectedPackId = imported.id
            coursePrefs.edit().putString("selected_pack_id", imported.id).apply()
            showPacks = false
        }.onFailure { ex ->
            error = context.getString(R.string.course_error_import_failed, ex.message ?: context.getString(R.string.course_error_invalid_pack))
        }
    }

    val isZh = context.isChineseLocale()

    fun open(book: CourseBook, listEntries: List<CourseEntry>, i: Int) {
        val builtin = book.builtin
        if (builtin != null) {
            if (state.openCourse(builtin, i)) onOpen() else error = context.getString(R.string.course_error_open_failed, listEntries[i].file)
        } else {
            val e = listEntries.getOrNull(i) ?: return
            val bytes = packs.readScoreBytes(book, e.file) { path ->
                runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()
            }
            val xml = bytes?.let { runCatching { MusicXml.decode(it) }.getOrNull() }
            if (xml != null) {
                state.piece.value = Piece(e.storeKey, e.localizedLabel(isZh), xml, e.bpm, e.studentHand)
                state.store.saveCourse(book.id, state.store.course(book.id).copy(lastOpened = e.id))
                onOpen()
            } else {
                error = context.getString(R.string.course_error_open_failed, e.file)
            }
        }
    }

    TopBarActions {
        val compact = LocalCompact.current
        if (activeBook.builtin != null) {
            Segments(
                Book.entries.map { stringResource(it.shortNameRes) },
                activeBook.builtin.ordinal,
                { selectBook(Book.entries[it].toCourseBook()) },
                Modifier.width(if (compact) 256.dp else 312.dp),
            )
        } else {
            SoftPill("${activeBook.localizedShortName(context)} ▾", { showPacks = true })
        }
        // A phone bar has no room for the words; the hero card says what the numbers are.
        Text(
            if (compact) "$passed/${entries.size}" else stringResource(R.string.course_passed_count, passed, entries.size),
            color = t.secondary,
            fontSize = 16.sp,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        SoftPill(
            (inView?.let { groups[it].localizedTitle(context) } ?: stringResource(R.string.course_contents)) + " ▾",
            { jumping = true },
            Modifier.testTag(TestTags.COURSE_JUMP),
            enabled = groups.isNotEmpty(),
        )
        SoftPill(stringResource(R.string.course_learned_through), { picking = true }, enabled = entries.isNotEmpty())
        SoftPill(if (compact) null else stringResource(R.string.course_packs), { showPacks = true }, icon = COUIIcons.More, desc = stringResource(R.string.course_packs))
    }

    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(chrome.content), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Title(stringResource(R.string.course_empty_title), size = 30.sp)
                Text(stringResource(R.string.course_empty_message, activeBook.builtin?.indexPath ?: "${activeBook.id}/index.json"), color = t.secondary, fontSize = 16.sp)
                SoftPill(stringResource(R.string.course_manage_packs), { showPacks = true })
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth > 1000.dp) 2 else 1
            val pad = chrome.content
            val criteriaText = settings.pass.let { p ->
                stringResource(
                    R.string.course_criteria_line,
                    if (p.requireBothHands) stringResource(R.string.course_criteria_both_hands) else "",
                    if (p.percent == 100) stringResource(R.string.course_criteria_target_speed) else stringResource(R.string.course_criteria_percent_speed, p.percent),
                    p.score,
                )
            }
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
                item(key = "hero-${activeBook.id}", span = { GridItemSpan(maxLineSpan) }) {
                    Hero(
                        book = activeBook,
                        entries = entries,
                        progress = progress,
                        current = current,
                        targetIndex = targetIndex,
                        passed = passed,
                        stats = stats,
                        criteria = criteriaText,
                        error = error,
                        onContinue = { targetIndex?.let { i -> open(activeBook, entries, i) } },
                    )
                }
                for (g in groups) {
                    if (g.headed) {
                        item(key = "h-" + g.members.first().value.id, span = { GridItemSpan(maxLineSpan) }) {
                            Title(g.localizedTitle(context), Modifier.padding(start = 8.dp, top = 10.dp), size = 22.sp)
                        }
                    }
                    items(g.members, key = { it.value.id }) { (i, e) -> EntryCard(e, progress[i], i == current, Modifier) { open(activeBook, entries, i) } }
                }
            }
        }
    }

    GlassSheet(jumping, stringResource(R.string.course_jump_title), { jumping = false }) {
        SectionGrid(groups, progress, inView) { g ->
            jumping = false
            scope.launch { list.scrollToItem(starts[g]) }
        }
    }

    GlassSheet(picking, stringResource(R.string.course_learned_title), { picking = false }) {
        Text(stringResource(R.string.course_learned_hint), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = t.secondary, fontSize = 15.sp)
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = stringResource(R.string.course_learned_clear), onClick = {
                        state.store.saveCourse(activeBook.id, course.copy(learnedThrough = -1))
                        picking = false
                    })
                }
                entries.forEachIndexed { i, e ->
                    item {
                        BasicComponent(
                            title = e.localizedLabel(isZh),
                            endActions = { if (i <= course.learnedThrough) Text("✓", color = t.correct, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                state.store.saveCourse(activeBook.id, course.copy(learnedThrough = i))
                                picking = false
                            },
                        )
                    }
                }
            }
        }
    }

    GlassSheet(showPacks, stringResource(R.string.course_packs), { showPacks = false }) {
        error?.let { FeedbackLine(it, Mark.WRONG, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), size = 15.sp, maxLines = 2) }
        SheetSection(stringResource(R.string.course_packs_all))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                allBooks.forEach { b ->
                    val selected = b.id == activeBook.id
                    item {
                        BasicComponent(
                            title = b.localizedShortName(context),
                            summary = b.localizedTitle(context),
                            endActions = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (selected) Text(stringResource(R.string.course_packs_current), color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (b.builtin == null) {
                                        SoftPill(stringResource(R.string.action_delete), {
                                            packs.delete(b.id)
                                            if (selectedPackId == b.id) {
                                                selectedPackId = null
                                                coursePrefs.edit().remove("selected_pack_id").apply()
                                            }
                                            packVersion++
                                        })
                                    }
                                }
                            },
                            onClick = {
                                selectBook(b)
                                showPacks = false
                            },
                        )
                    }
                }
            }
        }
        SheetSection(stringResource(R.string.course_packs_external))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(
                        title = stringResource(R.string.course_packs_import),
                        summary = stringResource(R.string.course_packs_import_summary),
                        onClick = { importPack.launch(arrayOf("application/zip", "*/*")) },
                    )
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
    val context = LocalContext.current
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
                        for (i in run) SectionTile(groups[i].localizedTitle(context), groupStatus(groups[i], progress), i == inView, Modifier, wide = true) { onPick(i) }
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
private fun Hero(
    book: CourseBook,
    entries: List<CourseEntry>,
    progress: List<Progress>,
    current: Int?,
    targetIndex: Int?,
    passed: Int,
    stats: PracticeStats,
    criteria: String,
    error: String?,
    onContinue: () -> Unit,
) {
    val t = LocalTokens.current
    val compact = LocalCompact.current
    val context = LocalContext.current
    val isZh = context.isChineseLocale()
    PaperCard(Modifier.fillMaxWidth(), padding = if (compact) 16.dp else 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(book.localizedTitle(context), color = t.secondary, fontSize = 15.sp)
                val e = current?.let { entries[it] }
                Title(
                    e?.let { stringResource(R.string.course_hero_next, it.localizedLabel(isZh)) } ?: stringResource(R.string.course_hero_all_passed),
                    size = if (compact) 26.sp else 34.sp,
                )
                if (e != null) {
                    Text(
                        listOfNotNull("${e.key} · ${e.time} · ♩=${e.bpm}", e.focus).joinToString(" · "),
                        color = t.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    progress[current].localizedMissingLine(context)?.let { Text(it, color = t.missed, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                } else if (targetIndex != null) {
                    Text(
                        stringResource(R.string.course_hero_review_pick, entries[targetIndex].localizedLabel(isZh)),
                        color = t.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    stringResource(R.string.course_hero_stats, stats.todayAttempts, stats.todayMinutes, stats.streakDays, stats.totalHits),
                    color = t.secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                error?.let { FeedbackLine(it, Mark.WRONG, size = 16.sp) }
            }
            if (!compact) {
                Figure("$passed", stringResource(R.string.course_hero_passed_label), size = 40.sp)
                Figure("${entries.size}", book.localizedUnit(context), size = 40.sp, color = t.secondary)
            }
            PrimaryPill(
                text = stringResource(if (current != null) R.string.course_continue else R.string.course_review),
                onClick = onContinue,
                modifier = Modifier.testTag(TestTags.COURSE_CONTINUE),
                icon = COUIIcons.Play,
                enabled = targetIndex != null,
            )
        }
        Spacer(Modifier.height(18.dp))
        Ruler(progress, current)
        Spacer(Modifier.height(6.dp))
        Row {
            Text(stringResource(R.string.course_legend), color = t.secondary, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(criteria + stringResource(R.string.course_criteria_editable_suffix), color = t.secondary, fontSize = 13.sp, maxLines = 1)
        }
    }
}

/** One tick per exercise: passed ticks are tall, practising ones mid, the current one carries the accent caret. */
@Composable
private fun Ruler(progress: List<Progress>, current: Int?) {
    val t = LocalTokens.current
    Canvas(Modifier.fillMaxWidth().height(40.dp).testTag(TestTags.RULER)) {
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
    val context = LocalContext.current
    val isZh = context.isChineseLocale()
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
                    Title(e.localizedLabel(isZh), Modifier.weight(1f, fill = false), size = 20.sp)
                    Text("  ${e.key} · ${e.time} · ♩=${e.bpm}", color = t.secondary, fontSize = 14.sp, maxLines = 1)
                }
                val tags = listOfNotNull(
                    if (isZh) e.title else null,
                    e.focus,
                    if (e.teacherPart) stringResource(R.string.course_tag_teacher_part) else null,
                    when (e.studentHand) {
                        Hand.LEFT -> stringResource(R.string.hand_left_piece)
                        Hand.RIGHT -> stringResource(R.string.hand_right_piece)
                        else -> null
                    },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), color = t.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${p.status.glyph} ${stringResource(p.status.labelRes)}", color = statusColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                // Only attempts that could pass get the main line; practice that can't is muted and only shown until one does.
                val result = p.localizedResultLine(context)
                when {
                    p.manual -> Text(listOfNotNull(result, stringResource(R.string.course_manual_mark)).joinToString(" · "), color = t.secondary, fontSize = 13.sp)
                    result != null -> Text(result, color = t.secondary, fontSize = 13.sp)
                    else -> p.localizedPracticeLine(context)?.let { Text(it, color = t.tertiary, fontSize = 12.sp) }
                }
                p.localizedMissingLine(context)?.let { Text(it, color = t.missed, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            }
        }
    }
}
