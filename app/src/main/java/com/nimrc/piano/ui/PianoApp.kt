package com.nimrc.piano.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.Appearance
import com.nimrc.piano.AppState
import com.nimrc.piano.midi.BleMidiScanner
import com.nimrc.piano.midi.ConnectionStatus
import com.nimrc.piano.midi.MidiState
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.practice.TimingTolerance
import com.nimrc.piano.ui.screens.CourseScreen
import com.nimrc.piano.ui.screens.IntervalScreen
import com.nimrc.piano.ui.screens.LiveScreen
import com.nimrc.piano.ui.screens.MetronomeScreen
import com.nimrc.piano.ui.screens.ScoreScreen
import com.nimrc.piano.ui.screens.SightReadingScreen
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.NavigationRail
import io.github.suqi8.coui.kmp.basic.NavigationRailDefaults
import io.github.suqi8.coui.kmp.basic.NavigationRailDisplayMode
import io.github.suqi8.coui.kmp.basic.NavigationRailItem
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SnackbarHost
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ListView
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Notes
import io.github.suqi8.coui.kmp.icon.extended.Playlist
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.icon.extended.Timer
import io.github.suqi8.coui.kmp.icon.extended.Tune
import io.github.suqi8.coui.kmp.preference.StepperPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference

/** [scrollsUnder]: the page is a list that scrolls beneath the glass bars, so it is recorded for the blur. */
enum class Tab(val zh: String, val icon: ImageVector, val scrollsUnder: Boolean = false) {
    LIVE("实时", COUIIcons.Music),
    SIGHT("识谱", COUIIcons.Notes),
    SCORE("跟弹", COUIIcons.Playlist),
    COURSE("教程", COUIIcons.ListView, scrollsUnder = true),
    INTERVAL("音程", COUIIcons.Tune),
    METRONOME("节拍器", COUIIcons.Timer),
}

/** Page chrome geometry plus the slot a page fills with its own top-bar controls. */
@Stable
class Chrome(val compact: Boolean, val rail: Dp, val bar: Dp, val gap: Dp, val insets: PaddingValues, val ltr: androidx.compose.ui.unit.LayoutDirection) {
    var actions by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)

    /** Whether the page title gives way to the page's controls on a phone. */
    var titleYields by mutableStateOf(true)

    /** Room the floating chrome takes: pages pad by this, or use it as content padding when they scroll under. */
    val content: PaddingValues
        get() = PaddingValues(
            start = insets.calculateStartPadding(ltr) + gap + rail + gap,
            top = insets.calculateTopPadding() + gap + bar + gap,
            end = insets.calculateEndPadding(ltr) + gap,
            bottom = insets.calculateBottomPadding(),
        )
}

val LocalChrome = staticCompositionLocalOf<Chrome> { error("no chrome") }

/**
 * Puts [content] in the glass top bar while the calling page is on screen. On a phone the page title makes room
 * for the controls unless [keepTitle].
 */
@Composable
fun TopBarActions(keepTitle: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val chrome = LocalChrome.current
    val latest = rememberUpdatedState(content)
    DisposableEffect(chrome, keepTitle) {
        val mine: @Composable RowScope.() -> Unit = { latest.value(this) }
        chrome.actions = mine
        chrome.titleYields = !keepTitle
        onDispose { if (chrome.actions === mine) chrome.actions = null }
    }
}

@Composable
fun PianoApp(state: AppState, initialTab: Tab = Tab.LIVE) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var showDevices by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val midi by state.midi.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val t = LocalTokens.current

    LaunchedEffect(midi.status, midi.connected?.id) {
        when (midi.status) {
            ConnectionStatus.LOST -> snackbar.showSnackbar("${midi.lost} 已断开，插回后会自动重连")
            ConnectionStatus.CONNECTED -> snackbar.showSnackbar("已连接 ${midi.connected?.name}")
            else -> Unit
        }
    }

    val compact = LocalConfiguration.current.screenHeightDp < 520
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val ltr = LocalLayoutDirection.current
    val chrome = remember(compact, insets, ltr) {
        if (compact) Chrome(true, rail = 64.dp, bar = 56.dp, gap = 6.dp, insets, ltr) else Chrome(false, rail = 84.dp, bar = 64.dp, gap = 12.dp, insets, ltr)
    }
    val backdrop = rememberLayerBackdrop()
    val stateHolder = rememberSaveableStateHolder()

    CompositionLocalProvider(LocalCompact provides compact, LocalChrome provides chrome, LocalGlassBackdrop provides backdrop) {
        Scaffold(
            containerColor = t.canvas,
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar) },
        ) { _ ->
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    Haze()
                    if (tab.scrollsUnder) {
                        stateHolder.SaveableStateProvider(tab.name) { Page(state, tab) { tab = it } }
                    }
                }
                if (!tab.scrollsUnder) {
                    Box(Modifier.fillMaxSize().padding(chrome.content)) {
                        stateHolder.SaveableStateProvider(tab.name) { Page(state, tab) { tab = it } }
                    }
                }
                Rail(tab, chrome) { tab = it }
                TopBar(tab, chrome, midi, onStatus = { showDevices = true }, onSettings = { showSettings = true })
            }
            DevicesSheet(showDevices, state, midi) { showDevices = false }
            SettingsSheet(showSettings, state) { showSettings = false }
            UpdateSheet(state)
        }
    }
}

@Composable
private fun Page(state: AppState, tab: Tab, go: (Tab) -> Unit) {
    when (tab) {
        Tab.LIVE -> LiveScreen(state)
        Tab.SIGHT -> SightReadingScreen(state)
        Tab.SCORE -> ScoreScreen(state)
        Tab.COURSE -> CourseScreen(state) { go(Tab.SCORE) }
        Tab.INTERVAL -> IntervalScreen(state)
        Tab.METRONOME -> MetronomeScreen(state)
    }
}

@Composable
private fun Rail(tab: Tab, chrome: Chrome, onTab: (Tab) -> Unit) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(if (chrome.compact) 24.dp else 30.dp)
    Box(
        Modifier
            .testTag(TestTags.RAIL)
            .padding(chrome.insets.let { PaddingValues(start = it.calculateStartPadding(chrome.ltr), top = it.calculateTopPadding(), bottom = it.calculateBottomPadding()) })
            .padding(chrome.gap)
            .width(chrome.rail)
            .fillMaxHeight()
            .glass(shape),
    ) {
        NavigationRail(
            color = Color.Transparent,
            showDivider = false,
            defaultWindowInsetsPadding = false,
            minWidth = chrome.rail,
            mode = if (chrome.compact) NavigationRailDisplayMode.IconOnly else NavigationRailDisplayMode.IconAndText,
        ) {
            for (x in Tab.entries) {
                NavigationRailItem(
                    selected = tab == x,
                    onClick = { onTab(x) },
                    icon = x.icon,
                    label = x.zh,
                    modifier = Modifier.testTag(TestTags.railTab(x.name)),
                    colors = NavigationRailDefaults.itemColors(selectedColor = t.accent, unselectedColor = t.secondary, pressedColor = t.ink),
                )
            }
        }
    }
}

@Composable
private fun TopBar(tab: Tab, chrome: Chrome, midi: MidiState, onStatus: () -> Unit, onSettings: () -> Unit) {
    val t = LocalTokens.current
    val i = chrome.insets
    Row(
        Modifier
            .testTag(TestTags.TOP_BAR)
            .padding(start = i.calculateStartPadding(chrome.ltr) + chrome.gap * 2 + chrome.rail, top = i.calculateTopPadding() + chrome.gap, end = i.calculateEndPadding(chrome.ltr) + chrome.gap)
            .fillMaxWidth()
            .height(chrome.bar)
            .glass()
            .padding(start = if (chrome.compact) 14.dp else 22.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (chrome.compact) 6.dp else 10.dp),
    ) {
        val actions = chrome.actions
        if (!chrome.compact || actions == null || !chrome.titleYields) Title(tab.zh, Modifier.padding(end = 8.dp), size = if (chrome.compact) 22.sp else 26.sp)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (chrome.compact) 6.dp else 10.dp)) {
            actions?.invoke(this)
        }
        MidiStatus(midi, chrome.compact, onStatus)
        IconButton(onClick = onSettings, modifier = Modifier.testTag(TestTags.SETTINGS_BTN), minWidth = Touch, minHeight = Touch, material = false) {
            Icon(COUIIcons.Settings, "设置", Modifier.size(24.dp), tint = t.ink)
        }
    }
}

/** Always visible: a filled dot when connected, a ring when waiting, a cross when lost — never colour alone. */
@Composable
fun MidiStatus(midi: MidiState, compact: Boolean, onClick: () -> Unit) {
    val t = LocalTokens.current
    val (mark, color, text) = when {
        !midi.supported -> Triple("○", t.tertiary, "屏幕键盘")
        midi.status == ConnectionStatus.CONNECTED -> Triple("●", t.correct, midi.connected?.short ?: "MIDI")
        midi.status == ConnectionStatus.CONNECTING -> Triple("◌", t.missed, "正在连接…")
        midi.status == ConnectionStatus.LOST -> Triple("✗", t.wrong, "已断开")
        else -> Triple("○", t.secondary, "未连接 MIDI")
    }
    // Kept short so the page's own controls keep their room; the full name is in the devices sheet.
    SoftPillContent(onClick, Modifier.testTag(TestTags.MIDI_STATUS).widthIn(max = 170.dp)) {
        Text(mark, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        // On a phone the glyph alone says it; the name is one tap away.
        if (!compact) {
            Spacer(Modifier.width(8.dp))
            Text(text, color = t.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SoftPillContent(onClick: () -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val t = LocalTokens.current
    io.github.suqi8.coui.kmp.basic.Button(
        onClick = onClick,
        modifier = modifier,
        minWidth = Touch,
        minHeight = Touch,
        colors = io.github.suqi8.coui.kmp.basic.ButtonDefaults.buttonColors(color = t.chip.copy(alpha = 0.7f), contentColor = t.ink),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        materialBackdrop = false,
        content = content,
    )
}

@Composable
private fun DevicesSheet(show: Boolean, state: AppState, midi: MidiState, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    val ble by state.ble.state.collectAsStateWithLifecycle()
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) state.ble.start()
    }
    GlassSheet(show, "MIDI 设备", onDismiss = { state.ble.stop(); onDismiss() }) {
        if (!midi.supported) Text("这台设备没有 MIDI 支持，只能用屏幕键盘。", color = t.secondary, fontSize = 15.sp)
        midi.error?.let { FeedbackLine(it, Mark.WRONG, size = 15.sp, maxLines = 3) }
        PaperCard(padding = 0.dp) {
            CardListGroup {
                if (midi.devices.isEmpty()) {
                    item { BasicComponent(title = "没有发现 MIDI 设备", summary = "用 USB OTG 线接上键盘后会自动连接") }
                }
                for (d in midi.devices) {
                    val current = midi.connected?.id == d.id
                    item {
                        BasicComponent(
                            title = d.name,
                            summary = "${d.transport.zh} · 输出 ${d.outputs} · 输入 ${d.inputs}" + if (d.outputs == 0) " · 不能作为输入" else "",
                            endActions = { if (current) Text("● 已连接", color = t.correct, fontSize = 15.sp) },
                            onClick = { state.midi.connect(d.id) },
                        )
                    }
                }
            }
        }
        SheetSection("蓝牙 MIDI")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(
                        title = if (ble.scanning) "扫描中…" else "扫描蓝牙 MIDI 键盘",
                        summary = ble.error,
                        enabled = !ble.scanning,
                        onClick = { permissions.launch(BleMidiScanner.permissions) },
                    )
                }
                for (c in ble.found) {
                    item { BasicComponent(title = c.name, summary = c.address, onClick = { state.ble.stop(); state.midi.connectBluetooth(c.device) }) }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheet(show: Boolean, state: AppState, onDismiss: () -> Unit) {
    val s by state.settings.collectAsStateWithLifecycle()
    val storeVersion by state.store.version.collectAsStateWithLifecycle()
    val stats = remember(show, storeVersion) { state.store.stats() }
    val t = LocalTokens.current
    GlassSheet(show, "设置", onDismiss) {
        SheetSection("显示")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = "外观", endActions = {
                        Segments(Appearance.entries.map { it.zh }, s.appearance.ordinal, { i -> state.updateSettings { it.copy(appearance = Appearance.entries[i]) } }, Modifier.width(240.dp))
                    })
                }
                item {
                    BasicComponent(title = "音名", endActions = {
                        Segments(listOf("C D E", "do re mi"), s.naming.ordinal, { i -> state.updateSettings { it.copy(naming = NoteNaming.entries[i]) } }, Modifier.width(200.dp))
                    })
                }
                item {
                    StepperPreference(
                        s.scoreZoom,
                        { v -> state.updateSettings { it.copy(scoreZoom = v) } },
                        "谱面大小 %",
                        minValue = 80,
                        maxValue = 140,
                        step = 10,
                    )
                }
                item { SwitchPreference(s.preferFlat, { v -> state.updateSettings { it.copy(preferFlat = v) } }, "黑键用降号拼写", summary = "D♭ 而不是 C♯") }
                item { SwitchPreference(s.showLandmarks, { v -> state.updateSettings { it.copy(showLandmarks = v) } }, "锚点辅助线", summary = "C3 · F3 · C4 · G4 · C5") }
                item {
                    SwitchPreference(s.showHands, { v -> state.updateSettings { it.copy(showHands = v) } }, "示范时显示机器手",
                        summary = "跟弹示范时谱面上俯视的双手动画，标出指法")
                }
                item { SwitchPreference(s.monitorInput, { v -> state.updateSettings { it.copy(monitorInput = v) } }, "App 跟随 MIDI 输入发声", summary = "键盘没有喇叭时打开") }
            }
        }
        SheetSection("跟弹与判定")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { StepperPreference(s.ladder.startBpm, { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(startBpm = v)) } }, "起始速度 ♩/分", minValue = 30, maxValue = 200, step = 5) }
                item { StepperPreference(s.ladder.passScore, { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(passScore = v)) } }, "提速需要的分数", minValue = 50, maxValue = 100, step = 5) }
                item {
                    BasicComponent(
                        title = "判定松紧度",
                        summary = "误差容限 ±${s.timingTolerance.toleranceMs.toInt()} ms · 满分 ±${s.timingTolerance.fullCreditMs.toInt()} ms",
                        endActions = {
                            Segments(
                                TimingTolerance.entries.map { it.zh },
                                s.timingTolerance.ordinal,
                                { i -> state.updateSettings { it.copy(timingTolerance = TimingTolerance.entries[i]) } },
                                Modifier.width(220.dp),
                            )
                        },
                    )
                }
                item {
                    SwitchPreference(
                        s.checkDuration,
                        { v -> state.updateSettings { it.copy(checkDuration = v) } },
                        "长音时值检测",
                        summary = "按速度模式下检测长音是否按够拍数",
                    )
                }
            }
        }
        SheetSection("教程过关标准")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { SwitchPreference(s.pass.requireBothHands, { v -> state.updateSettings { it.copy(pass = it.pass.copy(requireBothHands = v)) } }, "必须双手") }
                item { StepperPreference(s.pass.percent, { v -> state.updateSettings { it.copy(pass = it.pass.copy(percent = v)) } }, "速度至少 %", minValue = 50, maxValue = 120, step = 5) }
                item { StepperPreference(s.pass.score, { v -> state.updateSettings { it.copy(pass = it.pass.copy(score = v)) } }, "总分至少", minValue = 50, maxValue = 100, step = 5) }
            }
        }
        SheetSection("练琴统计")
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(
                        title = "今日练习",
                        endActions = { Text("${stats.todayAttempts} 遍 · ${stats.todayMinutes} 分钟", color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                    )
                }
                item {
                    BasicComponent(
                        title = "连续打卡",
                        summary = "累计练习 ${stats.totalDays} 天",
                        endActions = { Text("${stats.streakDays} 天", color = t.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                    )
                }
                item {
                    BasicComponent(
                        title = "累计命中音符",
                        endActions = { Text("${stats.totalHits} 个", color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                    )
                }
            }
        }
        AboutSection(state)
    }
}

/** Practice counters: serif figures, or one line of text on a short screen. */
@Composable
fun Stats(vararg stats: Pair<String, String>) {
    if (LocalCompact.current) {
        Text(stats.joinToString("  ") { (label, value) -> "$label $value" }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = LocalTokens.current.ink)
    } else {
        stats.forEach { (label, value) -> Figure(value, label, Modifier.width(84.dp), size = 30.sp) }
    }
}
