package com.nimrc.piano.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.nameChord
import com.nimrc.piano.ui.GrandStaff
import com.nimrc.piano.ui.Grow
import com.nimrc.piano.ui.LocalCompact
import com.nimrc.piano.ui.Title
import com.nimrc.piano.ui.TopBarActions
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.Text
import com.nimrc.piano.ui.NoteKind
import com.nimrc.piano.ui.StaffChord

@Composable
fun LiveScreen(state: AppState) {
    val sounding by state.input.sounding.collectAsStateWithLifecycle()
    val pedal by state.input.pedal.collectAsStateWithLifecycle()
    val settings by state.settings.collectAsStateWithLifecycle()
    // The last few chords, oldest first; the widest set of keys while something sounds.
    val trail = remember { mutableStateListOf<Set<Int>>() }
    var peak by remember { mutableStateOf<Set<Int>>(emptySet()) }

    LaunchedEffect(sounding) {
        if (sounding.isEmpty()) {
            if (peak.isNotEmpty()) {
                trail += peak
                while (trail.size > 4) trail.removeAt(0)
            }
            peak = emptySet()
        } else {
            peak = peak + sounding
        }
    }

    val shown = sounding.ifEmpty { trail.lastOrNull().orEmpty() }
    val notes = shown.sorted().map { SpelledNote.fromMidi(it, settings.preferFlat) }
    val names = notes.joinToString("  ") { it.label(settings.naming) }
    val chord = nameChord(shown, settings.naming, settings.preferFlat)
    val position = notes.singleOrNull()?.let { StaffLayout.describe(it.diatonicStep, StaffLayout.autoClef(it.midi)) }

    val chords = buildList {
        val past = if (sounding.isEmpty()) trail.dropLast(1) else trail.toList()
        past.takeLast(3).forEachIndexed { i, keys ->
            add(StaffChord(keys.sorted().map { SpelledNote.fromMidi(it, settings.preferFlat) }, 0.08f + i * 0.2f, NoteKind.QUEUE))
        }
        if (notes.isNotEmpty()) {
            add(StaffChord(notes, 0.78f, if (sounding.isEmpty()) NoteKind.TARGET else NoteKind.LIVE))
        }
    }

    val t = LocalTokens.current
    val compact = LocalCompact.current

    TopBarActions(keepTitle = true) {
        Grow()
        // Lit while the sustain pedal is down; a filled dot, not just a colour change.
        Text(if (pedal) "● 延音踏板" else "○ 延音踏板", color = if (pedal) t.accent else t.tertiary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Title(names.ifEmpty { "--" }, size = if (compact) 36.sp else 56.sp, color = if (sounding.isEmpty()) t.secondary else t.ink)
            Column(Modifier.weight(1f)) {
                Text(
                    chord ?: position ?: if (shown.isEmpty()) "弹奏键盘，或点下方琴键" else "",
                    color = if (chord != null) t.accent else t.text,
                    fontSize = if (compact) 18.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (chord != null && position == null) Text("${shown.size} 个音", color = t.secondary, fontSize = 15.sp)
            }
        }
        GrandStaff(chords, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), settings.showLandmarks)
        Spacer(Modifier.padding(2.dp))
        Keyboard(state)
    }
}
