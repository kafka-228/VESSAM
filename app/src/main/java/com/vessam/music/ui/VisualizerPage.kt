package com.vessam.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.visualizer.VisualSignal
import com.vessam.music.visualizer.VisualizerFrameRate
import com.vessam.music.visualizer.VisualizerColor
import com.vessam.music.visualizer.VisualizerMode
import com.vessam.music.visualizer.VisualizerSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualizerPage(model: MusicViewModel, visible: Boolean, playing: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val settings by model.visualizer.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val feed = rememberVisualizerFeed(visible, playing, settings.frameRate)

    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val bars = WindowInsetsCompat.Type.systemBars()
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(bars)
        onDispose { insets?.show(bars) }
    }

    Column(Modifier.fillMaxSize().testTag("visualizer-page").padding(horizontal = Pulse.space)) {
        PulseHeader(R.string.visualizer, close, Modifier.testTag("close-visualizer")) {
            PulseIconButton(stringResource(R.string.visualizer_effects), { showSettings = true },
                Modifier.testTag("visualizer-settings")) { PulseIcon(R.drawable.ic_pulse_settings) }
        }
        FlowRow(Modifier.padding(bottom = Pulse.smallSpace),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (mode in VisualizerMode.entries) {
                PulseChoice(stringResource(mode.label()), settings.mode == mode,
                    { model.setVisualizer { it.copy(mode = mode) } }, Modifier.testTag("visualizer-mode-${mode.name}"))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            VisualizerCanvas(feed, settings, Modifier.fillMaxSize().testTag("visualizer-signal"))
            VisualizerStatus(feed, playing)
        }
    }
    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false }, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(R.string.visualizer_effects)) },
        text = { VisualizerOptions(settings, model::setVisualizer) },
        confirmButton = { PulseButton(stringResource(R.string.visualizer_done), { showSettings = false }) }
    )

}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualizerOptions(
    settings: VisualizerSettings,
    save: ((VisualizerSettings) -> VisualizerSettings) -> Unit,
    showPalette: Boolean = true
) {
    Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
        if (showPalette) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (color in VisualizerColor.entries) {
                val label = stringResource(color.label())
                PulseChoice(label, settings.color == color, { save { it.copy(color = color) } }, tint = color.tint())
            }
        }
        VisualizerSlider(stringResource(R.string.visualizer_sensitivity), settings.sensitivity, .5f..3f) { value ->
            save { it.copy(sensitivity = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_intensity), settings.intensity, .15f..1f) { value ->
            save { it.copy(intensity = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_glow), settings.glow, 0f..1f) { value ->
            save { it.copy(glow = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_opacity), settings.opacity, 0f..1f) { value ->
            save { it.copy(opacity = value) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (rate in VisualizerFrameRate.entries) {
                PulseChoice(stringResource(R.string.visualizer_fps, rate.fps), settings.frameRate == rate,
                    { save { it.copy(frameRate = rate) } }, Modifier.testTag("visualizer-fps-${rate.fps}"))
            }
        }
    }
}

@Composable
private fun VisualizerSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, save: (Float) -> Unit) {
    var preview by remember { mutableStateOf<Float?>(null) }
    val shown = preview ?: value
    Text(stringResource(R.string.visualizer_percentage, label, (shown * 100).roundToInt()), color = Muted)
    PulseSlider(shown, { preview = it }, valueRange = range, onValueChangeFinished = {
        preview?.let(save)
        preview = null
    }, modifier = Modifier.semantics { contentDescription = label })
}

private fun VisualizerMode.label() = when (this) {
    VisualizerMode.SPECTRUM -> R.string.visualizer_spectrum
    VisualizerMode.WAVE -> R.string.visualizer_wave
    VisualizerMode.CIRCLE -> R.string.visualizer_circle
    VisualizerMode.PARTICLES -> R.string.visualizer_particles
    VisualizerMode.PULSE -> R.string.visualizer_pulse
}

private fun VisualizerColor.label() = when (this) {
    VisualizerColor.MINT -> R.string.visualizer_mint
    VisualizerColor.MAGENTA -> R.string.visualizer_magenta
    VisualizerColor.BLUE -> R.string.visualizer_blue
    VisualizerColor.GOLD -> R.string.visualizer_gold
}

private fun VisualizerColor.tint() = when (this) {
    VisualizerColor.MINT -> Color(0xFF80FFE1)
    VisualizerColor.MAGENTA -> Color(0xFFFF80EA)
    VisualizerColor.BLUE -> Color(0xFF82ABFF)
    VisualizerColor.GOLD -> Color(0xFFFFCD76)
}

@Composable
internal fun VisualizerStatus(feed: VisualizerFeed, playing: Boolean, modifier: Modifier = Modifier) {
    val hasFrame by remember(feed) { derivedStateOf { feed.frame.value != null } }
    if (!hasFrame) {
        Text(stringResource(when {
            !playing -> R.string.visualizer_paused
            feed.waiting.value -> R.string.visualizer_waiting
            else -> R.string.visualizer_no_pcm
        }), color = Muted, modifier = modifier.testTag("visualizer-status"))
    }
}

@Composable
internal fun VisualizerCanvas(
    feed: VisualizerFeed,
    settings: VisualizerSettings,
    modifier: Modifier = Modifier,
    mode: VisualizerMode = settings.mode,
    tint: Color = settings.color.tint(),
    ringRadius: Float = .24f,
    ambient: Boolean = false
) {
    Canvas(modifier) {
        val frame = feed.frame.value ?: return@Canvas
        if (size.minDimension > 0) drawSignal(frame.signal, settings, tint, mode, ringRadius, ambient, frame.opacity)
    }
}

private fun DrawScope.drawSignal(
    signal: VisualSignal,
    settings: VisualizerSettings,
    tint: Color,
    mode: VisualizerMode,
    ringRadius: Float,
    ambient: Boolean,
    fade: Float
) {
    val alpha = settings.opacity * settings.intensity * fade * if (ambient) .45f else 1f
    val paint = tint.copy(alpha = alpha)
    val bands = signal.spectrum
    val gain = settings.sensitivity * (.5f + .5f * settings.intensity)
    val pulse = (signal.rms * gain * 2f).coerceIn(0f, 1f)
    val unit = size.minDimension
    fun strength(index: Int) = sqrt((bands[index] * gain).coerceIn(0f, 1f))
    fun angle(index: Int, count: Int) = (2 * PI * index / count - PI / 2)
    fun polar(radius: Float, angle: Double) = center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
    if (settings.glow > 0f || ambient) {
        val origin = if (ambient) Offset(center.x, size.height * .35f) else center
        val radius = if (ambient) size.maxDimension * (.52f + pulse * .36f) else unit * (.32f + pulse * .16f)
        val glowAlpha = alpha * (if (ambient) pulse * .62f + settings.glow * .42f else settings.glow * (.24f + pulse * .54f))
        drawRect(Brush.radialGradient(listOf(tint.copy(alpha = glowAlpha), Color.Transparent), origin, radius))
    }
    when (mode) {
        VisualizerMode.SPECTRUM -> {
            val step = size.width / bands.size
            for (i in bands.indices) {
                val height = 2.dp.toPx() + strength(i) * size.height * .6f
                drawRoundRect(paint, Offset(step * i + step * .14f, center.y - height / 2),
                    Size(step * .72f, height), CornerRadius(step * .28f))
            }
        }
        VisualizerMode.WAVE -> {
            val path = Path()
            signal.wave.forEachIndexed { index, value ->
                val y = center.y - (value * gain).coerceIn(-1f, 1f) * size.height * .38f
                val x = size.width * index / (signal.wave.size - 1)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, paint, style = Stroke(2.dp.toPx()))
        }
        VisualizerMode.CIRCLE -> {
            val radius = unit * ringRadius
            val excursion = unit * (.45f - ringRadius)
            for (i in bands.indices) {
                val direction = angle(i, bands.size)
                drawLine(paint, polar(radius, direction), polar(radius + 2.dp.toPx() + strength(i) * excursion, direction),
                    strokeWidth = 3.dp.toPx())
            }
            drawCircle(paint.copy(alpha = alpha * .24f), radius, style = Stroke(1.dp.toPx()))
        }
        VisualizerMode.PARTICLES -> {
            repeat(bands.size * 3) { index ->
                val energy = strength(index % bands.size)
                val point = polar(unit * (.12f + (index % 3) * .075f + energy * .17f),
                    angle(index, bands.size * 3) + energy * .7 + pulse * .3)
                drawCircle(paint.copy(alpha = alpha * (.18f + energy * .82f)),
                    (.9f + energy * 3f).dp.toPx(), point)
            }
        }
        VisualizerMode.PULSE -> {
            val radius = unit * (.12f + pulse * .31f)
            if (radius > 0) drawCircle(Brush.radialGradient(listOf(paint, Color.Transparent),
                center = center, radius = radius), radius)
            for (i in 1..3) drawCircle(paint.copy(alpha = alpha * (.08f + pulse * .38f)),
                unit * (.12f + i * .06f + pulse * .16f), style = Stroke(1.dp.toPx()))
        }
    }
}
