package com.vessam.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.vessam.music.visualizer.VisualizerFrameRate
import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerColorStyle
import com.vessam.music.visualizer.VisualizerColor
import com.vessam.music.visualizer.VisualizerMode
import com.vessam.music.visualizer.VisualizerSettings
import com.vessam.music.visualizer.visualizerAmplitudeRange
import com.vessam.music.visualizer.visualizerAttackRange
import com.vessam.music.visualizer.visualizerBandCounts
import com.vessam.music.visualizer.visualizerReleaseRange
import com.vessam.music.visualizer.visualizerThicknessRange
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualizerPage(model: MusicViewModel, visible: Boolean, playing: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val settings by model.visualizer.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val selectedQuality by model.fxQuality.collectAsStateWithLifecycle()
    val display = rememberFxDisplay()
    val quality = selectedQuality.effective(display.powerSaving)
    val feed = rememberVisualizerFeed(visible, playing, settings, quality, display.interactive,
        settings.mode.usesSpectrum, settings.mode == VisualizerMode.WAVE)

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
        VisualizerModePicker(settings.mode, model::setVisualizer, Modifier.padding(bottom = Pulse.smallSpace))
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            VisualizerCanvas(feed, settings, quality, Modifier.fillMaxSize().testTag("visualizer-signal"))
            VisualizerStatus(feed, playing)
        }
    }
    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false }, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(R.string.visualizer_effects)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FxQualityChoices(selectedQuality, quality, model::setFxQuality)
                VisualizerOptions(settings, model::setVisualizer)
            }
        },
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
    inPlayer: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inPlayer && settings.playerMode == PlayerVisualization.PURE_SOUND) {
            VisualizerModePicker(settings.mode, save)
        }
        val selectedStyle = settings.colorStyle ?: if (inPlayer) VisualizerColorStyle.DYNAMIC else VisualizerColorStyle.SOLID
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (style in VisualizerColorStyle.entries) {
                val label = when (style) {
                    VisualizerColorStyle.SOLID -> R.string.visualizer_solid
                    VisualizerColorStyle.GRADIENT -> R.string.visualizer_gradient
                    VisualizerColorStyle.DYNAMIC -> R.string.visualizer_dynamic
                }
                PulseChoice(stringResource(label), selectedStyle == style, { save { it.copy(colorStyle = style) } },
                    Modifier.testTag("visualizer-color-style-${style.name}"))
            }
        }
        if (selectedStyle != VisualizerColorStyle.DYNAMIC) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (color in VisualizerColor.entries) {
                val label = stringResource(color.label())
                PulseChoice(label, settings.color == color, { save { it.copy(color = color) } }, tint = color.tint())
            }
        }
        Text(stringResource(R.string.visualizer_bands), color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (count in visualizerBandCounts) {
                PulseChoice(count.toString(), settings.bands == count, { save { it.copy(bands = count) } },
                    Modifier.testTag("visualizer-bands-$count"))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (rate in VisualizerFrameRate.entries) {
                PulseChoice(stringResource(R.string.visualizer_fps, rate.fps), settings.frameRate == rate,
                    { save { it.copy(frameRate = rate) } }, Modifier.testTag("visualizer-fps-${rate.fps}"))
            }
        }
        PulseToggleRow(stringResource(R.string.visualizer_mirror), settings.mirror,
            { value -> save { it.copy(mirror = value) } }, Modifier.testTag("visualizer-mirror"))
        VisualizerSlider(stringResource(R.string.visualizer_thickness), settings.thickness, visualizerThicknessRange) { value ->
            save { it.copy(thickness = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_spacing), settings.spacing, 0f..1f) { value ->
            save { it.copy(spacing = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_amplitude), settings.amplitude, visualizerAmplitudeRange) { value ->
            save { it.copy(amplitude = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_rounding), settings.rounding, 0f..1f) { value ->
            save { it.copy(rounding = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_smoothing), settings.smoothing, 0f..1f) { value ->
            save { it.copy(smoothing = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_attack), settings.attack, visualizerAttackRange, millis = true) { value ->
            save { it.copy(attack = value) }
        }
        VisualizerSlider(stringResource(R.string.visualizer_release), settings.release, visualizerReleaseRange, millis = true) { value ->
            save { it.copy(release = value) }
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
    }
}

@Composable
private fun VisualizerSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    millis: Boolean = false,
    save: (Float) -> Unit
) {
    var preview by remember { mutableStateOf<Float?>(null) }
    val shown = preview ?: value
    val format = if (millis) R.string.visualizer_millis else R.string.visualizer_percentage
    Text(stringResource(format, label, (shown * if (millis) 1000 else 100).roundToInt()), color = Muted)
    PulseSlider(shown, { preview = it }, valueRange = range, onValueChangeFinished = {
        preview?.let(save)
        preview = null
    }, modifier = Modifier.semantics { contentDescription = label })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerModePicker(
    selected: VisualizerMode,
    save: ((VisualizerSettings) -> VisualizerSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (mode in VisualizerMode.entries) {
            PulseChoice(stringResource(mode.label()), selected == mode,
                { save { it.copy(mode = mode) } }, Modifier.testTag("visualizer-mode-${mode.name}"))
        }
    }
}

private fun VisualizerMode.label() = when (this) {
    VisualizerMode.SPECTRUM -> R.string.visualizer_spectrum
    VisualizerMode.MIRROR_SPECTRUM -> R.string.visualizer_mirror_spectrum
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

internal fun VisualizerColor.tint() = when (this) {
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
