package com.nimrc.piano.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import com.nimrc.piano.ui.FeedbackLine
import com.nimrc.piano.ui.GlassSheet
import com.nimrc.piano.ui.Grow
import com.nimrc.piano.ui.Mark
import com.nimrc.piano.ui.PrimaryPill
import com.nimrc.piano.ui.Segments
import com.nimrc.piano.ui.SheetSection
import com.nimrc.piano.ui.SoftPill
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.Toggle
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.VolumeUp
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.InputEvent
import com.nimrc.piano.R
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.midiLabel
import com.nimrc.piano.practice.IntervalConfig
import com.nimrc.piano.practice.IntervalMode
import com.nimrc.piano.practice.IntervalQuestion
import com.nimrc.piano.practice.IntervalQuiz
import com.nimrc.piano.practice.IntervalResult
import com.nimrc.piano.ui.GrandStaff
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.NoteKind
import com.nimrc.piano.ui.StaffChord
import com.nimrc.piano.ui.Stats
import com.nimrc.piano.ui.labelRes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntervalScreen(state: AppState) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("interval_prefs", Context.MODE_PRIVATE) }
    val settings by state.settings.collectAsStateWithLifecycle()
    var mode by remember {
        val saved = prefs.getString("mode", null)
        mutableStateOf(runCatching { IntervalMode.valueOf(saved!!) }.getOrDefault(IntervalMode.PLAY_SECOND))
    }
    var enabled by remember {
        val saved = prefs.getStringSet("enabled", null)
            ?.mapNotNull { runCatching { Interval.valueOf(it) }.getOrNull() }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: Interval.BEGINNER
        mutableStateOf(saved)
    }
    var directions by remember {
        val saved = prefs.getStringSet("directions", null)
            ?.mapNotNull { runCatching { IntervalDirection.valueOf(it) }.getOrNull() }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf(IntervalDirection.UP)
        mutableStateOf(saved)
    }
    var harmonic by remember { mutableStateOf(prefs.getBoolean("harmonic", false)) }

    fun setMode(next: IntervalMode) {
        mode = next
        prefs.edit().putString("mode", next.name).apply()
    }

    fun setEnabled(next: Set<Interval>) {
        enabled = next
        prefs.edit().putStringSet("enabled", next.mapTo(HashSet()) { it.name }).apply()
    }

    fun setDirections(next: Set<IntervalDirection>) {
        directions = next
        prefs.edit().putStringSet("directions", next.mapTo(HashSet()) { it.name }).apply()
    }

    fun setHarmonic(next: Boolean) {
        harmonic = next
        prefs.edit().putBoolean("harmonic", next).apply()
    }

    val compact = LocalCompact.current
    val config = IntervalConfig(mode, enabled, directions, harmonic)
    val quiz = remember(config) { IntervalQuiz(config) }
    var version by remember { mutableIntStateOf(0) }
    var feedback by remember(quiz) { mutableStateOf<String?>(null) }
    var good by remember(quiz) { mutableStateOf(false) }
    var wrongKey by remember(quiz) { mutableStateOf<Int?>(null) }
    var solved by remember(quiz) { mutableStateOf<IntervalQuestion?>(null) }

    fun playQuestion(q: IntervalQuestion) {
        val pair = listOf(q.root.midi, q.second.midi)
        if (harmonic) state.playReference(pair, 1400.0) else state.playReference(pair, 800.0, 750.0)
    }

    fun onResult(r: IntervalResult?) {
        when (r) {
            is IntervalResult.Correct -> {
                good = true
                wrongKey = null
                solved = r.question
                feedback = context.getString(
                    R.string.interval_feedback_correct,
                    r.question.root.label(settings.naming),
                    r.question.second.label(settings.naming),
                    context.getString(r.question.interval.labelRes),
                )
            }
            is IntervalResult.Wrong -> {
                good = false
                wrongKey = r.played
                feedback = when {
                    r.played != null -> context.getString(R.string.interval_feedback_wrong_key, midiLabel(r.played, settings.naming, settings.preferFlat))
                    r.chosen != null -> context.getString(
                        if (mode == IntervalMode.EAR) R.string.interval_feedback_wrong_ear else R.string.interval_feedback_wrong_visual,
                        context.getString(r.chosen.labelRes),
                    )
                    else -> context.getString(R.string.interval_feedback_retry)
                }
            }
            else -> Unit
        }
        version++
    }

    OnInput(state) { e -> if (e is InputEvent.NoteOn) onResult(quiz.onNote(e.midi)) }

    val q = remember(quiz, version) { quiz.question }
    LaunchedEffect(q, mode) { if (mode == IntervalMode.EAR) playQuestion(q) }

    val prompt = when (mode) {
        IntervalMode.PLAY_SECOND -> stringResource(
            if (q.direction == IntervalDirection.UP) R.string.interval_prompt_play_up else R.string.interval_prompt_play_down,
            q.root.label(settings.naming),
            stringResource(q.interval.labelRes),
        )
        IntervalMode.NAME_SHOWN -> stringResource(R.string.interval_prompt_name)
        IntervalMode.EAR -> stringResource(R.string.interval_prompt_ear)
    }
    val chords = buildList {
        solved?.let { s ->
            add(StaffChord(listOf(s.root, s.second), 0.02f, NoteKind.HIT, clef = s.clef))
        }
        when (mode) {
            IntervalMode.PLAY_SECOND -> {
                add(StaffChord(listOf(q.root), 0.3f, NoteKind.TARGET, clef = q.clef, label = q.root.label(settings.naming)))
                wrongKey?.let { add(StaffChord(listOf(SpelledNote.fromMidi(it, settings.preferFlat)), 0.55f, NoteKind.WRONG, clef = q.clef)) }
            }
            IntervalMode.NAME_SHOWN -> {
                if (harmonic) {
                    add(StaffChord(listOf(q.root, q.second), 0.4f, NoteKind.TARGET, clef = q.clef))
                } else {
                    add(StaffChord(listOf(q.root), 0.3f, NoteKind.TARGET, clef = q.clef))
                    add(StaffChord(listOf(q.second), 0.5f, NoteKind.TARGET, clef = q.clef))
                }
                wrongKey?.let { add(StaffChord(listOf(SpelledNote.fromMidi(it, settings.preferFlat)), 0.75f, NoteKind.WRONG, clef = q.clef)) }
            }
            IntervalMode.EAR -> Unit
        }
    }

    val t = LocalTokens.current
    var showOptions by remember { mutableStateOf(false) }
    fun next() {
        quiz.nextQuestion(); solved = null; wrongKey = null; feedback = null; version++
    }

    TopBarActions {
        Segments(IntervalMode.entries.map { stringResource(it.labelRes) }, IntervalMode.entries.indexOf(mode), { setMode(IntervalMode.entries[it]) }, Modifier.width(if (compact) 340.dp else 400.dp))
        Grow()
        SoftPill(
            if (compact) null else stringResource(if (mode == IntervalMode.EAR) R.string.interval_replay else R.string.interval_listen),
            { playQuestion(q) },
            icon = COUIIcons.VolumeUp,
            desc = stringResource(R.string.interval_listen),
        )
        PrimaryPill(stringResource(R.string.interval_next), ::next, icon = if (compact) null else COUIIcons.ChevronForward)
        SoftPill(null, { showOptions = true }, icon = COUIIcons.More, desc = stringResource(R.string.interval_options_title))
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Title(prompt, size = if (compact) 20.sp else 26.sp)
                val f = feedback
                if (f != null) FeedbackLine(f, if (good) Mark.CORRECT else Mark.WRONG, size = if (compact) 17.sp else 22.sp)
            }
            Stats(
                stringResource(R.string.stat_correct) to "${quiz.correct}",
                stringResource(R.string.stat_wrong) to "${quiz.wrong}",
                stringResource(R.string.stat_accuracy) to percent(quiz.accuracy),
                stringResource(R.string.stat_streak) to "${quiz.streak}",
            )
        }
        GrandStaff(
            chords,
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
            settings.showLandmarks,
            // The solved pair may sit on the other staff; keep the grand staff while it shows.
            only = if (compact && (solved == null || solved?.clef == q.clef)) q.clef else null,
        )
        if (mode != IntervalMode.PLAY_SECOND) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (iv in Interval.entries.filter { it in enabled }) {
                    SoftPill(stringResource(iv.labelRes), { onResult(quiz.answer(iv)) }, Modifier.widthIn(min = if (compact) 64.dp else 96.dp))
                }
            }
        }
        val marks = buildMap<Int, Color> {
            if (mode == IntervalMode.PLAY_SECOND) put(q.root.midi, t.accent.copy(alpha = 0.55f))
            wrongKey?.let { put(it, t.wrong) }
        }
        val glyphs = buildMap { wrongKey?.let { put(it, "✗") } }
        // 听辨 is answered with the buttons; keys are ignored there.
        if (mode != IntervalMode.EAR) Keyboard(state, marks = marks, glyphs = glyphs, height = 120.dp)
    }

    GlassSheet(showOptions, stringResource(R.string.interval_options_title), { showOptions = false }) {
        SheetSection(stringResource(R.string.interval_section_direction))
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (d in IntervalDirection.entries) {
                Toggle(stringResource(d.labelRes), d in directions, { setDirections(if (d in directions && directions.size > 1) directions - d else directions + d) })
            }
            if (mode != IntervalMode.PLAY_SECOND) {
                Toggle(stringResource(R.string.interval_harmonic), harmonic, { setHarmonic(!harmonic) })
            }
        }
        SheetSection(stringResource(R.string.interval_section_range, enabled.size))
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (iv in Interval.entries) {
                Toggle(stringResource(iv.labelRes), iv in enabled, { setEnabled(if (iv in enabled && enabled.size > 1) enabled - iv else enabled + iv) })
            }
        }
    }
}
