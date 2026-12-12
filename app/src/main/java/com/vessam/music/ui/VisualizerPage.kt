package com.vessam.music.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.visualizer.SignalAnalysis
import com.vessam.music.visualizer.VisualSignal
import com.vessam.music.visualizer.VisualizerColor
import com.vessam.music.visualizer.VisualizerMode
import com.vessam.music.visualizer.VisualizerSettings
import com.vessam.music.visualizer.playbackCapture
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun VisualizerPage(model: MusicViewModel, playing: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val settings by model.visualizer.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var interactive by remember { mutableStateOf(context.getSystemService(PowerManager::class.java).isInteractive) }
    val signal = remember { mutableStateOf<VisualSignal?>(null) }
    var waiting by remember { mutableStateOf(true) }
    val hasSignal by remember { derivedStateOf { signal.value != null } }

    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val bars = WindowInsetsCompat.Type.systemBars()
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(bars)
        val power = context.getSystemService(PowerManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                interactive = power.isInteractive
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            context.unregisterReceiver(receiver)
            insets?.show(bars)
        }
    }

    LaunchedEffect(owner, playing, interactive) {
        signal.value = null
        waiting = true
        if (!playing || !interactive) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val capture = playbackCapture.open()
            try {
                val analysis = SignalAnalysis()
                while (true) {
                    val frame = withTimeoutOrNull(1600) { capture.frames.receive() }
                    waiting = false
                    signal.value = frame?.let { withContext(Dispatchers.Default) { analysis.apply(it) } }
                }
            } finally {
                playbackCapture.close(capture)
                signal.value = null
            }
        }
    }

    Column(Modifier.fillMaxSize().testTag("visualizer-page").padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(close, Modifier.testTag("close-visualizer")) { Text(stringResource(R.string.back)) }
            TextButton({ showSettings = !showSettings }, Modifier.testTag("visualizer-settings")) {
                Text(stringResource(if (showSettings) R.string.visualizer_done else R.string.settings))
            }
        }
        if (showSettings) VisualizerOptions(settings, model::setVisualizer)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (mode in VisualizerMode.entries) {
                FilterChip(settings.mode == mode, { model.setVisualizer { it.copy(mode = mode) } },
                    { Text(stringResource(mode.label())) }, modifier = Modifier.testTag("visualizer-mode-${mode.name}"))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val canvasModifier = Modifier.fillMaxSize().testTag("visualizer-signal")
            Canvas(canvasModifier) {
                signal.value?.let { drawSignal(it, settings) }
            }
            if (!hasSignal) {
                Text(stringResource(when {
                    !playing -> R.string.visualizer_paused
                    waiting -> R.string.visualizer_waiting
                    else -> R.string.visualizer_no_pcm
                }),
                    color = Muted, modifier = Modifier.testTag("visualizer-status"))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}


@Composable
private fun VisualizerOptions(settings: VisualizerSettings, save: ((VisualizerSettings) -> VisualizerSettings) -> Unit) {
    Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (color in VisualizerColor.entries) {
                val label = stringResource(color.label())
                FilterChip(settings.color == color, { save { it.copy(color = color) } },
                    { Text(label, color = color.tint()) })
            }
        }
        VisualizerSlider(stringResource(R.string.visualizer_sensitivity), settings.sensitivity, .5f..3f) { value ->
            save { it.copy(sensitivity = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_intensity), settings.intensity, .15f..1f) { value ->
            save { it.copy(intensity = value) }
        }
    }
}

@Composable
private fun VisualizerSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, save: (Float) -> Unit) {
    var preview by remember { mutableStateOf<Float?>(null) }
    val shown = preview ?: value
    Text(stringResource(R.string.visualizer_percentage, label, (shown * 100).roundToInt()), color = Muted)
    Slider(shown, { preview = it }, valueRange = range, onValueChangeFinished = {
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

private fun DrawScope.drawSignal(signal: VisualSignal, settings: VisualizerSettings) {
    val tint = settings.color.tint()
    val paint = tint.copy(alpha = settings.intensity)
    val bands = signal.spectrum
    val pulse = (signal.rms * settings.sensitivity * 2f).coerceIn(0f, 1f)
    val unit = size.minDimension
    fun strength(index: Int) = sqrt((bands[index] * settings.sensitivity).coerceIn(0f, 1f))
    fun angle(index: Int, count: Int) = (2 * PI * index / count - PI / 2)
    fun polar(radius: Float, angle: Double) = center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
    when (settings.mode) {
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
                val y = center.y - (value * settings.sensitivity).coerceIn(-1f, 1f) * size.height * .38f
                val x = size.width * index / (signal.wave.size - 1)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, paint, style = Stroke(2.dp.toPx()))
        }
        VisualizerMode.CIRCLE -> {
            val radius = unit * .24f
            for (i in bands.indices) {
                val direction = angle(i, bands.size)
                drawLine(paint, polar(radius, direction), polar(radius + 2.dp.toPx() + strength(i) * unit * .21f, direction),
                    strokeWidth = 3.dp.toPx())
            }
            drawCircle(paint.copy(alpha = settings.intensity * .24f), radius, style = Stroke(1.dp.toPx()))
        }
        VisualizerMode.PARTICLES -> {
            repeat(bands.size * 3) { index ->
                val energy = strength(index % bands.size)
                val point = polar(unit * (.12f + (index % 3) * .075f + energy * .17f),
                    angle(index, bands.size * 3) + energy * .7 + pulse * .3)
                drawCircle(paint.copy(alpha = settings.intensity * (.18f + energy * .82f)),
                    (.9f + energy * 3f).dp.toPx(), point)
            }
        }
        VisualizerMode.PULSE -> {
            val radius = unit * (.12f + pulse * .31f)
            if (radius > 0) drawCircle(Brush.radialGradient(listOf(paint, Color.Transparent),
                center = center, radius = radius), radius)
            for (i in 1..3) drawCircle(paint.copy(alpha = settings.intensity * (.08f + pulse * .38f)),
                unit * (.12f + i * .06f + pulse * .16f), style = Stroke(1.dp.toPx()))
        }
    }
}
