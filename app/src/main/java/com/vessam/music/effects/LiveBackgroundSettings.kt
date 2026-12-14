package com.vessam.music.effects

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import kotlin.math.exp
import kotlin.math.sqrt

internal enum class LiveBackgroundMode { STATIC, AURORA, NEBULA, LIQUID, PULSE }
internal enum class BackgroundPalette { ARTWORK, THEME, CUSTOM }

internal data class LiveBackgroundSettings(
    val mode: LiveBackgroundMode = LiveBackgroundMode.STATIC,
    val palette: BackgroundPalette = BackgroundPalette.ARTWORK,
    val colorOne: Int = 0x80FFE1,
    val colorTwo: Int = 0x826DFF,
    val reactive: Boolean = true,
    val speed: Float = 1f,
    val intensity: Float = .65f,
    val brightness: Float = .65f,
    val blur: Float = .5f,
    val particles: Int = 36,
    val sensitivity: Float = 1f,
    val dim: Float = .22f
) {
    val needsAudio get() = isVisible && reactive
    val isVisible get() = mode != LiveBackgroundMode.STATIC && intensity > 0f && brightness > 0f && dim < 1f
}

internal const val MAX_BACKGROUND_PARTICLES = 96

internal class LiveBackgroundPreferences(private val store: DataStore<Preferences>) {
    private val mode = stringPreferencesKey("live_background_mode")
    private val palette = stringPreferencesKey("live_background_palette")
    private val colorOne = intPreferencesKey("live_background_color_one")
    private val colorTwo = intPreferencesKey("live_background_color_two")
    private val reactive = booleanPreferencesKey("live_background_reactive")
    private val speed = floatPreferencesKey("live_background_speed")
    private val intensity = floatPreferencesKey("live_background_intensity")
    private val brightness = floatPreferencesKey("live_background_brightness")
    private val blur = floatPreferencesKey("live_background_blur")
    private val particles = intPreferencesKey("live_background_particles")
    private val sensitivity = floatPreferencesKey("live_background_sensitivity")
    private val dim = floatPreferencesKey("live_background_dim")

    val settings = store.data.map(::read)

    suspend fun update(change: (LiveBackgroundSettings) -> LiveBackgroundSettings) {
        store.edit { values ->
            val next = change(read(values)).bounded()
            values[mode] = next.mode.name
            values[palette] = next.palette.name
            values[colorOne] = next.colorOne
            values[colorTwo] = next.colorTwo
            values[reactive] = next.reactive
            values[speed] = next.speed
            values[intensity] = next.intensity
            values[brightness] = next.brightness
            values[blur] = next.blur
            values[particles] = next.particles
            values[sensitivity] = next.sensitivity
            values[dim] = next.dim
        }
    }

    private fun read(values: Preferences): LiveBackgroundSettings {
        val defaults = LiveBackgroundSettings()
        return LiveBackgroundSettings(
            mode = LiveBackgroundMode.entries.firstOrNull { it.name == values[mode] } ?: defaults.mode,
            palette = BackgroundPalette.entries.firstOrNull { it.name == values[palette] } ?: defaults.palette,
            colorOne = values[colorOne] ?: defaults.colorOne,
            colorTwo = values[colorTwo] ?: defaults.colorTwo,
            reactive = values[reactive] ?: defaults.reactive,
            speed = values[speed] ?: defaults.speed,
            intensity = values[intensity] ?: defaults.intensity,
            brightness = values[brightness] ?: defaults.brightness,
            blur = values[blur] ?: defaults.blur,
            particles = values[particles] ?: defaults.particles,
            sensitivity = values[sensitivity] ?: defaults.sensitivity,
            dim = values[dim] ?: defaults.dim
        ).bounded()
    }
}

private fun Float.bounded(fallback: Float, low: Float = 0f, high: Float = 1f): Float =
    if (isFinite()) coerceIn(low, high) else fallback

private fun LiveBackgroundSettings.bounded() = copy(
    colorOne = colorOne and 0xffffff,
    colorTwo = colorTwo and 0xffffff,
    speed = speed.bounded(1f, 0f, 2f),
    intensity = intensity.bounded(.65f),
    brightness = brightness.bounded(.65f),
    blur = blur.bounded(.5f),
    particles = particles.coerceIn(0, MAX_BACKGROUND_PARTICLES),
    sensitivity = sensitivity.bounded(1f, .5f, 3f),
    dim = dim.bounded(.22f)
)

/** A bounded envelope keeps changes in the audio signal from flashing the background. */
internal fun backgroundEnergy(previous: Float, rms: Float, sensitivity: Float, seconds: Float): Float {
    val target = sqrt((rms * sensitivity).coerceIn(0f, 1f))
    val timeConstant = if (target > previous) .22f else .48f
    val weight = 1f - exp(-seconds.coerceIn(0f, .1f) / timeConstant)
    return (previous + (target - previous) * weight).coerceIn(0f, 1f)
}
