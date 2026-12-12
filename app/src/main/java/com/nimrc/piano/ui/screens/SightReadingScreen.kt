package com.nimrc.piano.ui.screens

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.KeySignature
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.isWhiteKey
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.ClefChoice
import com.nimrc.piano.practice.Judgement
import com.nimrc.piano.practice.SightMode
import com.nimrc.piano.practice.SightReadingConfig
import com.nimrc.piano.practice.SightReadingSession
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.GrandStaff
import com.nimrc.piano.ui.Grow
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.NoteKind
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SheetSection
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.StaffChord
import com.nimrc.piano.ui.Stats
import com.nimrc.piano.ui.Toggle
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.RangeSlider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.VolumeUp
import kotlinx.coroutines.delay

private fun loadSightRange(prefs: SharedPreferences, clef: ClefChoice): Pair<Int, Int> {
    val def = SightReadingConfig.defaultRange(clef)
    val allowed = SightReadingConfig.allowedRange(clef)
    val lo = prefs.getInt("low_${clef.name}", def.first).coerceIn(allowed.first, allowed.last)
    val hi = prefs.getInt("high_${clef.name}", def.last).coerceIn(allowed.first, allowed.last)
    return if (hi > lo && isWhiteKey(lo) && isWhiteKey(hi)) lo to hi else def.first to def.last
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SightReadingScreen(state: AppState) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sight_prefs", Context.MODE_PRIVATE) }
    val settings by state.settings.collectAsStateWithLifecycle()
    var clef by remember {
        val saved = prefs.getString("clef", null)
        mutableStateOf(runCatching { ClefChoice.valueOf(saved!!) }.getOrDefault(ClefChoice.TREBLE))
    }
    var range by remember { mutableStateOf(loadSightRange(prefs, clef)) }
    var accidentals by remember { mutableStateOf(prefs.getBoolean("accidentals", false)) }
    var keySignature by remember {
        val saved = prefs.getString("keySignature", null)
        mutableStateOf(runCatching { KeySignature.valueOf(saved!!) }.getOrDefault(KeySignature.C))
    }
    var sightMode by remember {
        val saved = prefs.getString("sightMode", null)
        mutableStateOf(runCatching { SightMode.valueOf(saved!!) }.getOrDefault(SightMode.SINGLE))
    }
    var hint by remember { mutableStateOf(prefs.getBoolean("hint", false)) }

    fun setClef(next: ClefChoice) {
        clef = next
        range = loadSightRange(prefs, next)
        prefs.edit().putString("clef", next.name).apply()
    }

    fun setRange(lo: Int, hi: Int) {
        range = lo to hi
        prefs.edit().putInt("low_${clef.name}", lo).putInt("high_${clef.name}", hi).apply()
    }

    fun setAccidentals(next: Boolean) {
        accidentals = next
        prefs.edit().putBoolean("accidentals", next).apply()
    }

    fun setKeySignature(next: KeySignature) {
        keySignature = next
        prefs.edit().putString("keySignature", next.name).apply()
    }

    fun setSightMode(next: SightMode) {
        sightMode = next
        prefs.edit().putString("sightMode", next.name).apply()
    }

    fun setHint(next: Boolean) {
        hint = next
        prefs.edit().putBoolean("hint", next).apply()
    }

    val config = SightReadingConfig(clef, range.first, range.second, accidentals, keySignature, sightMode)
    val session = remember(config) { SightReadingSession(config) }
    var version by remember { mutableIntStateOf(0) }
    var wrongKey by remember(session) { mutableStateOf<Int?>(null) }
    var hitFlash by remember(session) { mutableStateOf<Pair<List<SpelledNote>, Clef>?>(null) }
    var message by remember(session) {
        mutableStateOf(if (sightMode == SightMode.SINGLE) "看谱弹出第一个音" else "看谱弹出目标${sightMode.zh}")
    }

    OnInput(state) { e ->
        if (e !is InputEvent.NoteOn) return@OnInput
        when (val j = session.onNote(e.midi)) {
            is Judgement.Correct -> {
                hitFlash = j.target.notes to j.target.clef
                wrongKey = null
                val names = j.target.notes.joinToString(" ") { it.label(settings.naming) }
                message = "正确！$names · ${j.reactionMs} ms"
            }
            is Judgement.Partial -> {
                wrongKey = null
                message = "已按对 ${j.played.size}/${j.target.notes.size} 个音，继续补齐"
            }
            is Judgement.Wrong -> {
                wrongKey = j.played
                message = "错音：你弹的是 ${midiLabel(j.played, settings.naming, keySignature.preferFlat || settings.preferFlat)}，再试一次"
            }
        }
        version++
    }
    LaunchedEffect(hitFlash) {
        if (hitFlash != null) {
            delay(350)
            hitFlash = null
        }
    }

    // session is plain Kotlin; version makes Compose re-read it after each judged key.
    val queue = remember(session, version) { session.queue }
    val remainingMidis = remember(session, version) { session.remainingMidis }
    val target = queue.first()
    val chords = buildList {
        hitFlash?.let { (notes, c) -> add(StaffChord(notes, 0.02f, NoteKind.HIT, clef = c)) }
        add(
            StaffChord(
                target.notes,
                0.2f,
                NoteKind.TARGET,
                clef = target.clef,
                label = if (hint) target.notes.joinToString(" ") { it.label(settings.naming) } else null,
            ),
        )
        wrongKey?.let {
            add(StaffChord(listOf(SpelledNote.fromMidi(it, keySignature.preferFlat || settings.preferFlat)), 0.34f, NoteKind.WRONG, clef = target.clef))
        }
        queue.drop(1).forEachIndexed { i, qTarget -> add(StaffChord(qTarget.notes, 0.55f + i * 0.17f, NoteKind.QUEUE, clef = qTarget.clef)) }
    }
    val allowed = SightReadingConfig.allowedRange(clef)
    val whites = allowed.filter(::isWhiteKey)

    val t = LocalTokens.current
    val compact = LocalCompact.current
    var showOptions by remember { mutableStateOf(false) }

    TopBarActions {
        Segments(ClefChoice.entries.map { it.zh }, ClefChoice.entries.indexOf(clef), { setClef(ClefChoice.entries[it]) }, Modifier.width(if (compact) 220.dp else 300.dp))
        Toggle("显示音名", hint, { setHint(!hint) })
        Grow()
        SoftPill(if (compact) null else "听目标音", { state.playReference(target.notes.map { it.midi }) }, icon = COUIIcons.VolumeUp, desc = "听目标音")
        SoftPill("跳过", { session.skip(); wrongKey = null; version++ })
        SoftPill(null, { showOptions = true }, icon = COUIIcons.More, desc = "识谱选项")
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FeedbackLine(
                message,
                when {
                    wrongKey != null -> Mark.WRONG
                    message.startsWith("正确") || message.startsWith("已按对") -> Mark.CORRECT
                    else -> Mark.INFO
                },
                Modifier.weight(1f),
                size = if (compact) 18.sp else 26.sp,
            )
            Stats("✓ 正确" to "${session.correct}", "✗ 错误" to "${session.wrong}", "正确率" to percent(session.accuracy), "连对" to "${session.streak}", "平均反应" to (session.averageReactionMs?.let { "%.1fs".format(it / 1000.0) } ?: "--"))
        }
        GrandStaff(
            chords,
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
            settings.showLandmarks,
            only = if (compact && clef != ClefChoice.GRAND) target.clef else null,
            keySignature = keySignature,
        )
        if (hint) {
            Text(
                target.notes.joinToString(" · ") { StaffLayout.describe(it.diatonicStep, target.clef) },
                Modifier.padding(horizontal = 20.dp),
                color = t.secondary,
                fontSize = 16.sp,
            )
        }
        val marks = buildMap<Int, Color> {
            if (hint) {
                for (m in remainingMidis) put(m, t.accent.copy(alpha = 0.55f))
            }
            wrongKey?.let { put(it, t.wrong) }
        }
        val glyphs = buildMap {
            if (hint) {
                for (m in remainingMidis) put(m, "•")
            }
            wrongKey?.let { put(it, "✗") }
        }
        Keyboard(state, low = minOf(36, allowed.first), high = maxOf(84, allowed.last).coerceAtMost(96), marks = marks, glyphs = glyphs)
    }

    GlassSheet(showOptions, "识谱选项", { showOptions = false }) {
        SheetSection("题型")
        Segments(
            SightMode.entries.map { it.zh },
            SightMode.entries.indexOf(sightMode),
            { setSightMode(SightMode.entries[it]) },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        SheetSection("调号")
        FlowRow(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (k in KeySignature.entries) {
                Toggle(k.zh, keySignature == k, { setKeySignature(k) })
            }
        }
        SheetSection("音域 ${midiLabel(range.first, settings.naming)} – ${midiLabel(range.second, settings.naming)}")
        RangeSlider(
            value = whites.indexOf(range.first).coerceAtLeast(0).toFloat()..whites.indexOf(range.second).coerceAtLeast(0).toFloat(),
            onValueChange = { r ->
                val lo = whites[r.start.toInt()]
                val hi = whites[r.endInclusive.toInt()]
                if (hi > lo) setRange(lo, hi)
            },
            modifier = Modifier.padding(horizontal = 16.dp),
            valueRange = 0f..(whites.size - 1).toFloat(),
            steps = whites.size - 2,
        )
        SheetSection("音符")
        Row(Modifier.padding(horizontal = 16.dp)) { Toggle("含升降号", accidentals, { setAccidentals(!accidentals) }) }
    }
}
