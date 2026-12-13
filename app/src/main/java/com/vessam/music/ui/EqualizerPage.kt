package com.vessam.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.equalizer.EqualizerState
import com.vessam.music.equalizer.FactoryPreset
import com.vessam.music.equalizer.bandLevels
import kotlin.math.roundToInt
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqualizerPage(model: MusicViewModel) {
    val settings by model.equalizer.collectAsStateWithLifecycle()
    val state by model.equalizerStatus.collectAsStateWithLifecycle()
    val ready = state as? EqualizerState.Ready
    val enabledLabel = stringResource(R.string.eq_enabled)
    var newPreset by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize().testTag("equalizer-page"),
        contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PulseSection {
                PulseToggleRow(enabledLabel, settings.enabled && ready?.active == true, model::enableEqualizer,
                    Modifier.testTag("eq-toggle"), enabled = ready != null)
                if (ready == null) {
                    val message = if (state == EqualizerState.Waiting) R.string.eq_waiting else R.string.eq_unavailable
                    Text(stringResource(message), color = Muted, modifier = Modifier.testTag("eq-status"))
                }
            }
        }
        if (ready != null) {
            item {
                Text(stringResource(R.string.eq_presets), color = Muted)
                FlowRow(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FactoryPreset.entries.forEach { preset ->
                        val title = if (preset == FactoryPreset.BASS_BOOST) "Bass Boost"
                        else preset.name.lowercase().replaceFirstChar(Char::uppercase)
                        PulseChoice(title, settings.curve == preset.curve || (preset == FactoryPreset.FLAT && settings.curve.isEmpty()),
                            { model.setEqualizerCurve(preset.curve) }, Modifier.testTag("eq-preset-${preset.name}"))
                    }
                }
            }
            val levels = bandLevels(settings.curve, ready.frequencies, ready.range)
            itemsIndexed(ready.frequencies, key = { index, _ -> index }) { index, frequency ->
                val level = levels[index]
                EqualizerBand(frequency, level, ready.range) { gain ->
                    model.setEqualizerBand(ready.frequencies, ready.range, frequency, gain)
                }
            }
            item {
                PulseButton(stringResource(R.string.eq_save_preset), { name = ""; newPreset = true },
                    Modifier.testTag("eq-save"))
            }
            itemsIndexed(settings.customPresets, key = { _, preset -> preset.name }) { _, preset ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseChoice(preset.name, settings.curve == preset.curve,
                        { model.setEqualizerCurve(preset.curve) }, Modifier.weight(1f))
                    PulseIconButton(stringResource(R.string.delete), { model.deleteEqualizerPreset(preset.name) }) {
                        PulseIcon(R.drawable.ic_pulse_delete)
                    }
                }
            }
        }
    }

    if (newPreset) {
        AlertDialog(
            onDismissRequest = { newPreset = false }, shape = CardShape, containerColor = Panel,
            title = { Text(stringResource(R.string.eq_save_preset)) },
            text = {
                OutlinedTextField(name, { name = it.take(48) }, singleLine = true,
                    label = { Text(stringResource(R.string.eq_preset_name)) })
            },
            confirmButton = {
                PulseButton(stringResource(R.string.save), { model.saveEqualizerPreset(name); newPreset = false },
                    enabled = name.isNotBlank())
            },
            dismissButton = { TextButton({ newPreset = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun EqualizerBand(frequency: Int, level: Int, range: IntRange, set: (Int) -> Unit) {
    var preview by remember(frequency, range) { mutableStateOf<Float?>(null) }
    val shown = preview ?: level.toFloat()
    val locale = Locale.getDefault()
    val label = if (frequency >= 1000)
        stringResource(R.string.eq_khz, String.format(locale, "%.1f", frequency / 1000.0))
    else stringResource(R.string.eq_hz, frequency)
    PulseSection {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.eq_db, String.format(locale, "%+.1f", shown / 100.0)),
                color = Accent, style = MaterialTheme.typography.labelLarge)
        }
        PulseSlider(shown, { preview = it }, valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { preview?.let { set(it.roundToInt()) }; preview = null },
            modifier = Modifier.fillMaxWidth().testTag("eq-band-$frequency").semantics { contentDescription = label })
    }
}
