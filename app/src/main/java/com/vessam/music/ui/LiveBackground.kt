package com.vessam.music.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vessam.music.effects.LiveBackgroundMode
import com.vessam.music.effects.LiveBackgroundSettings
import com.vessam.music.effects.backgroundEnergy
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TURN = (2 * PI).toFloat()

@Composable
internal fun LiveBackground(
    settings: LiveBackgroundSettings,
    palettePrimary: Color,
    paletteSecondary: Color,
    feed: VisualizerFeed,
    visible: Boolean,
    interactive: Boolean,
    modifier: Modifier = Modifier
) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(settings)
    var phase by remember { mutableFloatStateOf(0f) }
    var energy by remember { mutableFloatStateOf(0f) }
    val motion = LocalAppearance.current.motion

    val animating = settings.needsAudio || (settings.speed > 0f && motion > 0f)
    LaunchedEffect(owner, visible, interactive, animating, motion) {
        if (!visible || !interactive || !animating) {
            energy = 0f
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = 0L
            try {
                while (true) {
                    delay(32)
                    withFrameNanos { now ->
                        val elapsed = now - previous
                        if (previous == 0L) {
                            previous = now
                        } else {
                            val seconds = (elapsed / 1e9f).coerceAtMost(.08f)
                            previous = now
                            val frame = if (current.reactive) feed.frame.value else null
                            val rms = frame?.let { it.signal.rms * it.opacity } ?: 0f
                            energy = backgroundEnergy(energy, rms, current.sensitivity, seconds)
                            phase = (phase + seconds * current.speed * motion * .64f) % (TURN * 12)
                        }
                    }
                }
            } finally {
                energy = 0f
            }
        }
    }

    Box(modifier.testTag("live-background-${settings.mode.name}").drawWithCache {
        val width = size.width
        val height = size.height
        val shortest = size.minDimension
        val softness = settings.blur
        val primary = lerp(Color.Black, palettePrimary, settings.brightness)
        val secondary = lerp(Color.Black, paletteSecondary, settings.brightness)
        val firstGlow = glow(primary, softness)
        val secondGlow = glow(secondary, softness)
        val ribbon = Brush.horizontalGradient(listOf(primary.copy(alpha = .10f), primary, secondary, secondary.copy(alpha = .12f)))
        val liquid = Brush.verticalGradient(listOf(primary.copy(alpha = .8f), secondary.copy(alpha = .44f), Color.Transparent))
        val wave = Path()
        val random = Random(213)
        val particles = if (settings.mode == LiveBackgroundMode.NEBULA)
            FloatArray(settings.particles * 4) { random.nextFloat() } else FloatArray(0)
        val level = settings.intensity

        onDrawBehind {
            if (shortest <= 0f || level <= 0f) return@onDrawBehind
            val t = phase
            val signal = energy
            val strength = level * (.76f + .24f * signal)
            when (settings.mode) {
                LiveBackgroundMode.STATIC -> Unit
                LiveBackgroundMode.AURORA -> {
                    blob(secondGlow, width * (.52f + .18f * sin(t / 2)), height * .38f,
                        width * .8f, height * .46f, strength * .44f)
                    for (i in 0..2) {
                        val band = height * (.27f + i * .15f)
                        val sway = height * .10f
                        val shift = sin(t + i * .85f) * sway
                        wave.reset()
                        wave.moveTo(-width * .14f, band + shift)
                        wave.cubicTo(width * .32f, band - sway + shift, width * .52f,
                            band + sway * cos(t * 2f + i), width * 1.14f, band - shift - sway)
                        drawPath(wave, ribbon, alpha = strength * .12f,
                            style = Stroke(shortest * (.08f + softness * .13f)))
                        drawPath(wave, ribbon, alpha = strength * (.20f + signal * .11f),
                            style = Stroke(shortest * (.022f + softness * .028f)))
                    }
                }
                LiveBackgroundMode.NEBULA -> {
                    blob(firstGlow, width * (.24f + .15f * sin(t)), height * (.32f + .12f * cos(t / 2)),
                        width * .86f, height * .46f, strength * .54f)
                    blob(secondGlow, width * (.74f + .12f * cos(t / 2)), height * (.56f + .08f * sin(t)),
                        width * .78f, height * .48f, strength * .59f)
                    for (i in particles.indices step 4) {
                        val x = (particles[i] + .025f * sin(t + particles[i + 2] * TURN)) * width
                        val y = (particles[i + 1] + .024f * cos(t / 2 + particles[i + 3] * TURN)) * height
                        val alpha = strength * (.24f + .25f * particles[i + 2] + .20f * signal)
                        drawCircle(if (i % 8 == 0) primary else secondary, .7.dp.toPx() + particles[i + 3] * 1.4.dp.toPx(),
                            Offset(x, y), alpha = alpha)
                    }
                }
                LiveBackgroundMode.LIQUID -> {
                    for (i in 0..1) {
                        val band = height * (.29f + i * .23f)
                        val swell = height * (.16f + .05f * signal)
                        val shift = sin(t / 2 + i * 1.3f) * swell
                        val crest = cos(t + i) * swell
                        wave.reset()
                        wave.moveTo(-width * .12f, band - shift)
                        wave.cubicTo(width * .28f, band + crest, width * .64f, band - crest, width * 1.12f, band + shift)
                        wave.lineTo(width * 1.12f, height)
                        wave.lineTo(-width * .12f, height)
                        wave.close()
                        drawPath(wave, liquid, alpha = strength * (if (i == 0) .32f else .24f))
                        blob(if (i == 0) firstGlow else secondGlow, width * (.40f + .20f * cos(t / 2 + i)),
                            band + shift, width * .78f, height * (.16f + .12f * softness), strength * .35f)
                    }
                }
                LiveBackgroundMode.PULSE -> {
                    val breath = .5f + .5f * sin(t)
                    val scale = .42f + .11f * breath + .24f * signal
                    blob(secondGlow, width * .50f, height * .54f, width * (scale + .31f), height * scale, strength * .40f)
                    blob(firstGlow, width * .50f, height * .47f, width * scale, height * scale * .76f,
                        strength * (.33f + .28f * signal))
                    for (i in 0..1) {
                        val growth = 1f + .032f * i + .10f * breath + .19f * signal
                        drawCircle(if (i == 0) primary else secondary, shortest * (.27f + i * .10f) * growth,
                            center = Offset(width * .5f, height * .49f),
                            alpha = strength * (.10f + .10f * signal), style = Stroke(shortest * (.009f + .01f * softness)))
                    }
                }
            }
        }
    })
}

private fun glow(color: Color, blur: Float) = Brush.radialGradient(
    0f to color, (.69f - .54f * blur) to color.copy(alpha = .62f), 1f to color.copy(alpha = 0f),
    center = Offset.Zero, radius = 1f
)

private fun DrawScope.blob(brush: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
    withTransform({
        translate(x, y)
        scale(rx, ry, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha)
    }
}
