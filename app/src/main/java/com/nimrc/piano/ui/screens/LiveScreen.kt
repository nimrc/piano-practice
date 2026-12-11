package com.nimrc.piano.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                names.ifEmpty { "--" },
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = if (sounding.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(chord ?: position ?: if (shown.isEmpty()) "弹奏键盘，或点下方琴键" else "", style = MaterialTheme.typography.titleMedium)
                if (chord != null && position == null) {
                    Text("${shown.size} 个音", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (pedal) AssistChip(onClick = {}, label = { Text("延音踏板") })
        }
        GrandStaff(chords, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), settings.showLandmarks)
        Spacer(Modifier.padding(2.dp))
        Keyboard(state)
    }
}
