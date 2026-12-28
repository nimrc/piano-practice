package com.nimrc.piano.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.R
import com.nimrc.piano.midi.Onsets
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.identifyChord
import com.nimrc.piano.ui.GrandStaff
import com.nimrc.piano.ui.Grow
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.TestTags
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.localizedDescribe
import com.nimrc.piano.ui.localizedName
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.Text
import com.nimrc.piano.ui.NoteKind
import com.nimrc.piano.ui.StaffChord

@Composable
fun LiveScreen(state: AppState) {
    val sounding by state.input.sounding.collectAsStateWithLifecycle()
    val pedal by state.input.pedal.collectAsStateWithLifecycle()
    val settings by state.settings.collectAsStateWithLifecycle()
    // The last few notes or chords, grouped by onset so legato and resting fingers stay separate.
    var onsets by remember { mutableStateOf(Onsets()) }
    OnInput(state) { onsets = onsets.on(it) }

    val context = LocalContext.current
    val shown = onsets.latest
    val live = shown.any { it in sounding }
    val notes = shown.sorted().map { SpelledNote.fromMidi(it, settings.preferFlat) }
    val names = notes.joinToString("  ") { it.label(settings.naming) }
    val chord = identifyChord(shown)?.localizedName(context, settings.naming, settings.preferFlat)
    val position = notes.singleOrNull()?.let { StaffLayout.localizedDescribe(context, it.diatonicStep, StaffLayout.autoClef(it.midi)) }

    val chords = buildList {
        onsets.groups.dropLast(1).takeLast(3).forEachIndexed { i, keys ->
            add(StaffChord(keys.sorted().map { SpelledNote.fromMidi(it, settings.preferFlat) }, 0.08f + i * 0.2f, NoteKind.QUEUE))
        }
        if (notes.isNotEmpty()) {
            add(StaffChord(notes, 0.78f, if (live) NoteKind.LIVE else NoteKind.TARGET))
        }
    }

    val t = LocalTokens.current
    val compact = LocalCompact.current

    TopBarActions(keepTitle = true) {
        Grow()
        // Lit while the sustain pedal is down; a filled dot, not just a colour change.
        Text(
            stringResource(if (pedal) R.string.live_pedal_down else R.string.live_pedal_up),
            Modifier.testTag(TestTags.LIVE_PEDAL),
            color = if (pedal) t.accent else t.tertiary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Title(
                names.ifEmpty { "--" },
                Modifier.testTag(TestTags.LIVE_NOTE_TITLE),
                size = if (compact) 36.sp else 56.sp,
                color = if (live) t.ink else t.secondary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    chord ?: position ?: if (shown.isEmpty()) stringResource(R.string.live_prompt) else "",
                    color = if (chord != null) t.accent else t.text,
                    fontSize = if (compact) 18.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (chord != null && position == null) Text(stringResource(R.string.live_note_count, shown.size), color = t.secondary, fontSize = 15.sp)
            }
        }
        GrandStaff(chords, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), settings.showLandmarks)
        Spacer(Modifier.padding(2.dp))
        Keyboard(state)
    }
}
