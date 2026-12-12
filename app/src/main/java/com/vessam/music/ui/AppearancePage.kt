package com.vessam.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

    LazyColumn(Modifier.fillMaxSize().testTag("appearance-page"),
        contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(close, Modifier.testTag("close-appearance")) { Text(stringResource(R.string.back)) }
            Text(stringResource(R.string.theme_presets), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()).testTag("theme-presets"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (theme in BuiltInAppearance.entries) {
                    FilterChip(style == theme.value, { model.editAppearance { theme.value } },
                        { Text(theme.displayName) }, modifier = Modifier.testTag("theme-${theme.name}"))
                }
            }
        }
        item {
            HexField(R.string.theme_accent, style.accent) { color -> model.editAppearance { it.copy(accent = color) } }
            HexField(R.string.theme_background, style.background) { color -> model.editAppearance { it.copy(background = color) } }
        }
        item {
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
        item {
            Text(stringResource(R.string.theme_player_style), color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in PlayerStyle.entries) {
                    val label = if (option == PlayerStyle.ARTWORK) R.string.theme_style_artwork else R.string.theme_style_compact
                    FilterChip(style.playerStyle == option, { model.editAppearance { it.copy(playerStyle = option) } },
                        { Text(stringResource(label)) }, modifier = Modifier.testTag("theme-style-${option.name}"))
                }
            }
            val label = stringResource(R.string.theme_artwork_colors)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                Switch(style.artworkColors, { enabled -> model.editAppearance { it.copy(artworkColors = enabled) } },
                    Modifier.semantics { contentDescription = label })
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton({ name = ""; naming = true }) { Text(stringResource(R.string.theme_save)) }
                TextButton({ importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                    Text(stringResource(R.string.theme_import))
                }
                TextButton({ exporter.launch("vessam-theme.json") }) { Text(stringResource(R.string.theme_export)) }
            }
            if (message != 0) Text(stringResource(message), color = Muted)
        }
        items(collection.saved, key = { it.name }) { saved ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(style == saved.value, { model.editAppearance { saved.value } },
                    { Text(saved.name, maxLines = 1) }, Modifier.weight(1f))
                TextButton({ model.deleteAppearance(saved.name) }) { Text(stringResource(R.string.delete)) }
            }
        }
    }

    if (naming) {
        val canSave = name.isNotBlank() && (collection.saved.size < MAX_SAVED_THEMES ||
            collection.saved.any { it.name.equals(name.trim(), ignoreCase = true) })
        AlertDialog(onDismissRequest = { naming = false }, title = { Text(stringResource(R.string.theme_save)) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(32) }, singleLine = true,
                        label = { Text(stringResource(R.string.theme_name)) })
                    if (collection.saved.size >= MAX_SAVED_THEMES) Text(stringResource(R.string.theme_limit, MAX_SAVED_THEMES))
                }
            }, confirmButton = {
                TextButton({ model.saveAppearance(name); naming = false }, enabled = canSave) { Text(stringResource(R.string.save)) }
            }, dismissButton = { TextButton({ naming = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun HexField(label: Int, color: Int, save: (Int) -> Unit) {
    val formatted = String.format(Locale.ROOT, "#%06X", color)
    var draft by rememberSaveable(color) { mutableStateOf(formatted) }
    val value = parseHexColor(draft)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(26.dp).clip(CardShape).background(rgbColor(value ?: color)))
        OutlinedTextField(draft, { draft = it.take(7) }, modifier = Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(label)) }, isError = value == null)
        TextButton({ value?.let(save) }, enabled = value != null && value != color) { Text(stringResource(R.string.theme_apply)) }
    }
}

@Composable
private fun AppearanceSlider(label: Int, value: Float, range: ClosedFloatingPointRange<Float>,
                             percent: Boolean, save: (Float) -> Unit) {
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = draft ?: value
    val description = stringResource(label)
    Text(stringResource(if (percent) R.string.visualizer_percentage else R.string.theme_dimension,
        description, (shown * if (percent) 100 else 1).roundToInt()), color = Muted)
    Slider(shown, { draft = it }, valueRange = range, onValueChangeFinished = {
        draft?.let(save)
        draft = null
    }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = description })
}
