package com.nimrc.piano.ui.screens

import android.content.Context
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.R
import com.nimrc.piano.practice.Rhythm
import com.nimrc.piano.practice.RhythmHit
import com.nimrc.piano.practice.TapTempo
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.TestTags
import com.nimrc.piano.ui.localizedVerdict
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.TextStyle
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.Grow
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.PaperCard
import com.nimrc.piano.ui.PrimaryPill
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.Toggle
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.preference.StepperPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun MetronomeScreen(state: AppState) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("metronome_prefs", Context.MODE_PRIVATE) }
    var bpm by remember { mutableIntStateOf(prefs.getInt("bpm", 80).coerceIn(TapTempo.MIN_BPM, TapTempo.MAX_BPM)) }
    var beats by remember { mutableIntStateOf(prefs.getInt("beats", 4).coerceIn(1, 12)) }
    var unit by remember { mutableIntStateOf(prefs.getInt("unit", 4).let { if (it in listOf(2, 4, 8)) it else 4 }) }
    var accent by remember { mutableStateOf(prefs.getBoolean("accent", true)) }
    var running by remember { mutableStateOf(false) }
    var detect by remember { mutableStateOf(prefs.getBoolean("detect", true)) }
    var subdivision by remember { mutableIntStateOf(prefs.getInt("subdivision", 1).let { if (it in listOf(1, 2, 4)) it else 1 }) }

    fun setBpm(next: Int) {
        val clamped = next.coerceIn(TapTempo.MIN_BPM, TapTempo.MAX_BPM)
        bpm = clamped
        prefs.edit().putInt("bpm", clamped).apply()
    }

    fun setBeats(next: Int) {
        val clamped = next.coerceIn(1, 12)
        beats = clamped
        prefs.edit().putInt("beats", clamped).apply()
    }

    fun setUnit(next: Int) {
        unit = next
        prefs.edit().putInt("unit", next).apply()
    }

    fun setTimeSig(nextBeats: Int, nextUnit: Int) {
        val clamped = nextBeats.coerceIn(1, 12)
        beats = clamped
        unit = nextUnit
        prefs.edit().putInt("beats", clamped).putInt("unit", nextUnit).apply()
    }

    fun setAccent(next: Boolean) {
        accent = next
        prefs.edit().putBoolean("accent", next).apply()
    }

    fun setDetect(next: Boolean) {
        detect = next
        prefs.edit().putBoolean("detect", next).apply()
    }

    fun setSubdivision(next: Int) {
        subdivision = next
        prefs.edit().putInt("subdivision", next).apply()
    }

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

    val t = LocalTokens.current
    var showOptions by remember { mutableStateOf(false) }

    TopBarActions {
        for ((b, u) in listOf(2 to 4, 3 to 4, 4 to 4, 6 to 8)) {
            Toggle("$b/$u", beats == b && unit == u, { setTimeSig(b, u) })
        }
        Grow()
        PrimaryPill(stringResource(if (running) R.string.action_stop else R.string.action_start), { running = !running }, icon = if (running) COUIIcons.Pause else COUIIcons.Play)
        SoftPill(null, { showOptions = true }, icon = COUIIcons.More, desc = stringResource(R.string.metronome_options_title))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            PaperCard(Modifier.weight(1f).fillMaxHeight(), padding = if (compact) 12.dp else 24.dp) {
                Row(
                    Modifier
                        .testTag(TestTags.METRONOME_BPM)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text("$bpm", color = t.ink, style = TextStyle(fontFamily = t.serif, fontWeight = t.figureWeight, fontSize = if (compact) 64.sp else 112.sp, lineHeight = if (compact) 64.sp else 112.sp))
                    Text(" BPM · $beats/$unit", Modifier.padding(bottom = if (compact) 8.dp else 18.dp), color = t.secondary, fontSize = if (compact) 18.sp else 24.sp)
                }
                Slider(
                    value = bpm.toFloat(),
                    onValueChange = { setBpm(it.roundToInt()) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    valueRange = TapTempo.MIN_BPM.toFloat()..TapTempo.MAX_BPM.toFloat(),
                    showKeyPoints = false,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in BPM_PRESETS) SoftPill("$p", { setBpm(p) }, selected = bpm == p)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (d in listOf(-5, -1, 1, 5)) {
                        SoftPill(if (d > 0) "+$d" else "−${-d}", { setBpm(bpm + d) })
                    }
                    Grow()
                    PrimaryPill("Tap", { tap.tap(System.currentTimeMillis())?.let(::setBpm) }, accent = true)
                }
            }
            PaperCard(Modifier.weight(1f).fillMaxHeight(), padding = if (compact) 12.dp else 24.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (i in 0 until beats) {
                        val on = i == beatIndex
                        val fresh = on && phase < 0.25
                        val down = i == 0 && accent
                        val size = if (compact) (if (down) 34.dp else 26.dp) else (if (down) 52.dp else 40.dp)
                        // The downbeat is bigger and ringed, so it reads without colour.
                        Box(
                            Modifier.size(size).clip(CircleShape)
                                .background(
                                    when {
                                        fresh -> t.accent
                                        on -> t.accent.copy(alpha = 0.35f)
                                        else -> t.chip
                                    },
                                )
                                .then(if (down) Modifier.border(3.dp, t.ink.copy(alpha = 0.6f), CircleShape) else Modifier),
                        )
                    }
                }
                Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
                if (detect) {
                    val last = hits.lastOrNull()
                    FeedbackLine(
                        last?.localizedVerdict(context) ?: stringResource(if (running) R.string.metronome_prompt_running else R.string.metronome_prompt_idle),
                        when {
                            last == null -> Mark.INFO
                            abs(last.deviationMs) <= Rhythm.ON_TIME_MS -> Mark.CORRECT
                            abs(last.deviationMs) <= 60 -> Mark.MISSED
                            else -> Mark.WRONG
                        },
                        size = if (compact) 22.sp else 34.sp,
                    )
                    if (hits.isNotEmpty()) {
                        val mean = hits.map { it.deviationMs }.average()
                        val spread = hits.map { abs(it.deviationMs) }.average()
                        Text(
                            stringResource(
                                if (mean < 0) R.string.metronome_stats_early else R.string.metronome_stats_late,
                                hits.size,
                                abs(mean).roundToInt(),
                                spread.roundToInt(),
                            ),
                            color = t.secondary,
                            fontSize = 16.sp,
                        )
                        DeviationStrip(hits)
                    }
                } else {
                    Text(stringResource(R.string.metronome_detect_off), color = t.secondary, fontSize = 16.sp)
                }
            }
        }
        Keyboard(state, low = 48, high = 72, height = 110.dp)
    }

    GlassSheet(showOptions, stringResource(R.string.metronome_options_title), { showOptions = false }) {
        PaperCard(padding = 0.dp) {
            CardListGroup {
                item { StepperPreference(beats, ::setBeats, stringResource(R.string.metronome_beats_per_bar), minValue = 1, maxValue = 12) }
                item {
                    BasicComponent(title = stringResource(R.string.metronome_beat_unit), endActions = {
                        Segments(
                            listOf(
                                stringResource(R.string.metronome_unit_half),
                                stringResource(R.string.metronome_unit_quarter),
                                stringResource(R.string.metronome_unit_eighth),
                            ),
                            listOf(2, 4, 8).indexOf(unit).coerceAtLeast(0),
                            { setUnit(listOf(2, 4, 8)[it]) },
                            Modifier.width(250.dp),
                        )
                    })
                }
                item { SwitchPreference(accent, ::setAccent, stringResource(R.string.metronome_accent_downbeat)) }
                item { SwitchPreference(detect, ::setDetect, stringResource(R.string.metronome_rhythm_check), summary = stringResource(R.string.metronome_rhythm_check_summary)) }
                if (detect) {
                    item {
                        BasicComponent(title = stringResource(R.string.metronome_align_to), endActions = {
                            val subs = listOf(
                                1 to stringResource(R.string.metronome_sub_beat),
                                2 to stringResource(R.string.metronome_sub_half),
                                4 to stringResource(R.string.metronome_sub_quarter),
                            )
                            Segments(subs.map { it.second }, subs.indexOfFirst { it.first == subdivision }.coerceAtLeast(0), { setSubdivision(subs[it].first) }, Modifier.width(260.dp))
                        })
                    }
                }
            }
        }
    }
}

private val BPM_PRESETS = listOf(60, 72, 80, 92, 100, 120)

@Composable
private fun DeviationStrip(hits: List<RhythmHit>) {
    // Each press as a dot: left of center is early, right is late, ±150 ms at the edges.
    val t = LocalTokens.current
    val ok = t.correct
    val off = t.wrong
    val early = t.missed
    val axis = t.tertiary
    val desc = stringResource(R.string.metronome_deviation_desc, hits.size)
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .testTag(TestTags.DEVIATION_STRIP)
            .semantics { contentDescription = desc },
    ) {
        val mid = size.width / 2
        drawLine(axis, androidx.compose.ui.geometry.Offset(mid, 0f), androidx.compose.ui.geometry.Offset(mid, size.height), 2f)
        hits.forEachIndexed { i, h ->
            val x = mid + (h.deviationMs / 150.0).coerceIn(-1.0, 1.0).toFloat() * (mid - 10)
            val y = size.height * (i + 1) / (hits.size + 1)
            val c = if (abs(h.deviationMs) <= Rhythm.ON_TIME_MS) ok else if (h.deviationMs < 0) early else off
            drawCircle(c, 6f * density / 2, androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}
