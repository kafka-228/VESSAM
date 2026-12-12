package com.vessam.music.equalizer

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class EqualizerPreset(val name: String, val curve: Map<Int, Int>)
data class EqualizerSettings(
    val enabled: Boolean = false,
    val curve: Map<Int, Int> = emptyMap(),
    val customPresets: List<EqualizerPreset> = emptyList()
)

enum class FactoryPreset(private vararg val levels: Int) {
    FLAT(0, 0, 0, 0, 0, 0, 0, 0),
    ROCK(4, 3, 0, -2, 0, 2, 4, 4),
    POP(-1, 1, 3, 4, 2, 0, -1, -2),
    JAZZ(3, 2, 0, 1, 2, 3, 2, 3),
    ELECTRONIC(5, 4, 1, -2, 1, 3, 4, 4),
    BASS_BOOST(7, 6, 4, 1, 0, 0, 0, 0),
    CLASSICAL(3, 2, 0, -1, -1, 1, 3, 4);

    val curve: Map<Int, Int>
        get() = listOf(50, 100, 250, 500, 1000, 3000, 8000, 16000)
            .zip(levels.map { it * 100 }).toMap()
}


internal fun bandLevels(curve: Map<Int, Int>, frequencies: List<Int>, range: IntRange): List<Int> {
    val points = curve.entries.sortedBy { it.key }
    return frequencies.map { frequency ->
        val high = points.indexOfFirst { it.key >= frequency }
        val gain = when {
            points.isEmpty() -> 0
            high < 0 -> points.last().value
            high == 0 -> points.first().value
            else -> {
                val low = points[high - 1]
                val upper = points[high]
                val ratio = ln(frequency.toDouble() / low.key) / ln(upper.key.toDouble() / low.key)
                (low.value + (upper.value - low.value) * ratio).roundToInt()
            }
        }
        gain.coerceIn(range)
    }
}

internal fun preampGain(levels: List<Int>): Float {
    // Conservatively reserve headroom for overlapping boosted bands, plus 1 dB for filter peaks.
    val boost = levels.sumOf { it.coerceAtLeast(0) }
    return if (boost == 0) 1f else 10.0.pow(-(boost + 100) / 2000.0).toFloat()
}

class EqualizerPreferences(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("equalizer_v1")
    val settings = store.data.map { decode(it[key]) }

    suspend fun update(change: (EqualizerSettings) -> EqualizerSettings) {
        store.edit { it[key] = encode(change(decode(it[key]))) }
    }

    private fun decode(raw: String?): EqualizerSettings {
        if (raw == null) return EqualizerSettings()
        return try {
            val value = JSONObject(raw)
            val presets = value.optJSONArray("presets") ?: JSONArray()
            EqualizerSettings(value.optBoolean("enabled"), readCurve(value.optJSONObject("curve")),
                List(presets.length()) { index ->
                    val preset = presets.getJSONObject(index)
                    EqualizerPreset(preset.getString("name"), readCurve(preset.optJSONObject("curve")))
                })
        } catch (_: JSONException) {
            EqualizerSettings()
        }
    }

    private fun readCurve(value: JSONObject?): Map<Int, Int> = buildMap {
        if (value != null) for (key in value.keys()) {
            val frequency = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
            put(frequency, value.optInt(key))
        }
    }

    private fun encode(value: EqualizerSettings) = JSONObject().apply {
        put("enabled", value.enabled)
        put("curve", JSONObject(value.curve.mapKeys { it.key.toString() }))
        put("presets", JSONArray(value.customPresets.map { preset ->
            JSONObject().put("name", preset.name).put("curve", JSONObject(preset.curve.mapKeys { it.key.toString() }))
        }))
    }.toString()
}
