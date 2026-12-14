package com.vessam.music.visualizer

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map

internal class VisualizerPreferences(private val store: DataStore<Preferences>) {
    val settings = store.data.map(::readVisualizerSettings)

    suspend fun update(change: (VisualizerSettings) -> VisualizerSettings) {
        store.edit { writeVisualizerSettings(it, change(readVisualizerSettings(it))) }
    }
}

internal fun writeVisualizerSettings(values: MutablePreferences, settings: VisualizerSettings) {
    val value = settings.bounded()
    values[mode] = value.mode.name
    values[color] = value.color.name
    values[sensitivity] = value.sensitivity
    values[intensity] = value.intensity
    values[playerMode] = value.playerMode.name
    values[glow] = value.glow
    values[opacity] = value.opacity
    values[frameRate] = value.frameRate.name
    values[bands] = value.bands
    values[thickness] = value.thickness
    values[spacing] = value.spacing
    values[amplitude] = value.amplitude
    values[smoothing] = value.smoothing
    values[attack] = value.attack
    values[release] = value.release
    values[rounding] = value.rounding
    values[mirror] = value.mirror
    val style = value.colorStyle
    if (style == null) values.remove(colorStyle) else values[colorStyle] = style.name
}

private val mode = stringPreferencesKey("visualizer_mode")
private val color = stringPreferencesKey("visualizer_color")
private val sensitivity = floatPreferencesKey("visualizer_sensitivity")
private val intensity = floatPreferencesKey("visualizer_intensity")
private val playerMode = stringPreferencesKey("player_visualization")
private val glow = floatPreferencesKey("visualizer_glow")
private val opacity = floatPreferencesKey("visualizer_opacity")
private val frameRate = stringPreferencesKey("visualizer_frame_rate")
private val bands = intPreferencesKey("visualizer_bands")
private val thickness = floatPreferencesKey("visualizer_thickness")
private val spacing = floatPreferencesKey("visualizer_spacing")
private val amplitude = floatPreferencesKey("visualizer_amplitude")
private val smoothing = floatPreferencesKey("visualizer_smoothing")
private val attack = floatPreferencesKey("visualizer_attack")
private val release = floatPreferencesKey("visualizer_release")
private val rounding = floatPreferencesKey("visualizer_rounding")
private val mirror = booleanPreferencesKey("visualizer_mirror")
private val colorStyle = stringPreferencesKey("visualizer_color_style")
private val defaults = VisualizerSettings()

internal fun readVisualizerSettings(values: Preferences) = VisualizerSettings(
    mode = VisualizerMode.entries.firstOrNull { it.name == values[mode] } ?: defaults.mode,
    color = VisualizerColor.entries.firstOrNull { it.name == values[color] } ?: defaults.color,
    sensitivity = values[sensitivity] ?: defaults.sensitivity,
    intensity = values[intensity] ?: defaults.intensity,
    playerMode = PlayerVisualization.entries.firstOrNull { it.name == values[playerMode] } ?: defaults.playerMode,
    glow = values[glow] ?: defaults.glow,
    opacity = values[opacity] ?: defaults.opacity,
    frameRate = VisualizerFrameRate.entries.firstOrNull { it.name == values[frameRate] } ?: defaults.frameRate,
    bands = values[bands] ?: defaults.bands,
    thickness = values[thickness] ?: defaults.thickness,
    spacing = values[spacing] ?: defaults.spacing,
    amplitude = values[amplitude] ?: defaults.amplitude,
    smoothing = values[smoothing] ?: defaults.smoothing,
    attack = values[attack] ?: defaults.attack,
    release = values[release] ?: defaults.release,
    rounding = values[rounding] ?: defaults.rounding,
    mirror = values[mirror] ?: defaults.mirror,
    colorStyle = VisualizerColorStyle.entries.firstOrNull { it.name == values[colorStyle] }
).bounded()

private fun VisualizerSettings.bounded() = copy(
    sensitivity = sensitivity.bounded(defaults.sensitivity, .5f..3f),
    intensity = intensity.bounded(defaults.intensity, .15f..1f),
    glow = glow.bounded(defaults.glow),
    opacity = opacity.bounded(defaults.opacity),
    bands = if (bands in visualizerBandCounts) bands else defaults.bands,
    thickness = thickness.bounded(defaults.thickness, visualizerThicknessRange),
    spacing = spacing.bounded(defaults.spacing),
    amplitude = amplitude.bounded(defaults.amplitude, visualizerAmplitudeRange),
    smoothing = smoothing.bounded(defaults.smoothing),
    attack = attack.bounded(defaults.attack, visualizerAttackRange),
    release = release.bounded(defaults.release, visualizerReleaseRange),
    rounding = rounding.bounded(defaults.rounding)
)

private fun Float.bounded(fallback: Float, range: ClosedFloatingPointRange<Float> = 0f..1f) =
    if (isFinite()) coerceIn(range) else fallback
