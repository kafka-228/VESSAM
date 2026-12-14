package com.vessam.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vessam.music.R
import com.vessam.music.effects.BackgroundPalette
import com.vessam.music.effects.LiveBackgroundMode
import com.vessam.music.effects.LiveBackgroundSettings
import com.vessam.music.effects.MAX_BACKGROUND_PARTICLES
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveBackgroundPanel(
    settings: LiveBackgroundSettings,
    save: ((LiveBackgroundSettings) -> LiveBackgroundSettings) -> Unit,
    close: () -> Unit
) {
    AlertDialog(
        onDismissRequest = close,
        shape = CardShape,
        containerColor = Panel,
        title = { Text(stringResource(R.string.live_background)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace),
                    verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                    for (mode in LiveBackgroundMode.entries) {
                        val label = when (mode) {
                            LiveBackgroundMode.STATIC -> "Static"
                            LiveBackgroundMode.AURORA -> "Aurora"
                            LiveBackgroundMode.NEBULA -> "Nebula"
                            LiveBackgroundMode.LIQUID -> "Liquid"
                            LiveBackgroundMode.PULSE -> "Pulse"
                        }
                        PulseChoice(label, settings.mode == mode, { save { it.copy(mode = mode) } },
                            Modifier.testTag("background-mode-${mode.name}"))
                    }
                }
                if (settings.mode != LiveBackgroundMode.STATIC) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace),
                        verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                        for (source in BackgroundPalette.entries) {
                            val label = when (source) {
                                BackgroundPalette.ARTWORK -> R.string.background_palette_artwork
                                BackgroundPalette.THEME -> R.string.background_palette_theme
                                BackgroundPalette.CUSTOM -> R.string.background_palette_custom
                            }
                            PulseChoice(stringResource(label), settings.palette == source,
                                { save { it.copy(palette = source) } }, Modifier.testTag("background-palette-${source.name}"))
                        }
                    }
                    if (settings.palette == BackgroundPalette.CUSTOM) {
                        HexField(R.string.background_color_one, settings.colorOne) { color -> save { it.copy(colorOne = color) } }
                        HexField(R.string.background_color_two, settings.colorTwo) { color -> save { it.copy(colorTwo = color) } }
                    }
                    PulseToggleRow(stringResource(R.string.background_reactive), settings.reactive,
                        { enabled -> save { it.copy(reactive = enabled) } }, Modifier.testTag("background-reactive"))
                    AppearanceSlider(R.string.background_speed, settings.speed, 0f..2f, true) { value ->
                        save { it.copy(speed = value) }
                    }
                    AppearanceSlider(R.string.background_intensity, settings.intensity, 0f..1f, true) { value ->
                        save { it.copy(intensity = value) }
                    }
                    AppearanceSlider(R.string.background_brightness, settings.brightness, 0f..1f, true) { value ->
                        save { it.copy(brightness = value) }
                    }
                    AppearanceSlider(R.string.background_blur, settings.blur, 0f..1f, true) { value ->
                        save { it.copy(blur = value) }
                    }
                    if (settings.mode == LiveBackgroundMode.NEBULA) {
                        AppearanceSlider(R.string.background_particles, settings.particles.toFloat(),
                            0f..MAX_BACKGROUND_PARTICLES.toFloat(), false, R.string.background_count) { value ->
                            save { it.copy(particles = value.roundToInt()) }
                        }
                    }
                    if (settings.reactive) {
                        AppearanceSlider(R.string.background_sensitivity, settings.sensitivity, .5f..3f, true) { value ->
                            save { it.copy(sensitivity = value) }
                        }
                    }
                    AppearanceSlider(R.string.background_dim, settings.dim, 0f..1f, true) { value ->
                        save { it.copy(dim = value) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(close, Modifier.testTag("close-live-background")) {
                Text(stringResource(R.string.visualizer_done))
            }
        }
    )
}
