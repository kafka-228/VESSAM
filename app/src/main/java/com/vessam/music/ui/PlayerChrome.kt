package com.vessam.music.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.appearance.Appearance
import com.vessam.music.effects.FxQuality
import com.vessam.music.effects.PlayerPresentation
import com.vessam.music.effects.factoryPlayerPresets
import com.vessam.music.visualizer.PlayerVisualization

private enum class PlayerPanel { MODE, EFFECTS, BACKGROUND, QUALITY, PRESETS, CROSSFADE, SLEEP }

@Composable
internal fun PlayerTopBar(
    model: MusicViewModel,
    presentation: PlayerPresentation,
    theme: Appearance,
    selectedQuality: FxQuality,
    effectiveQuality: FxQuality,
    collapse: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var quickPresets by remember { mutableStateOf(false) }
    val reportPreset = presetResult()
    val settings = presentation.visualizer
    var panel by rememberSaveable { mutableStateOf<PlayerPanel?>(null) }
    val crossfade by model.crossfadeSeconds.collectAsStateWithLifecycle()
    val feedback = playerHaptic()
    val showPanel: (PlayerPanel) -> Unit = {
        feedback()
        menu = false
        panel = it
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PulseIconButton(stringResource(R.string.player_collapse), { feedback(); collapse() },
            Modifier.testTag("close-player")) {
            PulseIcon(R.drawable.ic_pulse_collapse)
        }
        Text(stringResource(R.string.app_name), Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.titleSmall, letterSpacing = 3.sp, maxLines = 1,
            softWrap = false, overflow = TextOverflow.Ellipsis, color = Ink)
        Box {
            PulseIconButton(stringResource(R.string.player_menu), { feedback(); quickPresets = false; menu = true },
                Modifier.testTag("player-menu")) {
                PulseIcon(R.drawable.ic_pulse_more)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Panel, shape = CardShape) {
                if (quickPresets) {
                    val saved by model.savedPlayerPresets.collectAsStateWithLifecycle()
                    PlayerMenuItem(stringResource(R.string.manage_player_presets), R.drawable.ic_pulse_settings,
                        "manage-player-presets") { showPanel(PlayerPanel.PRESETS) }
                    for (preset in factoryPlayerPresets + saved) {
                        PlayerMenuItem(preset.name, R.drawable.ic_pulse_palette, "quick-preset-${preset.id}") {
                            feedback()
                            menu = false
                            model.applyPlayerPreset(preset.presentation, reportPreset)
                        }
                    }
                } else {
                    PlayerMenuItem(stringResource(R.string.player_presets), R.drawable.ic_pulse_palette,
                        "open-player-presets") { quickPresets = true }
                    val deadline by model.sleepDeadline.collectAsStateWithLifecycle()
                    PlayerMenuItem(stringResource(R.string.visualizer_player_mode, settings.playerMode.title),
                        R.drawable.ic_pulse_visualizer, "choose-player-visualization") { showPanel(PlayerPanel.MODE) }
                    PlayerMenuItem(stringResource(R.string.visualizer_effects),
                        R.drawable.ic_pulse_equalizer, "player-visualization-settings") { showPanel(PlayerPanel.EFFECTS) }
                    PlayerMenuItem(stringResource(R.string.live_background),
                        R.drawable.ic_pulse_visualizer, "open-live-background") { showPanel(PlayerPanel.BACKGROUND) }
                    PlayerMenuItem(stringResource(R.string.fx_quality), R.drawable.ic_pulse_settings,
                        "open-fx-quality") { showPanel(PlayerPanel.QUALITY) }
                    val fadeLabel = if (crossfade == 0) stringResource(R.string.crossfade)
                        else stringResource(R.string.crossfade_active, crossfade)
                    PlayerMenuItem(fadeLabel, R.drawable.ic_pulse_crossfade, "open-crossfade") { showPanel(PlayerPanel.CROSSFADE) }
                    PlayerMenuItem(sleepTimerCountdown(deadline) ?: stringResource(R.string.sleep_timer),
                        R.drawable.ic_pulse_timer, "open-sleep-timer") { showPanel(PlayerPanel.SLEEP) }
                }
            }
        }
    }
    val shownPanel = panel
    val close = { if (panel == shownPanel) panel = null }
    when (shownPanel) {
        PlayerPanel.MODE -> AlertDialog(
            onDismissRequest = close, shape = CardShape, containerColor = Panel,
            title = { Text(stringResource(R.string.player_visual_mode)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (mode in PlayerVisualization.entries) {
                        val active = mode == settings.playerMode
                        DropdownMenuItem(
                            text = { Text(mode.title, color = if (active) Accent else Ink) },
                            onClick = {
                                feedback()
                                model.setVisualizer { it.copy(playerMode = mode) }
                                close()
                            }, modifier = Modifier.testTag("select-player-layout-${mode.name}").semantics { selected = active }
                        )
                    }
                }
            },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
        )
        PlayerPanel.EFFECTS -> AlertDialog(
            onDismissRequest = close, shape = CardShape, containerColor = Panel,
            title = { Text(stringResource(R.string.visualizer_effects)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    VisualizerOptions(settings, model::setVisualizer, inPlayer = true)
                }
            },
            confirmButton = {
                TextButton(close, Modifier.testTag("close-player-visualization-settings")) {
                    Text(stringResource(R.string.visualizer_done))
                }
            }
        )
        PlayerPanel.BACKGROUND -> LiveBackgroundPanel(presentation.background, model::setLiveBackground, close)
        PlayerPanel.QUALITY -> AlertDialog(
            onDismissRequest = close, shape = CardShape, containerColor = Panel,
            title = { Text(stringResource(R.string.fx_quality)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FxQualityChoices(selectedQuality, effectiveQuality, model::setFxQuality, showTitle = false)
                }
            },
            confirmButton = {
                TextButton(close, Modifier.testTag("close-fx-quality")) { Text(stringResource(R.string.visualizer_done)) }
            }
        )
        PlayerPanel.PRESETS -> PlayerPresetPanel(model, presentation.look, theme, close)
        PlayerPanel.CROSSFADE -> CrossfadePanel(crossfade, model::setCrossfade, close)
        PlayerPanel.SLEEP -> SleepTimerPanel(model, close)
        null -> Unit
    }
}

@Composable
private fun PlayerMenuItem(label: String, @DrawableRes icon: Int, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, leadingIcon = { PulseIcon(icon) },
        modifier = Modifier.heightIn(min = Pulse.touchTarget).testTag(tag))
}

@Composable
internal fun PlayerTools(openQueue: () -> Unit, openVisualizer: () -> Unit, openEqualizer: () -> Unit, openLyrics: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CardShape).background(Panel).testTag("player-tools"),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        PlayerTool(R.string.queue, R.drawable.ic_pulse_queue, "player-queue", openQueue)
        PlayerTool(R.string.visualizer, R.drawable.ic_pulse_visualizer, "open-visualizer", openVisualizer)
        PlayerTool(R.string.equalizer, R.drawable.ic_pulse_equalizer, "open-equalizer", openEqualizer)
        PlayerTool(R.string.lyrics, R.drawable.ic_pulse_lyrics, "open-lyrics", openLyrics)
    }
}

@Composable
private fun PlayerTool(@StringRes label: Int, @DrawableRes icon: Int, tag: String, open: () -> Unit) {
    val feedback = playerHaptic()
    PulseIconButton(stringResource(label), { feedback(); open() }, Modifier.testTag(tag)) { PulseIcon(icon) }
}

private val PlayerVisualization.title get() = when (this) {
    PlayerVisualization.CLASSIC -> "Classic"
    PlayerVisualization.SPECTRUM -> "Spectrum"
    PlayerVisualization.ORBIT -> "Orbit"
    PlayerVisualization.ATMOSPHERE -> "Atmosphere"
    PlayerVisualization.PURE_SOUND -> "Pure Sound"
}
