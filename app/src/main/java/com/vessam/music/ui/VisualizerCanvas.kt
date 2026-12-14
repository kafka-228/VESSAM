package com.vessam.music.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.vessam.music.effects.FxQuality
import com.vessam.music.visualizer.VisualizerColor
import com.vessam.music.visualizer.VisualizerColorStyle
import com.vessam.music.visualizer.VisualizerMode
import com.vessam.music.visualizer.VisualizerSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
internal fun VisualizerCanvas(
    feed: VisualizerFeed,
    settings: VisualizerSettings,
    quality: FxQuality,
    modifier: Modifier = Modifier,
    mode: VisualizerMode = settings.mode,
    tint: Color? = null,
    ringRadius: Float = .24f,
    ambient: Boolean = false
) {
    val theme = Accent
    val style = settings.colorStyle ?: if (tint == null) VisualizerColorStyle.SOLID else VisualizerColorStyle.DYNAMIC
    val preset = settings.color.tint()
    val contrast = when (settings.color) {
        VisualizerColor.MINT -> VisualizerColor.BLUE
        VisualizerColor.MAGENTA -> VisualizerColor.BLUE
        VisualizerColor.BLUE -> VisualizerColor.MINT
        VisualizerColor.GOLD -> VisualizerColor.MAGENTA
    }.tint()
    val dynamic = tint ?: theme
    Box(modifier.clipToBounds().drawWithCache {
        val path = Path()
        val bandCount = minOf(settings.bands, quality.spectrumBands)
        val directions = if (mode == VisualizerMode.CIRCLE) Array(bandCount) { index ->
            val angle = 2 * PI * index / bandCount - PI / 2
            Offset(cos(angle).toFloat(), sin(angle).toFloat())
        } else emptyArray()
        val random = Random(82)
        val particleCount = minOf(bandCount * 2, quality.particles) / if (settings.mirror) 2 else 1
        val particles = if (mode == VisualizerMode.PARTICLES) FloatArray(particleCount * 3) { random.nextFloat() }
            else FloatArray(0)
        val strokeWidth = (size.minDimension * .018f).coerceIn(1f, 6f) * settings.thickness
        val cap = if (settings.rounding > .5f) StrokeCap.Round else StrokeCap.Butt
        val waveStroke = Stroke(strokeWidth, cap = cap,
            join = if (settings.rounding > .5f) StrokeJoin.Round else StrokeJoin.Bevel)
        val ringStroke = Stroke(strokeWidth)
        val paints = when (style) {
            VisualizerColorStyle.SOLID -> listOf(VisualPaint(SolidColor(preset), glowBrush(preset)))
            VisualizerColorStyle.GRADIENT -> listOf(VisualPaint(
                Brush.horizontalGradient(listOf(preset, contrast)), glowBrush(lerp(preset, contrast, .4f))))
            VisualizerColorStyle.DYNAMIC -> List(quality.colorSteps) {
                val hue = lerp(dynamic, lerp(theme, Color.White, .42f), it.toFloat() / (quality.colorSteps - 1) * .75f)
                VisualPaint(Brush.horizontalGradient(listOf(hue, lerp(hue, theme, .55f))), glowBrush(hue))
            }
        }
        onDrawBehind {
            val frame = feed.frame.value ?: return@onDrawBehind
            val alpha = settings.opacity * settings.intensity * frame.opacity * (if (ambient) .45f else 1f)
            if (size.minDimension <= 0f || alpha <= 0f) return@onDrawBehind
            val signal = frame.signal
            if (mode.usesSpectrum && signal.spectrum.size != bandCount) return@onDrawBehind
            if (mode == VisualizerMode.WAVE && signal.wave.size < 2) return@onDrawBehind
            val pulse = (signal.level * settings.sensitivity * 2f).coerceIn(0f, 1f)
            val paint = paints[(pulse * paints.lastIndex).toInt()]
            val unit = size.minDimension
            if (quality != FxQuality.ECONOMY && settings.glow > 0f) {
                val origin = if (ambient) Offset(center.x, size.height * .35f) else center
                val radius = if (ambient) size.maxDimension * (.52f + pulse * .32f) else unit * (.32f + pulse * .16f)
                drawHalo(paint.glow, origin, radius, alpha * settings.glow * (.24f + pulse * .54f))
            }
            val bands = signal.spectrum
            when (mode) {
                VisualizerMode.SPECTRUM, VisualizerMode.MIRROR_SPECTRUM -> {
                    val step = size.width / bands.size
                    val width = step * settings.thickness * (1f - .85f * settings.spacing)
                    val mirrored = mode == VisualizerMode.MIRROR_SPECTRUM
                    for (i in bands.indices) {
                        val value = strength(bands, i, settings)
                        val height = .7f + value * size.height * .90f * settings.amplitude
                        val y = if (mirrored) center.y - height / 2 else size.height - height
                        val corner = minOf(width, height) * .5f * settings.rounding
                        drawRoundRect(paint.ink, Offset(step * i + (step - width) / 2, y),
                            Size(width, height), CornerRadius(corner), alpha = alpha)
                    }
                }
                VisualizerMode.WAVE -> {
                    val wave = signal.wave
                    val scale = if (signal.rms > .001f) (signal.level / signal.rms).coerceIn(0f, 1.5f) else 0f
                    val swing = size.height * .36f * settings.amplitude
                    val gap = size.height * (.035f + settings.spacing * .085f)
                    val limit = quality.waveLayers / 2
                    val gain = scale * settings.sensitivity
                    val xStep = size.width / wave.lastIndex
                    for (layer in -limit..limit) {
                        path.reset()
                        val direction = if (settings.mirror && layer == 1) -1 else 1
                        for (i in wave.indices) {
                            val sample = wave[(i + layer * 3).coerceIn(0, wave.lastIndex)]
                            val y = center.y + layer * gap - direction * (sample * gain).coerceIn(-1f, 1f) * swing
                            val x = xStep * i
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, paint.ink, alpha = alpha * (if (layer == 0) 1f else .40f), style = waveStroke)
                    }
                }
                VisualizerMode.CIRCLE -> {
                    val radius = unit * ringRadius
                    val excursion = unit * (.46f - ringRadius) * settings.amplitude
                    val spokeWidth = minOf(strokeWidth * 1.6f,
                        (2 * PI * radius / bands.size).toFloat() * (1f - .85f * settings.spacing))
                    for (i in bands.indices) {
                        val direction = directions[i]
                        val height = .7f + strength(bands, i, settings) * excursion
                        drawLine(paint.ink, center + direction * radius, center + direction * (radius + height),
                            strokeWidth = spokeWidth, cap = cap, alpha = alpha)
                    }
                    drawCircle(paint.ink, radius, alpha = alpha * .24f, style = ringStroke)
                }
                VisualizerMode.PARTICLES -> {
                    for (i in 0 until particles.size / 3) {
                        val index = i * 3
                        val energy = strength(bands, i % bands.size, settings)
                        val spread = .17f + settings.spacing * .29f
                        val radius = unit * (.04f + particles[index] * spread + energy * settings.amplitude * .14f)
                        val angle = particles[index + 1] * 2 * PI + energy * .65f + pulse * .25f
                        val point = polar(radius, angle)
                        val dot = (.55f + particles[index + 2] + energy * 1.8f) * strokeWidth
                        val dotAlpha = alpha * (.15f + energy * .85f)
                        drawParticle(paint.ink, point, dot, dotAlpha, settings.rounding)
                        if (settings.mirror) drawParticle(paint.ink, Offset(size.width - point.x, point.y),
                            dot, dotAlpha, settings.rounding)
                    }
                }
                VisualizerMode.PULSE -> {
                    val expansion = pulse * settings.amplitude
                    val radius = unit * (.12f + expansion * .29f)
                    drawHalo(paint.glow, center, radius, alpha * pulse)
                    val gap = .035f + settings.spacing * .06f
                    for (i in 1..quality.backgroundLayers) drawCircle(paint.ink, unit * (.12f + i * gap + expansion * .16f),
                        alpha = alpha * (.09f + pulse * .38f), style = ringStroke)
                }
            }
        }
    })
}

private data class VisualPaint(val ink: Brush, val glow: Brush)

private fun strength(bands: FloatArray, index: Int, settings: VisualizerSettings): Float {
    val band = if (settings.mirror) minOf(index, bands.lastIndex - index) * 2 else index
    return sqrt((bands[band] * settings.sensitivity).coerceIn(0f, 1f))
}

private fun DrawScope.polar(radius: Float, angle: Double) =
    center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())

private fun DrawScope.drawParticle(brush: Brush, point: Offset, radius: Float, alpha: Float, rounding: Float) {
    drawRoundRect(brush, point - Offset(radius, radius), Size(radius * 2, radius * 2),
        CornerRadius(radius * rounding), alpha = alpha)
}

private fun glowBrush(color: Color) =
    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = Offset.Zero, radius = 1f)

private fun DrawScope.drawHalo(brush: Brush, point: Offset, radius: Float, alpha: Float) {
    withTransform({
        translate(point.x, point.y)
        scale(radius, radius, Offset.Zero)
    }) {
        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha)
    }
}
