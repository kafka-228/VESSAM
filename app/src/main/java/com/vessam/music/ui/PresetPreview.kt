package com.vessam.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.vessam.music.appearance.Appearance
import com.vessam.music.effects.BackgroundPalette
import com.vessam.music.effects.CoverShape
import com.vessam.music.effects.LiveBackgroundMode
import com.vessam.music.effects.PlayerPresentation
import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun PresetPreview(presentation: PlayerPresentation, theme: Appearance, modifier: Modifier = Modifier) {
    val look = presentation.look
    val accent = rgbColor(look.palette?.accent ?: theme.accent)
    val base = rgbColor(look.palette?.background ?: theme.background)
    val background = presentation.background
    val first = if (background.palette == BackgroundPalette.CUSTOM) rgbColor(background.colorOne) else accent
    val second = if (background.palette == BackgroundPalette.CUSTOM) rgbColor(background.colorTwo) else lerp(accent, base, .5f)
    val layout = presentation.visualizer.playerMode
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val strength = look.intensity * background.intensity * background.brightness * (1f - background.dim)
        drawRect(base)
        when (background.mode) {
            LiveBackgroundMode.STATIC -> Unit
            LiveBackgroundMode.AURORA, LiveBackgroundMode.LIQUID -> {
                val ribbon = Path().apply {
                    moveTo(0f, height * .65f)
                    cubicTo(width * .4f, -height * .4f, width * .62f, height * 1.25f, width, height * .26f)
                }
                drawPath(ribbon, Brush.horizontalGradient(listOf(first, second)), alpha = strength,
                    style = Stroke(height * if (background.mode == LiveBackgroundMode.LIQUID) .34f else .20f))
            }
            LiveBackgroundMode.NEBULA, LiveBackgroundMode.PULSE -> {
                val origin = Offset(width * .56f, height * .45f)
                drawCircle(Brush.radialGradient(listOf(first, second.copy(alpha = 0f)), origin, width * .55f),
                    radius = width * .55f, center = origin, alpha = strength)
                if (background.mode == LiveBackgroundMode.NEBULA) {
                    for (i in 1..11) drawCircle(second, height * .018f, Offset(width * (i * 31 % 97) / 97,
                        height * (i * 43 % 89) / 89), alpha = strength)
                } else {
                    drawCircle(first, height * .34f, origin, alpha = strength, style = Stroke(height * .025f))
                }
            }
        }
        val artSize = height * .69f * look.coverScale
        val origin = Offset(width * .5f, if (layout == PlayerVisualization.SPECTRUM) height * .41f else height * .5f)
        if (layout != PlayerVisualization.PURE_SOUND) {
            val fill = lerp(base, accent, .24f)
            val outline = lerp(base, accent, .63f)
            val circle = look.coverShape == CoverShape.CIRCLE ||
                (look.coverShape == CoverShape.DEFAULT && layout == PlayerVisualization.ORBIT)
            val corner = if (look.coverShape == CoverShape.SQUARE) 0f else artSize * .18f
            if (circle) {
                drawCircle(fill, artSize / 2, origin)
                drawCircle(outline, artSize / 2, origin, style = Stroke(1.dp.toPx()))
            } else {
                val topLeft = origin - Offset(artSize / 2, artSize / 2)
                drawRoundRect(fill, topLeft, Size(artSize, artSize), CornerRadius(corner))
                drawRoundRect(outline, topLeft, Size(artSize, artSize), CornerRadius(corner), style = Stroke(1.dp.toPx()))
            }
        }
        val opacity = presentation.visualizer.opacity * look.intensity
        val visualMode = when (layout) {
            PlayerVisualization.CLASSIC -> null
            PlayerVisualization.PURE_SOUND -> presentation.visualizer.mode
            PlayerVisualization.SPECTRUM -> VisualizerMode.SPECTRUM
            PlayerVisualization.ORBIT -> VisualizerMode.CIRCLE
            PlayerVisualization.ATMOSPHERE -> VisualizerMode.PULSE
        }
        when (visualMode) {
            null -> Unit
            VisualizerMode.WAVE -> {
                for (layer in 0..2) {
                    val wave = Path().apply {
                        for (i in 0..20) {
                            val x = width * (.12f + .76f * i / 20f)
                            val y = height * (.4f + layer * .09f + .15f * sin((i + layer * 2) * PI / 6).toFloat())
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }
                    drawPath(wave, accent, alpha = opacity * (1f - layer * .2f), style = Stroke(1.dp.toPx()))
                }
            }
            VisualizerMode.SPECTRUM, VisualizerMode.MIRROR_SPECTRUM -> {
                val mirror = visualMode == VisualizerMode.MIRROR_SPECTRUM
                for (i in 0..10) {
                    val x = width * (.18f + i * .064f)
                    val bar = height * (.05f + .12f * sin((i + 1) * PI / 12).toFloat())
                    val y = if (mirror) height / 2 else height * .91f
                    drawLine(accent, Offset(x, y - bar), Offset(x, if (mirror) y + bar else y), 1.5.dp.toPx(), alpha = opacity)
                }
            }
            VisualizerMode.CIRCLE -> {
                val radius = artSize * .61f
                for (i in 0..23) {
                    val angle = i * PI / 12
                    val edge = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(accent, origin + edge * radius, origin + edge * (radius + height * (.036f + .035f * (i % 3))),
                        1.dp.toPx(), alpha = opacity)
                }
            }
            VisualizerMode.PARTICLES -> {
                for (i in 0..21) drawCircle(accent, height * (.012f + .006f * (i % 3)),
                    Offset(width * (.16f + .68f * (i * 19 % 31) / 31), height * (.14f + .72f * (i * 17 % 29) / 29)),
                    alpha = opacity)
            }
            VisualizerMode.PULSE -> {
                for (i in 1..3) drawCircle(accent, height * (.10f + .085f * i), origin,
                    alpha = opacity * .55f, style = Stroke(1.dp.toPx()))
            }
        }
    }
}
