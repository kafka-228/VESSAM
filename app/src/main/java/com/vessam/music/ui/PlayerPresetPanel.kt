package com.vessam.music.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.appearance.Appearance
import com.vessam.music.effects.CoverShape
import com.vessam.music.effects.MAX_PLAYER_PRESETS
import com.vessam.music.effects.MAX_PRESET_NAME
import com.vessam.music.effects.PlayerLook
import com.vessam.music.effects.PlayerPalette
import com.vessam.music.effects.PlayerPresentation
import com.vessam.music.effects.PlayerPreset
import com.vessam.music.effects.factoryPlayerPresets

private enum class PresetDialog { LIST, LOOK, SAVE, COPY, RENAME, DELETE, RESET }
private enum class PresetCommand { COPY, RENAME, EXPORT, DELETE }

@Composable
internal fun presetResult(message: Int = R.string.player_preset_error): (Boolean) -> Unit {
    val context = LocalContext.current
    return remember(context, message) { { success ->
        if (!success) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerPresetPanel(model: MusicViewModel, look: PlayerLook, theme: Appearance, close: () -> Unit) {
    val saved by model.savedPlayerPresets.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf(PresetDialog.LIST) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    val selected = saved.firstOrNull { it.id == selectedId }
    val report = presetResult()
    val reportImport = presetResult(R.string.player_preset_import_error)
    val reportExport = presetResult(R.string.player_preset_export_error)
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importPlayerPreset(uri, reportImport)
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val preset = saved.firstOrNull { it.id == exportId }
        exportId = null
        if (uri != null) {
            if (preset != null) model.exportPlayerPreset(uri, preset, reportExport) else reportExport(false)
        }
    }
    val showList = { dialog = PresetDialog.LIST }
    when (dialog) {
        PresetDialog.LIST -> AlertDialog(
            onDismissRequest = close,
            shape = CardShape,
            containerColor = Panel,
            title = { Text(stringResource(R.string.player_presets)) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { name = ""; dialog = PresetDialog.SAVE },
                            enabled = saved.size < MAX_PLAYER_PRESETS, modifier = Modifier.testTag("save-current-preset")) {
                            Text(stringResource(R.string.save_current_player_preset))
                        }
                        TextButton(onClick = { dialog = PresetDialog.LOOK }, Modifier.testTag("edit-player-look")) {
                            Text(stringResource(R.string.player_look))
                        }
                        TextButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                            enabled = saved.size < MAX_PLAYER_PRESETS) { Text(stringResource(R.string.theme_import)) }
                    }
                    for (preset in factoryPlayerPresets) {
                        PresetCard(preset, theme, { model.applyPlayerPreset(preset.presentation, report); close() })
                    }
                    if (saved.isNotEmpty()) Text(stringResource(R.string.saved_player_presets), color = Muted,
                        style = MaterialTheme.typography.labelLarge)
                    for (preset in saved) {
                        PresetCard(preset, theme, { model.applyPlayerPreset(preset.presentation, report); close() }) { action ->
                            selectedId = preset.id
                            name = preset.name
                            when (action) {
                                PresetCommand.COPY -> if (saved.size < MAX_PLAYER_PRESETS) dialog = PresetDialog.COPY else report(false)
                                PresetCommand.RENAME -> dialog = PresetDialog.RENAME
                                PresetCommand.DELETE -> dialog = PresetDialog.DELETE
                                PresetCommand.EXPORT -> {
                                    exportId = preset.id
                                    val filename = preset.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-')
                                    exportFile.launch("VESSAM-${filename.ifBlank { "preset" }}.json")
                                }
                            }
                        }
                    }
                    TextButton(onClick = { dialog = PresetDialog.RESET }, Modifier.testTag("reset-player-presentation")) {
                        Text(stringResource(R.string.reset_player_presentation))
                    }
                }
            },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.visualizer_done)) } }
        )
        PresetDialog.LOOK -> PlayerLookPanel(look, theme, { change -> model.editPlayerLook(change, report) }, showList)
        PresetDialog.SAVE, PresetDialog.COPY, PresetDialog.RENAME -> {
            val action = dialog
            val title = when (action) {
                PresetDialog.SAVE -> R.string.save_current_player_preset
                PresetDialog.COPY -> R.string.copy_player_preset
                else -> R.string.rename
            }
            AlertDialog(
                onDismissRequest = showList, shape = CardShape, containerColor = Panel,
                title = { Text(stringResource(title)) },
                text = {
                    OutlinedTextField(name, { name = it.take(MAX_PRESET_NAME) }, singleLine = true,
                        label = { Text(stringResource(R.string.player_preset_name)) },
                        modifier = Modifier.fillMaxWidth().testTag("player-preset-name"))
                },
                confirmButton = {
                    TextButton(onClick = {
                        submitting = true
                        val complete: (Boolean) -> Unit = { success ->
                            submitting = false
                            if (success) showList() else report(false)
                        }
                        when {
                            action == PresetDialog.SAVE -> model.savePlayerPreset(name, complete)
                            selected == null -> complete(false)
                            action == PresetDialog.COPY -> model.copyPlayerPreset(selected, name, complete)
                            else -> model.renamePlayerPreset(selected.id, name, complete)
                        }
                    }, enabled = name.isNotBlank() && !submitting, modifier = Modifier.testTag("confirm-player-preset-name")) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = { TextButton(showList) { Text(stringResource(R.string.cancel)) } }
            )
        }
        PresetDialog.DELETE, PresetDialog.RESET -> {
            val reset = dialog == PresetDialog.RESET
            val question = if (reset) stringResource(R.string.reset_player_presentation_confirm)
                else stringResource(R.string.delete_player_preset, selected?.name.orEmpty())
            AlertDialog(
                onDismissRequest = showList, shape = CardShape, containerColor = Panel,
                title = { Text(question) },
                confirmButton = {
                    TextButton(onClick = {
                        if (reset) model.applyPlayerPreset(PlayerPresentation(), report)
                        else if (selected != null) model.deletePlayerPreset(selected.id, report)
                        showList()
                    }, modifier = Modifier.testTag("confirm-player-preset-change")) {
                        Text(stringResource(if (reset) R.string.reset_player_presentation else R.string.delete))
                    }
                },
                dismissButton = { TextButton(showList) { Text(stringResource(R.string.cancel)) } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerLookPanel(
    look: PlayerLook, theme: Appearance, save: ((PlayerLook) -> PlayerLook) -> Unit, back: () -> Unit
) {
    AlertDialog(
        onDismissRequest = back, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(R.string.player_look)) },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PulseToggleRow(stringResource(R.string.player_custom_palette), look.palette != null, { enabled ->
                    save { it.copy(palette = if (enabled) PlayerPalette(theme.accent, theme.background) else null) }
                })
                val palette = look.palette
                if (palette != null) {
                    HexField(R.string.theme_accent, palette.accent) { color ->
                        save { it.copy(palette = (it.palette ?: palette).copy(accent = color)) }
                    }
                    HexField(R.string.theme_background, palette.background) { color ->
                        save { it.copy(palette = (it.palette ?: palette).copy(background = color)) }
                    }
                }
                Text(stringResource(R.string.player_cover_shape), color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (shape in CoverShape.entries) {
                        val label = when (shape) {
                            CoverShape.DEFAULT -> R.string.player_cover_default
                            CoverShape.ROUNDED -> R.string.player_cover_rounded
                            CoverShape.CIRCLE -> R.string.player_cover_circle
                            CoverShape.SQUARE -> R.string.player_cover_square
                        }
                        PulseChoice(stringResource(label), look.coverShape == shape, { save { it.copy(coverShape = shape) } },
                            Modifier.testTag("player-cover-shape-${shape.name}"))
                    }
                }
                AppearanceSlider(R.string.player_cover_size, look.coverScale, .55f..1f, true) { value ->
                    save { it.copy(coverScale = value) }
                }
                AppearanceSlider(R.string.player_fx_level, look.intensity, 0f..1f, true) { value ->
                    save { it.copy(intensity = value) }
                }
            }
        },
        confirmButton = { TextButton(back) { Text(stringResource(R.string.visualizer_done)) } }
    )
}

@Composable
private fun PresetCard(preset: PlayerPreset, theme: Appearance, apply: () -> Unit, command: ((PresetCommand) -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(CardShape).background(Background),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = Pulse.touchTarget).clickable(onClick = apply)
            .testTag("preset-card-${preset.name}").padding(Pulse.smallSpace),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
            PresetPreview(preset.presentation, theme, Modifier.size(width = 64.dp, height = 52.dp).clip(CardShape))
            Text(preset.name, Modifier.weight(1f), color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (command != null) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                PulseIconButton(stringResource(R.string.player_preset_actions), { expanded = true },
                    Modifier.testTag("preset-actions-${preset.name}")) { PulseIcon(R.drawable.ic_pulse_more) }
                DropdownMenu(expanded, { expanded = false }, containerColor = Panel, shape = CardShape) {
                    for (item in PresetCommand.entries) {
                        val label = when (item) {
                            PresetCommand.COPY -> R.string.copy_player_preset
                            PresetCommand.RENAME -> R.string.rename
                            PresetCommand.EXPORT -> R.string.theme_export
                            PresetCommand.DELETE -> R.string.delete
                        }
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { expanded = false; command(item) },
                            modifier = Modifier.testTag("preset-command-${item.name}"))
                    }
                }
            }
        }
    }
}
