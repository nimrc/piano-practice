package com.nimrc.piano.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.Appearance
import com.nimrc.piano.AppState
import com.nimrc.piano.R
import com.nimrc.piano.Settings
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
enum class Tab(
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val scrollsUnder: Boolean = false,
) {
    LIVE(R.string.tab_live, R.string.tab_live, COUIIcons.Music),
    SIGHT(R.string.tab_sight, R.string.tab_sight_title, COUIIcons.Notes),
    SCORE(R.string.tab_score, R.string.tab_score_title, COUIIcons.Playlist),
    COURSE(R.string.tab_course, R.string.tab_course, COUIIcons.ListView, scrollsUnder = true),
    INTERVAL(R.string.tab_interval, R.string.tab_interval, COUIIcons.Tune),
    METRONOME(R.string.tab_metronome, R.string.tab_metronome, COUIIcons.Timer),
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
    val context = LocalContext.current
    val t = LocalTokens.current

    LaunchedEffect(midi.status, midi.connected?.id) {
        when (midi.status) {
            ConnectionStatus.LOST -> snackbar.showSnackbar(context.getString(R.string.midi_disconnected_snackbar, midi.lost.orEmpty()))
            ConnectionStatus.CONNECTED -> snackbar.showSnackbar(context.getString(R.string.midi_connected_snackbar, midi.connected?.name.orEmpty()))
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
                    label = stringResource(x.labelRes),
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
        if (!chrome.compact || actions == null || !chrome.titleYields) Title(stringResource(tab.titleRes), Modifier.padding(end = 8.dp), size = if (chrome.compact) 22.sp else 26.sp)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (chrome.compact) 6.dp else 10.dp)) {
            actions?.invoke(this)
        }
        MidiStatus(midi, chrome.compact, onStatus)
        IconButton(onClick = onSettings, modifier = Modifier.testTag(TestTags.SETTINGS_BTN), minWidth = Touch, minHeight = Touch, material = false) {
            Icon(COUIIcons.Settings, stringResource(R.string.settings), Modifier.size(24.dp), tint = t.ink)
        }
    }
}

/** Always visible: a filled dot when connected, a ring when waiting, a cross when lost — never colour alone. */
@Composable
fun MidiStatus(midi: MidiState, compact: Boolean, onClick: () -> Unit) {
    val t = LocalTokens.current
    val (mark, color, text) = when {
        !midi.supported -> Triple("○", t.tertiary, stringResource(R.string.midi_status_screen_keyboard))
        midi.status == ConnectionStatus.CONNECTED -> Triple("●", t.correct, midi.connected?.short ?: "MIDI")
        midi.status == ConnectionStatus.CONNECTING -> Triple("◌", t.missed, stringResource(R.string.midi_status_connecting))
        midi.status == ConnectionStatus.LOST -> Triple("✗", t.wrong, stringResource(R.string.midi_status_disconnected))
        else -> Triple("○", t.secondary, stringResource(R.string.midi_status_none))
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
    GlassSheet(show, stringResource(R.string.midi_devices_title), onDismiss = { state.ble.stop(); onDismiss() }) {
        if (!midi.supported) Text(stringResource(R.string.midi_unsupported_message), color = t.secondary, fontSize = 15.sp)
        midi.error?.let { FeedbackLine(it, Mark.WRONG, size = 15.sp, maxLines = 3) }
        PaperCard(padding = 0.dp) {
            CardListGroup {
                if (midi.devices.isEmpty()) {
                    item { BasicComponent(title = stringResource(R.string.midi_no_devices_title), summary = stringResource(R.string.midi_no_devices_summary)) }
                }
                for (d in midi.devices) {
                    val current = midi.connected?.id == d.id
                    item {
                        BasicComponent(
                            title = d.name,
                            summary = stringResource(R.string.midi_device_summary, stringResource(d.transport.labelRes), d.outputs, d.inputs) +
                                if (d.outputs == 0) stringResource(R.string.midi_device_no_input_suffix) else "",
                            endActions = { if (current) Text(stringResource(R.string.midi_connected_badge), color = t.correct, fontSize = 15.sp) },
                            onClick = { state.midi.connect(d.id) },
                        )
                    }
                }
            }
        }
        SheetSection(stringResource(R.string.midi_ble_section))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(
                        title = stringResource(if (ble.scanning) R.string.midi_ble_scanning else R.string.midi_ble_scan),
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
    val context = LocalContext.current
    val s by state.settings.collectAsStateWithLifecycle()
    val scoreZoomShown by state.scoreZoomShown.collectAsStateWithLifecycle()
    val storeVersion by state.store.version.collectAsStateWithLifecycle()
    val stats = remember(show, storeVersion) { state.store.stats() }
    val t = LocalTokens.current
    GlassSheet(show, stringResource(R.string.settings), onDismiss) {
        SheetSection(stringResource(R.string.settings_section_display))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(title = stringResource(R.string.settings_appearance), endActions = {
                        Segments(Appearance.entries.map { stringResource(it.labelRes) }, s.appearance.ordinal, { i -> state.updateSettings { it.copy(appearance = Appearance.entries[i]) } }, Modifier.width(240.dp))
                    })
                }
                item {
                    BasicComponent(title = stringResource(R.string.settings_note_naming), endActions = {
                        Segments(listOf("C D E", "do re mi"), s.naming.ordinal, { i -> state.updateSettings { it.copy(naming = NoteNaming.entries[i]) } }, Modifier.width(200.dp))
                    })
                }
                item {
                    StepperPreference(
                        s.scoreZoom,
                        { v -> state.updateSettings { it.copy(scoreZoom = v) } },
                        stringResource(R.string.settings_score_zoom),
                        summary = localizedZoomNote(context, s.scoreZoom, scoreZoomShown),
                        minValue = 80,
                        maxValue = 180,
                        step = 10,
                    )
                }
                item { SwitchPreference(s.preferFlat, { v -> state.updateSettings { it.copy(preferFlat = v) } }, stringResource(R.string.settings_prefer_flat), summary = stringResource(R.string.settings_prefer_flat_summary)) }
                item { SwitchPreference(s.showLandmarks, { v -> state.updateSettings { it.copy(showLandmarks = v) } }, stringResource(R.string.settings_landmarks), summary = "C3 · F3 · C4 · G4 · C5") }
                item {
                    SwitchPreference(s.showHands, { v -> state.updateSettings { it.copy(showHands = v) } }, stringResource(R.string.settings_show_hands),
                        summary = stringResource(R.string.settings_show_hands_summary))
                }
                item { SwitchPreference(s.monitorInput, { v -> state.updateSettings { it.copy(monitorInput = v) } }, stringResource(R.string.settings_monitor_input), summary = stringResource(R.string.settings_monitor_input_summary)) }
            }
        }
        SheetSection(stringResource(R.string.settings_section_follow))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { StepperPreference(s.ladder.startBpm, { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(startBpm = v)) } }, stringResource(R.string.settings_ladder_start_bpm), minValue = 30, maxValue = 200, step = 5) }
                item { StepperPreference(s.ladder.passScore, { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(passScore = v)) } }, stringResource(R.string.settings_ladder_pass_score), minValue = 50, maxValue = 100, step = 5) }
                item {
                    BasicComponent(
                        title = stringResource(R.string.settings_timing_tolerance),
                        summary = stringResource(R.string.settings_timing_tolerance_summary, s.timingTolerance.toleranceMs.toInt(), s.timingTolerance.fullCreditMs.toInt()),
                        endActions = {
                            Segments(
                                TimingTolerance.entries.map { stringResource(it.labelRes) },
                                s.timingTolerance.ordinal,
                                { i -> state.updateSettings { it.copy(timingTolerance = TimingTolerance.entries[i]) } },
                                Modifier.width(260.dp),
                            )
                        },
                    )
                }
                item {
                    SwitchPreference(
                        s.checkDuration,
                        { v -> state.updateSettings { it.copy(checkDuration = v) } },
                        stringResource(R.string.settings_check_duration),
                    )
                }
            }
        }
        SheetSection(stringResource(R.string.settings_section_pass))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { SwitchPreference(s.pass.requireBothHands, { v -> state.updateSettings { it.copy(pass = it.pass.copy(requireBothHands = v)) } }, stringResource(R.string.settings_pass_both_hands)) }
                item { StepperPreference(s.pass.percent, { v -> state.updateSettings { it.copy(pass = it.pass.copy(percent = v)) } }, stringResource(R.string.settings_pass_min_speed), minValue = 50, maxValue = 120, step = 5) }
                item { StepperPreference(s.pass.score, { v -> state.updateSettings { it.copy(pass = it.pass.copy(score = v)) } }, stringResource(R.string.settings_pass_min_score), minValue = 50, maxValue = 100, step = 5) }
            }
        }
        SheetSection(stringResource(R.string.settings_section_stats))
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item {
                    BasicComponent(
                        title = stringResource(R.string.settings_stats_today),
                        endActions = { Text(stringResource(R.string.settings_stats_today_value, stats.todayAttempts, stats.todayMinutes), color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                    )
                }
                item {
                    BasicComponent(
                        title = stringResource(R.string.settings_stats_streak),
                        summary = stringResource(R.string.settings_stats_total_days, stats.totalDays),
                        endActions = { Text(stringResource(R.string.settings_stats_streak_value, stats.streakDays), color = t.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                    )
                }
                item {
                    BasicComponent(
                        title = stringResource(R.string.settings_stats_total_hits),
                        endActions = { Text(stringResource(R.string.settings_stats_total_hits_value, stats.totalHits), color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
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
