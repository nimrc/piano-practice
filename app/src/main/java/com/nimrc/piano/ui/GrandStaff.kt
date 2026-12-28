package com.nimrc.piano.ui

import androidx.compose.foundation.Canvas
import com.nimrc.piano.ui.theme.LocalTokens
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.nimrc.piano.R
import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.KeySignature
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.StaffMetrics as M

enum class NoteKind { LIVE, TARGET, QUEUE, HIT, WRONG }

/**
 * Notes drawn at one horizontal position. [x] runs 0..1 across the note area.
 * Notes go to [clef] if set, else each to the staff its pitch belongs on.
 */
data class StaffChord(
    val notes: List<SpelledNote>,
    val x: Float,
    val kind: NoteKind,
    val clef: Clef? = null,
    val label: String? = null,
)

private data class StaffColors(
    val ink: Color,
    val line: Color,
    val landmark: Color,
    val live: Color,
    val hit: Color,
    val wrong: Color,
)

@Composable
fun GrandStaff(
    chords: List<StaffChord>,
    modifier: Modifier = Modifier,
    showLandmarks: Boolean = true,
    only: Clef? = null,
    keySignature: KeySignature = KeySignature.C,
) {
    val t = LocalTokens.current
    val colors = StaffColors(
        ink = t.ink,
        line = t.ink.copy(alpha = 0.55f),
        landmark = t.missed.copy(alpha = 0.5f),
        live = t.accent,
        hit = t.correct,
        wrong = t.wrong,
    )
    val measurer = rememberTextMeasurer()
    // Show the staves plus room for the notes' ledger lines, stems and labels, so short screens keep a usable size.
    val ys = chords.flatMap { c -> c.notes.map { StaffLayout.stepToY(it.diatonicStep, c.clef ?: StaffLayout.autoClef(it)) } }
    // With [only], one staff is drawn and the view crops to it: twice the size on a short phone screen.
    val staffTop = if (only == Clef.BASS) M.BASS_TOP_Y else M.TREBLE_TOP_Y
    val staffBottom = if (only == Clef.TREBLE) M.TREBLE_BOTTOM_Y else M.BASS_BOTTOM_Y
    // Room past the outermost notes for a stem (46) and, when there are labels, a line of text.
    val margin = if (chords.any { it.label != null }) 74f else 52f
    val top = minOf(staffTop - 34, (ys.minOrNull() ?: staffTop) - margin)
    val bottom = maxOf(staffBottom + 30, (ys.maxOrNull() ?: staffBottom) + margin)
    val keySigCount = kotlin.math.abs(keySignature.fifths)
    val noteAreaStart = if (keySigCount == 0) M.NOTE_AREA_START else maxOf(M.NOTE_AREA_START, M.LEFT_X + 68f + (keySigCount - 1) * 14f + 32f)
    val staffLabel = stringResource(R.string.staff_content_desc)
    val keySigLabel = if (keySignature != KeySignature.C) stringResource(keySignature.labelRes) else null
    val desc = buildString {
        append(staffLabel)
        if (keySigLabel != null) append(" $keySigLabel")
        val visible = chords.filter { it.kind == NoteKind.TARGET || it.kind == NoteKind.LIVE }.flatMap { it.notes }
        if (visible.isNotEmpty()) {
            append(": ")
            append(visible.joinToString(" ") { it.label(NoteNaming.LETTER) })
        }
    }
    Canvas(
        modifier
            .testTag("grand_staff")
            .semantics { contentDescription = desc }
            .clipToBounds(),
    ) {
        val scale = minOf(size.width / M.WIDTH, size.height / (bottom - top))
        val dx = (size.width - M.WIDTH * scale) / 2
        val dy = (size.height - (bottom - top) * scale) / 2 - top * scale
        withTransform({
            translate(dx, dy)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            val text = TextKit(measurer, this, scale)
            drawStaff(colors, only, keySignature)
            if (showLandmarks) drawLandmarks(colors, text, only, noteAreaStart)
            for (c in chords) drawChord(c, colors, text, noteAreaStart, keySignature)
        }
    }
}

/** Draws text in view-box units under the scaling transform. */
private class TextKit(val measurer: TextMeasurer, density: Density, val scale: Float) {
    private val unit = 1f / (density.density * density.fontScale)
    fun style(sizeUnits: Float, color: Color, bold: Boolean = false) = TextStyle(
        fontSize = androidx.compose.ui.unit.TextUnit(sizeUnits * unit, androidx.compose.ui.unit.TextUnitType.Sp),
        color = color,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    )
}

private fun DrawScope.centeredText(kit: TextKit, s: String, x: Float, y: Float, size: Float, color: Color, bold: Boolean = false) {
    val layout = kit.measurer.measure(s, kit.style(size, color, bold))
    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
}

private fun DrawScope.drawStaff(c: StaffColors, only: Clef?, keySignature: KeySignature) {
    val treble = only != Clef.BASS
    val bass = only != Clef.TREBLE
    for (i in 0 until 5) {
        val yt = M.TREBLE_TOP_Y + i * M.LINE_SPACING
        val yb = M.BASS_TOP_Y + i * M.LINE_SPACING
        if (treble) drawLine(c.line, Offset(M.LEFT_X, yt), Offset(M.RIGHT_X, yt), 1.3f)
        if (bass) drawLine(c.line, Offset(M.LEFT_X, yb), Offset(M.RIGHT_X, yb), 1.3f)
    }
    val y0 = if (treble) M.TREBLE_TOP_Y else M.BASS_TOP_Y
    val y1 = if (bass) M.BASS_BOTTOM_Y else M.TREBLE_BOTTOM_Y
    drawLine(c.ink, Offset(M.LEFT_X, y0), Offset(M.LEFT_X, y1), 1.6f)
    drawLine(c.ink, Offset(M.RIGHT_X - 6, y0), Offset(M.RIGHT_X - 6, y1), 1.6f)
    drawLine(c.ink, Offset(M.RIGHT_X, y0), Offset(M.RIGHT_X, y1), 4f)
    if (treble) translate(M.LEFT_X + 34, StaffLayout.stepToY(4, Clef.TREBLE)) { drawTrebleClef(c.ink) }
    if (bass) translate(M.LEFT_X + 32, StaffLayout.stepToY(-4, Clef.BASS)) { drawBassClef(c.ink) }
    if (keySignature.fifths != 0) {
        val acc = if (keySignature.fifths > 0) 1 else -1
        if (treble) drawKeySignature(keySignature.accidentalSteps(Clef.TREBLE), Clef.TREBLE, acc, c.ink)
        if (bass) drawKeySignature(keySignature.accidentalSteps(Clef.BASS), Clef.BASS, acc, c.ink)
    }
    if (only != null) return

    val top = M.TREBLE_TOP_Y
    val bottom = M.BASS_BOTTOM_Y
    val mid = (top + bottom) / 2
    val bx = M.LEFT_X - 8
    val brace = Path().apply {
        moveTo(bx, top)
        cubicTo(bx - 18, top + 14, bx - 10, mid - 22, bx - 22, mid)
        cubicTo(bx - 10, mid + 22, bx - 18, bottom - 14, bx, bottom)
        cubicTo(bx - 11, bottom - 18, bx - 3, mid + 20, bx - 15, mid)
        cubicTo(bx - 3, mid - 20, bx - 11, top + 18, bx, top)
        close()
    }
    drawPath(brace, c.ink)
}

// Hand-tuned G clef from the web page; origin on the G4 line.
private fun DrawScope.drawTrebleClef(ink: Color) {
    val p = Path().apply {
        moveTo(-2f, 2f)
        cubicTo(-10f, 2f, -13f, -10f, -4f, -14f)
        cubicTo(6f, -18f, 15f, -10f, 14f, 2f)
        cubicTo(13f, 14f, 0f, 20f, -10f, 14f)
        cubicTo(-22f, 7f, -21f, -12f, -8f, -24f)
        cubicTo(4f, -35f, 11f, -48f, 8f, -62f)
        cubicTo(6f, -71f, -1f, -74f, -4f, -66f)
        cubicTo(-7f, -57f, -2f, -34f, 2f, 10f)
        cubicTo(4f, 24f, 3f, 34f, -4f, 38f)
        cubicTo(-10f, 41f, -16f, 37f, -15f, 31f)
    }
    drawPath(p, ink, style = Stroke(width = 3.4f, cap = StrokeCap.Round))
    drawCircle(ink, 3.4f, Offset(-12f, 31f))
}

// F clef; origin on the F3 line.
private fun DrawScope.drawBassClef(ink: Color) {
    drawCircle(ink, 4.5f, Offset(-11f, 0f))
    val p = Path().apply {
        moveTo(-12f, -1f)
        cubicTo(-14f, -13f, -3f, -19f, 6f, -14f)
        cubicTo(16f, -9f, 17f, 8f, 7f, 21f)
        cubicTo(-1f, 30f, -11f, 35f, -18f, 38f)
    }
    drawPath(p, ink, style = Stroke(width = 4.4f, cap = StrokeCap.Round))
    drawCircle(ink, 3.1f, Offset(22f, -8f))
    drawCircle(ink, 3.1f, Offset(22f, 8f))
}

private fun DrawScope.drawKeySignature(steps: List<Int>, clef: Clef, acc: Int, ink: Color) {
    steps.forEachIndexed { idx, step ->
        val x = M.LEFT_X + 68f + idx * 14f
        val y = StaffLayout.stepToY(step, clef)
        drawAccidental(acc, x, y, ink)
    }
}

private fun DrawScope.drawLandmarks(c: StaffColors, kit: TextKit, only: Clef?, noteAreaStart: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(4f, 5f))
    val lineStart = maxOf(M.LEFT_X + 76, noteAreaStart - 16f)
    for ((note, clef) in StaffLayout.landmarks) {
        if (only != null && clef != only) continue
        val y = StaffLayout.stepToY(note.diatonicStep, clef)
        drawLine(c.landmark, Offset(lineStart, y), Offset(M.RIGHT_X - 54, y), 1.2f, pathEffect = dash)
        drawRoundRect(
            c.landmark.copy(alpha = 0.16f),
            topLeft = Offset(M.RIGHT_X - 52, y - 8),
            size = Size(30f, 16f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f),
        )
        centeredText(kit, "${"CDEFGAB"[note.letter]}${note.octave}", M.RIGHT_X - 37, y, 10f, c.landmark.copy(alpha = 0.9f), bold = true)
    }
}

private fun DrawScope.drawChord(chord: StaffChord, c: StaffColors, kit: TextKit, noteAreaStart: Float, keySignature: KeySignature) {
    val color = when (chord.kind) {
        NoteKind.LIVE -> c.live
        NoteKind.TARGET -> c.ink
        NoteKind.QUEUE -> c.ink.copy(alpha = 0.35f)
        NoteKind.HIT -> c.hit
        NoteKind.WRONG -> c.wrong
    }
    val x = noteAreaStart + chord.x * (M.NOTE_AREA_END - noteAreaStart)
    val groups = chord.notes.groupBy { chord.clef ?: StaffLayout.autoClef(it) }
    var labelY = Float.NaN
    for ((clef, notes) in groups) {
        val extent = drawStaffChord(notes.sortedBy { it.diatonicStep }, x, clef, color, chord.kind, keySignature)
        if (clef == Clef.TREBLE || labelY.isNaN()) labelY = extent
    }
    chord.label?.let { label ->
        val y = if (groups.containsKey(Clef.TREBLE)) minOf(labelY - 14, M.TREBLE_TOP_Y - 22) else maxOf(labelY + 14, M.BASS_BOTTOM_Y + 22)
        centeredText(kit, label, x, y, 14f, color, bold = true)
    }
}

/**
 * Engraves one staff's part of a chord: shared stem, seconds set off to the other side,
 * accidentals staggered. Returns the top y (treble) or bottom y (bass) for the label.
 */
private fun DrawScope.drawStaffChord(
    notes: List<SpelledNote>,
    x: Float,
    clef: Clef,
    color: Color,
    kind: NoteKind,
    keySignature: KeySignature,
): Float {
    val steps = notes.map { it.diatonicStep }
    val stemUp = steps.average() < StaffLayout.middleStep(clef)
    val headW = 19f

    // Seconds: alternate sides of the stem.
    val shift = FloatArray(notes.size)
    val order = if (stemUp) notes.indices.toList() else notes.indices.reversed().toList()
    for (k in 1 until order.size) {
        val i = order[k]
        val prev = order[k - 1]
        if (kotlin.math.abs(steps[i] - steps[prev]) == 1 && shift[prev] == 0f) shift[i] = if (stemUp) headW else -headW
    }

    val ledgers = steps.flatMap { StaffLayout.ledgerSteps(it, clef) }.toSet()
    val minShift = shift.minOrNull() ?: 0f
    val maxShift = shift.maxOrNull() ?: 0f
    for (s in ledgers) {
        val y = StaffLayout.stepToY(s, clef)
        drawLine(color, Offset(x - 16 + minShift, y), Offset(x + 16 + maxShift, y), 1.6f)
    }

    // Accidentals, top to bottom, stepping left when they would collide.
    // Skip accidentals already implied by the key signature; draw naturals when cancelling one.
    var column = 0
    var lastAccStep = Int.MAX_VALUE
    val accBase = x - 22 + minShift
    for (i in notes.indices.reversed()) {
        val n = notes[i]
        val implied = keySignature.accidentalForLetter(n.letter)
        if (n.accidental == implied) continue
        if (lastAccStep - n.diatonicStep < 6 && lastAccStep != Int.MAX_VALUE) column++ else column = 0
        lastAccStep = n.diatonicStep
        val y = StaffLayout.stepToY(n.diatonicStep, clef)
        drawAccidental(n.accidental, accBase - column * 12f, y, color)
    }

    val ys = steps.map { StaffLayout.stepToY(it, clef) }
    val top = ys.min()
    val bottom = ys.max()
    val stemX = if (stemUp) x + 8.5f else x - 8.5f
    if (stemUp) drawLine(color, Offset(stemX, bottom - 2), Offset(stemX, top - 46), 1.8f)
    else drawLine(color, Offset(stemX, top + 2), Offset(stemX, bottom + 46), 1.8f)

    notes.forEachIndexed { i, _ ->
        val cx = x + shift[i]
        val cy = ys[i]
        if (kind == NoteKind.LIVE || kind == NoteKind.HIT) {
            rotate(-18f, Offset(cx, cy)) {
                drawOval(color.copy(alpha = 0.18f), Offset(cx - 15, cy - 11.5f), Size(30f, 23f))
            }
        }
        rotate(-18f, Offset(cx, cy)) {
            drawOval(color, Offset(cx - 9.5f, cy - 7f), Size(19f, 14f))
        }
        // A wrong key also carries a cross, so it never depends on red alone.
        if (kind == NoteKind.WRONG) {
            val gx = cx + 16
            drawLine(color, Offset(gx, cy - 6), Offset(gx + 12, cy + 6), 2.6f)
            drawLine(color, Offset(gx, cy + 6), Offset(gx + 12, cy - 6), 2.6f)
        }
    }
    return if (clef == Clef.TREBLE) minOf(top, if (stemUp) top - 46 else top) else maxOf(bottom, if (stemUp) bottom else bottom + 46)
}

private fun DrawScope.drawAccidental(acc: Int, x: Float, y: Float, color: Color) {
    when {
        acc > 0 -> { // sharp
            drawLine(color, Offset(x - 2.5f, y - 11), Offset(x - 2.5f, y + 12), 1.4f)
            drawLine(color, Offset(x + 2.5f, y - 12), Offset(x + 2.5f, y + 11), 1.4f)
            drawLine(color, Offset(x - 6, y - 3), Offset(x + 6, y - 6), 3f)
            drawLine(color, Offset(x - 6, y + 5), Offset(x + 6, y + 2), 3f)
            if (acc > 1) drawCircle(color, 2f, Offset(x + 8, y - 8))
        }
        acc == 0 -> { // natural
            drawLine(color, Offset(x - 3f, y - 13f), Offset(x - 3f, y + 6f), 1.5f)
            drawLine(color, Offset(x + 3f, y - 6f), Offset(x + 3f, y + 13f), 1.5f)
            drawLine(color, Offset(x - 3f, y - 4f), Offset(x + 3f, y - 6f), 2.4f)
            drawLine(color, Offset(x - 3f, y + 6f), Offset(x + 3f, y + 4f), 2.4f)
        }
        acc < 0 -> { // flat
            drawLine(color, Offset(x - 3, y - 16), Offset(x - 3, y + 6), 1.5f)
            val bowl = Path().apply {
                moveTo(x - 3, y + 6)
                cubicTo(x + 7, y, x + 6, y - 7, x - 3, y - 2)
            }
            drawPath(bowl, color, style = Stroke(width = 2.2f))
            if (acc < -1) {
                drawLine(color, Offset(x - 11, y - 16), Offset(x - 11, y + 6), 1.5f)
                val b2 = Path().apply {
                    moveTo(x - 11, y + 6)
                    cubicTo(x - 1, y, x - 2, y - 7, x - 11, y - 2)
                }
                drawPath(b2, color, style = Stroke(width = 2.2f))
            }
        }
    }
}
