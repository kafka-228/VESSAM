package com.vessam.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vessam.music.R
import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerSettings

@Composable
internal fun PlayerVisualizationControls(settings: VisualizerSettings, save: ((VisualizerSettings) -> VisualizerSettings) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    val haptic = playerHaptic()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            TextButton({ haptic(); menu = true }, Modifier.testTag("choose-player-visualization")) {
                Text(stringResource(R.string.visualizer_player_mode, settings.playerMode.title))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (mode in PlayerVisualization.entries) {
                    DropdownMenuItem(text = { Text(mode.title, color = if (mode == settings.playerMode) Accent else Ink) },
                        onClick = {
                            haptic()
                            menu = false
                            save { it.copy(playerMode = mode) }
                        }, modifier = Modifier.testTag("select-player-layout-${mode.name}"))
                }
            }
        }
        TextButton({ haptic(); options = true }, Modifier.testTag("player-visualization-settings")) {
            Text(stringResource(R.string.visualizer_effects))
        }
    }
    if (options) AlertDialog(
        onDismissRequest = { options = false },
        title = { Text(stringResource(R.string.visualizer_effects)) },
        text = { VisualizerOptions(settings, save, showPalette = false) },
        confirmButton = {
            TextButton({ options = false }, Modifier.testTag("close-player-visualization-settings")) {
                Text(stringResource(R.string.visualizer_done))
            }
        }
    )
}

private val PlayerVisualization.title get() = when (this) {
    PlayerVisualization.CLASSIC -> "Classic"
    PlayerVisualization.SPECTRUM -> "Spectrum"
    PlayerVisualization.ORBIT -> "Orbit"
    PlayerVisualization.ATMOSPHERE -> "Atmosphere"
    PlayerVisualization.PURE_SOUND -> "Pure Sound"
}
