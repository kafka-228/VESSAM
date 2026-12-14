package com.vessam.music.effects

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vessam.music.visualizer.VisualizerColorStyle
import com.vessam.music.visualizer.VisualizerSettings
import com.vessam.music.visualizer.readVisualizerSettings
import com.vessam.music.visualizer.writeVisualizerSettings
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val PLAYER_PRESET_FILE_LIMIT = 8192
internal const val MAX_PLAYER_PRESETS = 24
internal const val MAX_PRESET_NAME = 32

internal class PlayerPresetPreferences(private val store: DataStore<Preferences>) {
    val presentation = store.data.map(::readPresentation).distinctUntilChanged()
    val saved = store.data.map { it[savedPresets] }.distinctUntilChanged().map(::readSavedPresets)

    suspend fun apply(presentation: PlayerPresentation) {
        store.edit { writePresentation(it, presentation) }
    }

    suspend fun editLook(change: (PlayerLook) -> PlayerLook) {
        store.edit { writeLook(it, change(readLook(it))) }
    }

    suspend fun saveCurrent(name: String): Boolean = editSaved { items, values ->
        add(items, name, readPresentation(values))
    }

    suspend fun copy(preset: PlayerPreset, name: String): Boolean = editSaved { items, _ ->
        add(items, name, preset.presentation)
    }

    suspend fun rename(id: String, name: String): Boolean = editSaved { items, _ ->
        val existing = items.firstOrNull { it.id == id } ?: return@editSaved null
        val label = availableName(name, items.filterNot { it.id == id }) ?: return@editSaved null
        items.map { if (it.id == existing.id) it.copy(name = label) else it }
    }

    suspend fun delete(id: String) {
        editSaved { items, _ -> items.filterNot { it.id == id } }
    }

    private suspend fun editSaved(
        change: (List<PlayerPreset>, Preferences) -> List<PlayerPreset>?
    ): Boolean {
        var changed = false
        store.edit { values ->
            val next = change(readSavedPresets(values[savedPresets]), values)
            if (next != null) {
                values[savedPresets] = JSONArray(next.map {
                    PlayerPresetFile.encodeObject(it).put("id", it.id)
                }).toString()
                changed = true
            }
        }
        return changed
    }

    private fun add(items: List<PlayerPreset>, name: String, display: PlayerPresentation): List<PlayerPreset>? {
        if (items.size >= MAX_PLAYER_PRESETS) return null
        val label = availableName(name, items) ?: return null
        return items + PlayerPreset(UUID.randomUUID().toString(), label, display)
    }

    private fun availableName(name: String, items: List<PlayerPreset>): String? {
        val proposed = name.trim().take(MAX_PRESET_NAME).ifBlank { return null }
        val taken = (factoryPlayerPresets + items).map { it.name.lowercase() }.toSet()
        if (proposed.lowercase() !in taken) return proposed
        for (index in 2..MAX_PLAYER_PRESETS + 2) {
            val suffix = " ($index)"
            val candidate = proposed.take(MAX_PRESET_NAME - suffix.length).trimEnd() + suffix
            if (candidate.lowercase() !in taken) return candidate
        }
        return null
    }
}

private val savedPresets = stringPreferencesKey("player_presets_v1")
private val accent = intPreferencesKey("player_palette_accent")
private val background = intPreferencesKey("player_palette_background")
private val coverScale = floatPreferencesKey("player_cover_scale")
private val coverShape = stringPreferencesKey("player_cover_shape")
private val intensity = floatPreferencesKey("player_fx_intensity")

private fun readLook(values: Preferences): PlayerLook {
    val base = values[background]
    val ink = values[accent]
    return PlayerLook(
        palette = if (base != null && ink != null) PlayerPalette(ink, base) else null,
        coverScale = values[coverScale] ?: 1f,
        coverShape = CoverShape.entries.firstOrNull { it.name == values[coverShape] } ?: CoverShape.DEFAULT,
        intensity = values[intensity] ?: 1f
    ).bounded()
}

private fun writeLook(values: MutablePreferences, look: PlayerLook) {
    val bounded = look.bounded()
    val palette = bounded.palette
    if (palette == null) {
        values.remove(accent)
        values.remove(background)
    } else {
        values[accent] = palette.accent
        values[background] = palette.background
    }
    values[coverScale] = bounded.coverScale
    values[coverShape] = bounded.coverShape.name
    values[intensity] = bounded.intensity
}

internal fun readPresentation(values: Preferences) =
    PlayerPresentation(readLook(values), readLiveBackgroundSettings(values), readVisualizerSettings(values))

internal fun writePresentation(values: MutablePreferences, presentation: PlayerPresentation) {
    writeLook(values, presentation.look)
    writeLiveBackgroundSettings(values, presentation.background)
    writeVisualizerSettings(values, presentation.visualizer)
}

private fun readSavedPresets(raw: String?): List<PlayerPreset> {
    if (raw == null) return emptyList()
    val list = try { JSONArray(raw) } catch (_: JSONException) { return emptyList() }
    return buildList {
        for (index in 0 until minOf(list.length(), MAX_PLAYER_PRESETS)) {
            val item = list.optJSONObject(index) ?: continue
            val id = item.optString("id")
            if (id.isBlank() || any { it.id == id }) continue
            PlayerPresetFile.decodeObject(item)?.let { add(it.copy(id = id)) }
        }
    }
}

internal object PlayerPresetFile {
    private const val VERSION = 1

    private val schema = mutablePreferencesOf().also {
        writePresentation(it, PlayerPresentation(
            look = PlayerLook(palette = PlayerPalette(0, 0)),
            visualizer = VisualizerSettings(colorStyle = VisualizerColorStyle.SOLID)
        ))
    }.asMap()

    fun encode(preset: PlayerPreset): String = encodeObject(preset).toString(2)

    fun encodeObject(preset: PlayerPreset): JSONObject {
        val values = mutablePreferencesOf()
        writePresentation(values, preset.presentation)
        val fields = JSONObject()
        for ((key, value) in values.asMap()) fields.put(key.name, value)
        return JSONObject().put("vessamPlayerPreset", VERSION).put("name", preset.name).put("settings", fields)
    }

    fun decode(text: String): PlayerPreset? = try {
        if (text.toByteArray(Charsets.UTF_8).size > PLAYER_PRESET_FILE_LIMIT) null else decodeObject(JSONObject(text))
    } catch (_: JSONException) { null }

    fun decodeObject(file: JSONObject): PlayerPreset? {
        if (file.optInt("vessamPlayerPreset", -1) != VERSION) return null
        val name = (file.opt("name") as? String)?.trim()?.take(MAX_PRESET_NAME) ?: return null
        if (name.isBlank()) return null
        val fields = file.optJSONObject("settings") ?: return null
        if (!fields.has("visualizer_mode") || !fields.has("live_background_mode") || !fields.has(coverShape.name)) return null
        val values = mutablePreferencesOf()
        for ((key, sample) in schema) {
            if (!fields.has(key.name)) continue
            val raw = fields.opt(key.name)
            when (sample) {
                is String -> values[stringPreferencesKey(key.name)] = raw as? String ?: return null
                is Boolean -> values[booleanPreferencesKey(key.name)] =
                    raw as? Boolean ?: return null
                is Int -> {
                    val number = raw as? Number ?: return null
                    if (number.toDouble() != number.toInt().toDouble()) return null
                    values[intPreferencesKey(key.name)] = number.toInt()
                }
                is Float -> values[floatPreferencesKey(key.name)] =
                    (raw as? Number)?.toFloat()?.takeIf(Float::isFinite) ?: return null
            }
        }
        return PlayerPreset("", name, readPresentation(values))
    }
}
