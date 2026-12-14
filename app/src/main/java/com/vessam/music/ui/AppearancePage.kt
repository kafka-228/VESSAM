package com.vessam.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.appearance.AppearanceCollection
import com.vessam.music.appearance.BuiltInAppearance
import com.vessam.music.appearance.MAX_SAVED_THEMES
import com.vessam.music.appearance.PlayerStyle
import com.vessam.music.appearance.parseHexColor
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearancePage(model: MusicViewModel, collection: AppearanceCollection, close: () -> Unit) {
    val style = collection.active
    var naming by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableIntStateOf(0) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importAppearance(uri) {
            message = if (it) R.string.theme_imported else R.string.theme_import_error
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.exportAppearance(uri) {
            message = if (it) R.string.theme_exported else R.string.theme_export_error
        }
    }

    Column(Modifier.fillMaxSize().testTag("appearance-page")) {
        PulseHeader(R.string.theme_editor, close, Modifier.testTag("close-appearance"))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Pulse.space),
            verticalArrangement = Arrangement.spacedBy(Pulse.space)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                    Text(stringResource(R.string.theme_presets), style = MaterialTheme.typography.titleMedium)
                    FlowRow(Modifier.testTag("theme-presets"), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (theme in BuiltInAppearance.entries) {
                            PulseChoice(theme.displayName, style == theme.value, { model.editAppearance { theme.value } },
                                Modifier.testTag("theme-${theme.name}"))
                        }
                    }
                }
            }
            item {
                PulseSection {
                    HexField(R.string.theme_accent, style.accent) { color -> model.editAppearance { it.copy(accent = color) } }
                    HexField(R.string.theme_background, style.background) { color -> model.editAppearance { it.copy(background = color) } }
                }
            }
            item {
                PulseSection {
                    AppearanceSlider(R.string.theme_glow, style.glow, 0f..0.8f, true) { value ->
                        model.editAppearance { it.copy(glow = value) }
                    }
                    AppearanceSlider(R.string.theme_blur, style.blur.toFloat(), 0f..56f, false) { value ->
                        model.editAppearance { it.copy(blur = value.roundToInt()) }
                    }
                    AppearanceSlider(R.string.theme_corner, style.corner.toFloat(), 0f..32f, false) { value ->
                        model.editAppearance { it.copy(corner = value.roundToInt()) }
                    }
                    AppearanceSlider(R.string.theme_opacity, style.panelOpacity, .35f..1f, true) { value ->
                        model.editAppearance { it.copy(panelOpacity = value) }
                    }
                    AppearanceSlider(R.string.theme_motion, style.motion, 0f..1f, true) { value ->
                        model.editAppearance { it.copy(motion = value) }
                    }
                }
            }
            item {
                PulseSection {
                    Text(stringResource(R.string.theme_player_style), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (option in PlayerStyle.entries) {
                            val label = if (option == PlayerStyle.ARTWORK) R.string.theme_style_artwork else R.string.theme_style_compact
                            PulseChoice(stringResource(label), style.playerStyle == option,
                                { model.editAppearance { it.copy(playerStyle = option) } },
                                Modifier.testTag("theme-style-${option.name}"))
                        }
                    }
                    PulseToggleRow(stringResource(R.string.theme_artwork_colors), style.artworkColors,
                        { enabled -> model.editAppearance { it.copy(artworkColors = enabled) } })
                }
            }
            item {
                Row(Modifier.fillMaxWidth().clip(CardShape).background(Panel).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    PulseIconButton(stringResource(R.string.theme_save), { name = ""; naming = true }) {
                        PulseIcon(R.drawable.ic_pulse_add)
                    }
                    PulseIconButton(stringResource(R.string.theme_import), {
                        importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    }) { PulseIcon(R.drawable.ic_pulse_import) }
                    PulseIconButton(stringResource(R.string.theme_export), { exporter.launch("vessam-theme.json") }) {
                        PulseIcon(R.drawable.ic_pulse_export)
                    }
                }
                if (message != 0) Text(stringResource(message), color = Muted)
            }
            items(collection.saved, key = { it.name }) { saved ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseChoice(saved.name, style == saved.value, { model.editAppearance { saved.value } }, Modifier.weight(1f))
                    PulseIconButton(stringResource(R.string.delete), { model.deleteAppearance(saved.name) }) {
                        PulseIcon(R.drawable.ic_pulse_delete)
                    }
                }
            }
        }
    }

    if (naming) {
        val canSave = name.isNotBlank() && (collection.saved.size < MAX_SAVED_THEMES ||
            collection.saved.any { it.name.equals(name.trim(), ignoreCase = true) })
        AlertDialog(onDismissRequest = { naming = false }, shape = CardShape, containerColor = Panel, title = { Text(stringResource(R.string.theme_save)) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(32) }, singleLine = true,
                        label = { Text(stringResource(R.string.theme_name)) })
                    if (collection.saved.size >= MAX_SAVED_THEMES) Text(stringResource(R.string.theme_limit, MAX_SAVED_THEMES))
                }
            }, confirmButton = {
                PulseButton(stringResource(R.string.save), { model.saveAppearance(name); naming = false }, enabled = canSave)
            }, dismissButton = { TextButton({ naming = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
internal fun HexField(label: Int, color: Int, save: (Int) -> Unit) {
    val formatted = String.format(Locale.ROOT, "#%06X", color)
    var draft by rememberSaveable(color) { mutableStateOf(formatted) }
    val value = parseHexColor(draft)
    val description = stringResource(label)
    Text(description, color = Muted, style = MaterialTheme.typography.labelMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
        Box(Modifier.size(24.dp).clip(CardShape).background(rgbColor(value ?: color)))
        BasicTextField(draft, { draft = it.take(7) }, modifier = Modifier.weight(1f)
            .clip(CardShape).background(Background)
            .border(Pulse.hairline, if (value == null) MaterialTheme.colorScheme.error else Muted.copy(alpha = .35f), CardShape)
            .semantics { contentDescription = description }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), cursorBrush = SolidColor(Accent),
            decorationBox = { input ->
                Box(Modifier.heightIn(min = Pulse.touchTarget).padding(horizontal = Pulse.smallSpace),
                    contentAlignment = Alignment.CenterStart) { input() }
            })
        PulseIconButton(stringResource(R.string.theme_apply), { value?.let(save) },
            enabled = value != null && value != color) { PulseIcon(R.drawable.ic_pulse_check, tint = Accent) }
    }
}

@Composable
internal fun AppearanceSlider(label: Int, value: Float, range: ClosedFloatingPointRange<Float>,
                             percent: Boolean,
                             format: Int = if (percent) R.string.visualizer_percentage else R.string.theme_dimension,
                             save: (Float) -> Unit) {
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = draft ?: value
    val description = stringResource(label)
    Text(stringResource(format,
        description, (shown * if (percent) 100 else 1).roundToInt()), color = Muted)
    PulseSlider(shown, { draft = it }, valueRange = range, onValueChangeFinished = {
        draft?.let(save)
        draft = null
    }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = description })
}
