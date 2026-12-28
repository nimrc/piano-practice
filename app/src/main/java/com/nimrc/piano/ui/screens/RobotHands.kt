package com.nimrc.piano.ui.screens

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.HandsPlace
import com.nimrc.piano.R
import com.nimrc.piano.score.HandsWeb
import com.nimrc.piano.score.PlanState
import com.nimrc.piano.ui.TestTags
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronBackward
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import kotlin.math.roundToInt

private val Margin = 12.dp

/**
 * The robot hands over the score during the demo: a window dragged anywhere over it, and
 * tucked into the left or right edge (with the ‹ › button, or by dragging it mostly past the
 * edge), where only a tab is left to bring it back. Hidden views take no touches, so an
 * unseen window never steals a tap or a scroll from the score.
 */
@Composable
fun BoxWithConstraintsScope.RobotHandsWindow(robot: HandsWeb, shown: Boolean, compact: Boolean, place: HandsPlace, onPlace: (HandsPlace) -> Unit) {
    val t = LocalTokens.current
    val density = LocalDensity.current
    val winW = minOf(maxWidth * 0.45f, if (compact) 300.dp else 480.dp)
    val winH = winW / 2.1f
    val m = with(density) { Margin.toPx() }
    val w = with(density) { winW.toPx() }
    val h = with(density) { winH.toPx() }
    val areaW = with(density) { maxWidth.toPx() }
    val freeX = (areaW - w - 2 * m).coerceAtLeast(1f)
    val freeY = (with(density) { maxHeight.toPx() } - h - 2 * m).coerceAtLeast(1f)
    // Where the window is while it is being dragged; it settles back to [place] when let go.
    var pos by remember(place, freeX, freeY) { mutableStateOf(Offset(m + place.x * freeX, m + place.y * freeY)) }
    val floating = shown && place.dock == 0
    val planState by robot.planState.collectAsStateWithLifecycle()

    fun settle() {
        val dock = when {
            pos.x < -0.35f * w -> -1
            pos.x + w > areaW + 0.35f * w -> 1
            else -> 0
        }
        onPlace(HandsPlace(((pos.x - m) / freeX).coerceIn(0f, 1f), ((pos.y - m) / freeY).coerceIn(0f, 1f), dock))
    }

    Box(Modifier.testTag(TestTags.ROBOT_HANDS).offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }.size(winW, winH)) {
        AndroidView(
            { robot.view },
            // The backing only while shown: hiding the view does not hide what Compose draws behind it.
            if (floating) Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color(0xFF15110E)) else Modifier.fillMaxSize(),
            update = { it.visibility = if (floating) View.VISIBLE else View.INVISIBLE },
        )
        if (floating) {
            // Drags over the page move the window (the page itself needs no touches).
            Box(
                Modifier.fillMaxSize().pointerInput(place, freeX, freeY, w, areaW) {
                    detectDragGestures(onDragEnd = ::settle, onDragCancel = ::settle) { change, d ->
                        change.consume()
                        pos = Offset((pos.x + d.x).coerceIn(-0.6f * w, areaW - 0.4f * w), (pos.y + d.y).coerceIn(m, m + freeY))
                    }
                },
            )
            if (planState == PlanState.PLANNING) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.robot_hands_planning), color = Color.White, fontSize = 12.sp)
                }
            }
            // Tuck into the nearer edge.
            val toLeft = pos.x + w / 2 < areaW / 2
            Box(
                Modifier.align(if (toLeft) Alignment.TopStart else Alignment.TopEnd).padding(6.dp).size(36.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(toLeft) { detectTapGestures { onPlace(place.copy(dock = if (toLeft) -1 else 1)) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (toLeft) COUIIcons.ChevronBackward else COUIIcons.ChevronForward, stringResource(R.string.robot_hands_collapse), Modifier.size(20.dp), tint = Color.White)
            }
        }
    }

    if (shown && place.dock != 0) {
        val left = place.dock < 0
        val tabH = with(density) { 76.dp.toPx() }
        var tabY by remember(place, freeY) { mutableFloatStateOf((m + place.y * freeY + (h - tabH) / 2).coerceIn(0f, m + freeY + h - tabH)) }
        val edge = RoundedCornerShape(
            topStart = if (left) 0.dp else 14.dp, bottomStart = if (left) 0.dp else 14.dp,
            topEnd = if (left) 14.dp else 0.dp, bottomEnd = if (left) 14.dp else 0.dp,
        )
        Box(
            Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .offset { IntOffset(0, tabY.roundToInt()) }
                .size(32.dp, 76.dp).clip(edge).background(t.ink.copy(alpha = 0.82f))
                .pointerInput(place) { detectTapGestures { onPlace(place.copy(dock = 0)) } }
                .pointerInput(place, freeY) {
                    detectVerticalDragGestures(onDragEnd = {
                        onPlace(place.copy(y = ((tabY - (h - tabH) / 2 - m) / freeY).coerceIn(0f, 1f)))
                    }) { change, dy ->
                        change.consume()
                        tabY = (tabY + dy).coerceIn(0f, m + freeY + h - tabH)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (left) COUIIcons.ChevronForward else COUIIcons.ChevronBackward, stringResource(R.string.robot_hands_expand), Modifier.size(22.dp), tint = t.canvas)
        }
    }
}
