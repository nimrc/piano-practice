package com.nimrc.piano.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.midi.BleMidiScanner
import com.nimrc.piano.midi.ConnectionStatus
import com.nimrc.piano.midi.MidiState
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.ui.screens.BeyerScreen
import com.nimrc.piano.ui.screens.IntervalScreen
import com.nimrc.piano.ui.screens.LiveScreen
import com.nimrc.piano.ui.screens.MetronomeScreen
import com.nimrc.piano.ui.screens.ScoreScreen
import com.nimrc.piano.ui.screens.SightReadingScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

enum class Tab(val zh: String, val glyph: String) {
    LIVE("实时", "♪"),
    SIGHT("识谱", "𝄞"),
    SCORE("跟弹", "▤"),
    BEYER("拜厄", "♫"),
    INTERVAL("音程", "⇅"),
    METRONOME("节拍器", "◔"),
}

@Composable
fun PianoApp(state: AppState) {
    var tab by rememberSaveable { mutableStateOf(Tab.LIVE) }
    var showDevices by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val midi by state.midi.state.collectAsStateWithLifecycle()
    val settings by state.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(midi.status, midi.connected?.id) {
        when (midi.status) {
            ConnectionStatus.LOST -> snackbar.showSnackbar("${midi.lost} 已断开，插回后会自动重连")
            ConnectionStatus.CONNECTED -> snackbar.showSnackbar("已连接 ${midi.connected?.name}")
            else -> Unit
        }
    }

    val compact = LocalConfiguration.current.screenHeightDp < 520
    CompositionLocalProvider(LocalCompact provides compact) {
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            NavigationRail {
                Spacer(Modifier.padding(top = 4.dp))
                for (t in Tab.entries) {
                    NavigationRailItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Text(t.glyph, fontSize = 20.sp) },
                        label = { Text(t.zh) },
                        alwaysShowLabel = !compact,
                    )
                }
            }
            Column(Modifier.fillMaxSize()) {
                TopBar(
                    title = tab.zh,
                    midi = midi,
                    naming = settings.naming,
                    onNaming = { n -> state.updateSettings { it.copy(naming = n) } },
                    onStatusClick = { showDevices = true },
                    onSettings = { showSettings = true },
                )
                HorizontalDivider()
                Box(Modifier.fillMaxSize()) {
                    when (tab) {
                        Tab.LIVE -> LiveScreen(state)
                        Tab.SIGHT -> SightReadingScreen(state)
                        Tab.SCORE -> ScoreScreen(state)
                        Tab.BEYER -> BeyerScreen(state) { tab = Tab.SCORE }
                        Tab.INTERVAL -> IntervalScreen(state)
                        Tab.METRONOME -> MetronomeScreen(state)
                    }
                }
            }
        }
    }

    }
    if (showDevices) DeviceDialog(state, midi) { showDevices = false }
    if (showSettings) SettingsDialog(state) { showSettings = false }
}

@Composable
private fun TopBar(
    title: String,
    midi: MidiState,
    naming: NoteNaming,
    onNaming: (NoteNaming) -> Unit,
    onStatusClick: () -> Unit,
    onSettings: () -> Unit,
) {
    val compact = LocalCompact.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 0.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow(Modifier.width(240.dp)) {
            SegmentedButton(naming == NoteNaming.LETTER, { onNaming(NoteNaming.LETTER) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("C D E", maxLines = 1, softWrap = false) }
            SegmentedButton(naming == NoteNaming.SOLFEGE, { onNaming(NoteNaming.SOLFEGE) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("do re mi", maxLines = 1, softWrap = false) }
        }
        ConnectionChip(midi, onStatusClick)
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "设置") }
    }
}

@Composable
fun ConnectionChip(midi: MidiState, onClick: () -> Unit) {
    val (dot, text) = when {
        !midi.supported -> Color.Gray to "设备不支持 MIDI · 屏幕键盘"
        midi.status == ConnectionStatus.CONNECTED -> Color(0xFF2E9E5B) to "${midi.connected?.name}${if (midi.canSend) " · 键盘发声" else ""}"
        midi.status == ConnectionStatus.CONNECTING -> Color(0xFFE0A100) to "正在连接…"
        midi.status == ConnectionStatus.LOST -> Color(0xFFD64545) to "${midi.lost} 已断开 · 等待重新插入"
        else -> Color.Gray to "未连接 MIDI · 屏幕键盘"
    }
    AssistChip(
        onClick = onClick,
        label = { Text(text, maxLines = 1) },
        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(dot)) },
        colors = AssistChipDefaults.assistChipColors(),
    )
}

@Composable
private fun DeviceDialog(state: AppState, midi: MidiState, onDismiss: () -> Unit) {
    val ble by state.ble.state.collectAsStateWithLifecycle()
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) state.ble.start()
    }
    AlertDialog(
        onDismissRequest = { state.ble.stop(); onDismiss() },
        confirmButton = { TextButton(onClick = { state.ble.stop(); onDismiss() }) { Text("关闭") } },
        title = { Text("MIDI 设备") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!midi.supported) Text("这台设备没有 MIDI 支持（android.software.midi），只能用屏幕键盘。")
                midi.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (midi.devices.isEmpty()) {
                    Text("没有发现 MIDI 设备。用 USB OTG 线接上键盘后会自动连接。")
                }
                for (d in midi.devices) {
                    val current = midi.connected?.id == d.id
                    Surface(
                        onClick = { state.midi.connect(d.id) },
                        shape = MaterialTheme.shapes.small,
                        tonalElevation = if (current) 4.dp else 0.dp,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Text((if (current) "● " else "") + d.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${d.transport.zh} · 输出 ${d.outputs} · 输入 ${d.inputs}" +
                                    if (d.outputs == 0) " · 不能作为输入" else "",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("蓝牙 MIDI", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(
                        enabled = !ble.scanning,
                        onClick = { permissions.launch(BleMidiScanner.permissions) },
                    ) { Text(if (ble.scanning) "扫描中…" else "扫描") }
                }
                ble.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                for (c in ble.found) {
                    TextButton(onClick = { state.ble.stop(); state.midi.connectBluetooth(c.device) }) {
                        Text("${c.name}  (${c.address})")
                    }
                }
            }
        },
    )
}

@Composable
private fun SettingsDialog(state: AppState, onDismiss: () -> Unit) {
    val s by state.settings.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
        title = { Text("设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingSwitch("黑键用降号拼写（D♭ 而不是 C♯）", s.preferFlat) { v -> state.updateSettings { it.copy(preferFlat = v) } }
                SettingSwitch("显示锚点辅助线（C3 · F3 · C4 · G4 · C5）", s.showLandmarks) { v -> state.updateSettings { it.copy(showLandmarks = v) } }
                SettingSwitch("App 跟随 MIDI 输入发声（键盘没有喇叭时打开）", s.monitorInput) { v -> state.updateSettings { it.copy(monitorInput = v) } }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("渐进提速（跟弹 · 按速度）", fontWeight = FontWeight.SemiBold)
                SettingStepper("起始速度", s.ladder.start, "%", 30..100, 5) { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(start = v)) } }
                SettingStepper("每次提速", s.ladder.step, "%", 1..20, 1) { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(step = v)) } }
                SettingStepper("提速需要的分数", s.ladder.passScore, " 分", 50..100, 5) { v -> state.updateSettings { it.copy(ladder = it.ladder.copy(passScore = v)) } }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("拜厄过关标准", fontWeight = FontWeight.SemiBold)
                SettingSwitch("必须双手", s.pass.requireBothHands) { v -> state.updateSettings { it.copy(pass = it.pass.copy(requireBothHands = v)) } }
                SettingStepper("速度至少", s.pass.percent, "%", 50..120, 5) { v -> state.updateSettings { it.copy(pass = it.pass.copy(percent = v)) } }
                SettingStepper("总分至少", s.pass.score, " 分", 50..100, 5) { v -> state.updateSettings { it.copy(pass = it.pass.copy(score = v)) } }
            }
        },
    )
}

@Composable
fun SettingStepper(label: String, value: Int, unit: String, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TextButton(onClick = { onChange((value - step).coerceIn(range)) }, enabled = value > range.first) { Text("−") }
        Text("$value$unit", Modifier.width(56.dp), fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { onChange((value + step).coerceIn(range)) }, enabled = value < range.last) { Text("+") }
    }
}

@Composable
fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked, onChange)
    }
}

/** Practice counters: big numbers with labels, or one line of text on a short screen. */
@Composable
fun Stats(vararg stats: Pair<String, String>) {
    if (LocalCompact.current) {
        Text(stats.joinToString("  ") { (label, value) -> "$label $value" }, fontWeight = FontWeight.SemiBold)
    } else {
        stats.forEach { (label, value) -> StatBox(label, value) }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
