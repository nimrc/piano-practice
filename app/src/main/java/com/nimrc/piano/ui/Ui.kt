package com.nimrc.piano.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.SegmentButtonDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.textureBlur
import io.github.suqi8.coui.kmp.blur.BlendColorEntry
import io.github.suqi8.coui.kmp.blur.BlurColors
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import io.github.suqi8.coui.kmp.preference.PreferenceCategory

/** Minimum touch target everywhere: 48dp. */
val Touch = 48.dp

/** Feedback states. Each one has a colour *and* a shape, so it never relies on red vs green. */
enum class Mark(val glyph: String) { CORRECT("✓"), WRONG("✗"), MISSED("○"), INFO("") }

@Composable
fun markColor(m: Mark): Color {
    val t = LocalTokens.current
    return when (m) {
        Mark.CORRECT -> t.correct
        Mark.WRONG -> t.wrong
        Mark.MISSED -> t.missed
        Mark.INFO -> t.ink
    }
}

/** One line of feedback, big enough to read from the music stand. */
@Composable
fun FeedbackLine(text: String, mark: Mark, modifier: Modifier = Modifier, size: TextUnit = 24.sp, maxLines: Int = 1) {
    val c = markColor(mark)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mark != Mark.INFO) {
            Text(mark.glyph, color = c, fontSize = size * 1.15f, fontWeight = FontWeight.Bold)
        }
        Text(text, color = c, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** A serif figure over a small label: scores, counts, tempo. */
@Composable
fun Figure(value: String, label: String, modifier: Modifier = Modifier, size: TextUnit = 34.sp, color: Color = Color.Unspecified) {
    val t = LocalTokens.current
    Column(modifier.widthIn(min = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            color = if (color == Color.Unspecified) t.ink else color,
            style = TextStyle(fontFamily = t.serif, fontWeight = t.figureWeight, fontSize = size, lineHeight = size * 1.05f),
            maxLines = 1,
        )
        Text(label, color = t.secondary, fontSize = 13.sp, maxLines = 1)
    }
}

/** Serif heading in the direction's title weight. */
@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: TextUnit = 26.sp, color: Color = Color.Unspecified) {
    val t = LocalTokens.current
    Text(
        text,
        modifier,
        color = if (color == Color.Unspecified) t.ink else color,
        style = TextStyle(fontFamily = t.serif, fontWeight = t.titleWeight, fontSize = size, lineHeight = size * 1.15f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The one primary action of an area: an ink pill. [accent] = a steel-ringed capsule for "stop playing back". */
@Composable
fun PrimaryPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, accent: Boolean = false) {
    val t = LocalTokens.current
    val shape = RoundedCornerShape(t.radiusControl.coerceAtMost(24.dp))
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Touch).then(if (accent) Modifier.border(1.5.dp, t.accent, shape) else Modifier),
        enabled = enabled,
        cornerRadius = t.radiusControl.coerceAtMost(24.dp),
        minWidth = 96.dp,
        minHeight = Touch,
        colors = ButtonDefaults.buttonColors(
            color = if (accent) t.chip else t.action,
            contentColor = if (accent) t.accent else t.onAction,
            disabledColor = t.chip,
            disabledContentColor = t.tertiary,
        ),
        insideMargin = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        materialBackdrop = false,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A secondary control: chip-coloured pill with an icon and/or text. */
@Composable
fun SoftPill(text: String?, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, selected: Boolean = false, desc: String? = text) {
    val t = LocalTokens.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Touch),
        enabled = enabled,
        cornerRadius = t.radiusControl.coerceAtMost(24.dp),
        minWidth = Touch,
        minHeight = Touch,
        colors = ButtonDefaults.buttonColors(
            color = if (selected) t.ink else t.chip,
            contentColor = if (selected) t.canvas else t.ink,
            disabledColor = t.chip.copy(alpha = 0.5f),
            disabledContentColor = t.tertiary,
        ),
        insideMargin = PaddingValues(horizontal = if (text == null) 12.dp else 14.dp, vertical = 8.dp),
        materialBackdrop = false,
    ) {
        if (icon != null) Icon(icon, if (text == null) desc else null, Modifier.size(22.dp))
        if (icon != null && text != null) Spacer(Modifier.width(6.dp))
        if (text != null) Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** COUI segmented control sized for the music stand. */
@Composable
fun Segments(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalTokens.current
    SegmentButton(
        items = items,
        selectedIndex = selected,
        onSelectedIndexChange = onSelect,
        modifier = modifier,
        enabled = enabled,
        height = Touch,
        colors = SegmentButtonDefaults.segmentButtonColors(
            backgroundColor = t.chip,
            indicatorColor = t.card,
            selectedTextColor = t.ink,
            unselectedTextColor = t.secondary,
        ),
    )
}

/** A rounded card in the direction's surface colour. */
@Composable
fun PaperCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTokens.current
    val colors = CardDefaults.defaultColors(color = t.card)
    if (onClick == null) {
        Card(modifier, cornerRadius = t.radiusCard, insideMargin = PaddingValues(padding), colors = colors, content = content)
    } else {
        Card(modifier, cornerRadius = t.radiusCard, insideMargin = PaddingValues(padding), colors = colors, onClick = onClick, showIndication = true, content = content)
    }
}

/** Bottom sheet on liquid glass: everything that is not needed while playing lives in one of these. */
@Composable
fun GlassSheet(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    scrollable: Boolean = true,
    endAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTokens.current
    val backdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    OverlayBottomSheet(
        show = show,
        title = title,
        endAction = endAction,
        backgroundModifier = if (backdrop != null) {
            Modifier.textureBlur(backdrop, shape, blurRadius = 40f, colors = BlurColors(listOf(BlendColorEntry(t.glass.copy(alpha = 0.86f)))))
        } else {
            Modifier
        },
        backgroundColor = if (backdrop != null) Color.Transparent else t.card,
        sheetMaxWidth = 720.dp,
        onDismissRequest = onDismiss,
        materialStroke = backdrop != null,
    ) {
        val bodyModifier = if (scrollable) {
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)
        } else {
            Modifier.fillMaxWidth().padding(bottom = 16.dp)
        }
        Column(bodyModifier, verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
fun SheetSection(title: String) = PreferenceCategory(title = title)

@Composable
fun RowScope.Grow() = Spacer(Modifier.weight(1f))


/** A COUI chip that toggles, at full touch height. */
@Composable
fun Toggle(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    io.github.suqi8.coui.kmp.basic.Chip(selected = selected, onClick = onClick, label = (if (selected) "✓ " else "") + label, modifier = modifier, enabled = enabled, minHeight = Touch)
}

/** A square ± button with a large glyph. */
@Composable
fun StepButton(glyph: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalTokens.current
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = t.radiusControl.coerceAtMost(24.dp),
        minWidth = Touch,
        minHeight = Touch,
        colors = ButtonDefaults.buttonColors(color = t.chip, contentColor = t.ink, disabledColor = t.chip.copy(alpha = 0.5f), disabledContentColor = t.tertiary),
        insideMargin = PaddingValues(0.dp),
        materialBackdrop = false,
    ) {
        Text(glyph, fontSize = 26.sp, fontWeight = FontWeight.Medium, lineHeight = 26.sp)
    }
}
