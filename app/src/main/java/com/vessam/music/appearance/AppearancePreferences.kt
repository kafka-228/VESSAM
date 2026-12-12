package com.vessam.music.appearance

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val THEME_FILE_LIMIT = 8192
internal const val MAX_SAVED_THEMES = 24

internal object AppearanceFile {
    private const val VERSION = 1

    fun encode(theme: Appearance): String =
        JSONObject().put("vessamTheme", VERSION).put("appearance", encodeAppearance(theme)).toString(2)

    fun decode(text: String): Appearance? = try {
        val file = JSONObject(text)
        if (file.getInt("vessamTheme") == VERSION) decodeAppearance(file.getJSONObject("appearance")) else null
    } catch (_: JSONException) {
        null
    }
}

private fun encodeAppearance(value: Appearance) = JSONObject().apply {
    put("accent", value.accent)
    put("background", value.background)
    put("glow", value.glow.toDouble())
    put("blur", value.blur)
    put("corner", value.corner)
    put("panelOpacity", value.panelOpacity.toDouble())
    put("motion", value.motion.toDouble())
    put("playerStyle", value.playerStyle.name)
    put("artworkColors", value.artworkColors)
}

private fun JSONObject.finiteFloat(key: String): Float =
    getDouble(key).toFloat().takeIf(Float::isFinite) ?: throw JSONException("Invalid number for $key")

private fun decodeAppearance(raw: JSONObject): Appearance = Appearance(
    accent = raw.getInt("accent").coerceIn(0, 0xFFFFFF),
    background = raw.getInt("background").coerceIn(0, 0xFFFFFF),
    glow = raw.finiteFloat("glow").coerceIn(0f, .8f),
    blur = raw.getInt("blur").coerceIn(0, 56),
    corner = raw.getInt("corner").coerceIn(0, 32),
    panelOpacity = raw.finiteFloat("panelOpacity").coerceIn(.35f, 1f),
    motion = raw.finiteFloat("motion").coerceIn(0f, 1f),
    playerStyle = PlayerStyle.entries.find { it.name == raw.getString("playerStyle") }
        ?: throw JSONException("Unknown player style"),
    artworkColors = raw.getBoolean("artworkColors")
)

internal class AppearancePreferences(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("appearance_v1")
    val themes = store.data.map { decode(it[key]) }

    suspend fun update(change: (AppearanceCollection) -> AppearanceCollection) {
        store.edit { values ->
            val selected = change(decode(values[key]))
            values[key] = JSONObject().put("active", encodeAppearance(selected.active)).put("saved",
                JSONArray(selected.saved.map {
                    JSONObject().put("name", it.name).put("appearance", encodeAppearance(it.value))
                })).toString()
        }
    }

    private fun decode(raw: String?): AppearanceCollection {
        if (raw == null) return AppearanceCollection()
        return try {
            val value = JSONObject(raw)
            val saved = value.getJSONArray("saved")
            AppearanceCollection(decodeAppearance(value.getJSONObject("active")),
                List(saved.length()) { index ->
                    val theme = saved.getJSONObject(index)
                    SavedAppearance(theme.getString("name"), decodeAppearance(theme.getJSONObject("appearance")))
                })
        } catch (_: JSONException) { AppearanceCollection() }
    }
}
