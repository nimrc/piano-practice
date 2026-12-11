package com.nimrc.piano.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nimrc.piano.ui.theme.LocalTokens
import io.github.suqi8.coui.kmp.blur.BlendColorEntry
import io.github.suqi8.coui.kmp.blur.BlurColors
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.highlight.Highlight
import io.github.suqi8.coui.kmp.blur.textureBlur

/**
 * What floating glass samples: the ambient [Haze], plus the page itself on pages whose content scrolls
 * under the bars (lists). The score WebView and the keyboard are never recorded, so they never blur and
 * never make the glass re-render.
 */
val LocalGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

val GlassBarShape = RoundedCornerShape(28.dp)

/** Liquid glass for floating layers only: top bar, navigation, sheets, floating controls. */
@Composable
fun Modifier.glass(shape: Shape = GlassBarShape, elevation: Dp = 10.dp): Modifier {
    val t = LocalTokens.current
    val backdrop = LocalGlassBackdrop.current
    val tint = BlurColors(blendColors = listOf(BlendColorEntry(t.glass)), saturation = if (t.dark) 1.1f else 1.35f)
    val base = this
        .shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.14f))
        .border(0.8.dp, t.glassRim, shape)
    return if (backdrop == null) {
        base.background(t.glass.copy(alpha = 1f), shape)
    } else {
        base.textureBlur(
            backdrop = backdrop,
            shape = shape,
            blurRadius = 28f,
            colors = tint,
            highlight = if (t.dark) Highlight.GlassStrokeMiddleDark else Highlight.GlassStrokeMiddleLight,
        )
    }
}

/** Soft ambient light behind every page: the only atmosphere, never over the score or keys. */
@Composable
fun Haze(modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    Canvas(modifier.fillMaxSize()) {
        drawRect(t.canvas)
        val spots = listOf(
            Offset(size.width * 0.12f, size.height * 0.05f) to 0.55f,
            Offset(size.width * 0.02f, size.height * 0.95f) to 0.45f,
            Offset(size.width * 0.92f, size.height * 0.15f) to 0.5f,
        )
        t.haze.zip(spots).forEach { (c, s) ->
            val r = size.maxDimension * s.second
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = if (t.dark) 0.55f else 0.7f), Color.Transparent), s.first, r), r, s.first)
        }
    }
}
