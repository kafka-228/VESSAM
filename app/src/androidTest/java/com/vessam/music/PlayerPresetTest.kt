package com.vessam.music

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.effects.CoverShape
import com.vessam.music.effects.PlayerPalette
import com.vessam.music.effects.PlayerPresentation
import com.vessam.music.effects.PlayerPresetFile
import com.vessam.music.effects.PlayerPresetPreferences
import com.vessam.music.effects.factoryPlayerPresets
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlayerPresetTest {
    @Test fun presetsRoundTripThroughJsonAndRejectBrokenFiles() {
        assertEquals(6, factoryPlayerPresets.size)
        for (preset in factoryPlayerPresets) {
            val encoded = PlayerPresetFile.encode(preset)
            val decoded = requireNotNull(PlayerPresetFile.decode(encoded))
            assertEquals(preset.name, decoded.name)
            assertEquals(preset.presentation, decoded.presentation)
            val invalid = JSONObject(encoded)
            invalid.getJSONObject("settings").put("visualizer_bands", "wide")
            assertNull(PlayerPresetFile.decode(invalid.toString()))
        }
        assertNull(PlayerPresetFile.decode("{}"))
        assertNull(PlayerPresetFile.decode(PlayerPresetFile.encode(factoryPlayerPresets.first()) + " ".repeat(9000)))
    }

    @Test fun applyingSavingCopyingRenamingAndResettingPreserveOtherPreferencesAcrossReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "player-preset-${System.nanoTime()}.preferences_pb")
        val beforeClose = Job()
        val afterClose = Job()
        val theme = stringPreferencesKey("appearance_v1")
        try {
            val firstStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + beforeClose)) { file }
            firstStore.edit { it[theme] = "existing theme preferences" }
            val first = PlayerPresetPreferences(firstStore)
            val cosmos = factoryPlayerPresets.first { it.id == "cosmos" }.presentation
            first.apply(cosmos)
            assertEquals(cosmos, first.presentation.first())
            first.editLook { it.copy(coverScale = .65f, coverShape = CoverShape.ROUNDED,
                palette = PlayerPalette(0x7766aa, 0x120A21), intensity = .43f) }
            val custom = first.presentation.first()
            assertTrue(first.saveCurrent("Night sky"))
            val original = first.saved.first().single()
            assertEquals(custom, original.presentation)
            val fromFile = requireNotNull(PlayerPresetFile.decode(PlayerPresetFile.encode(original)))
            assertTrue(first.copy(fromFile, fromFile.name))
            val copied = first.saved.first().last()
            assertNotEquals(original.id, copied.id)
            assertEquals("Night sky (2)", copied.name)
            assertTrue(first.rename(copied.id, "Orbit study"))
            first.delete(original.id)
            beforeClose.cancelAndJoin()

            val reopenedStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + afterClose)) { file }
            val reopened = PlayerPresetPreferences(reopenedStore)
            assertEquals(custom, reopened.presentation.first())
            val saved = reopened.saved.first().single()
            assertEquals("Orbit study", saved.name)
            assertEquals(copied.id, saved.id)
            assertEquals(custom, saved.presentation)
            reopened.apply(PlayerPresentation())
            assertEquals(PlayerPresentation(), reopened.presentation.first())
            assertEquals(listOf(saved), reopened.saved.first())
            assertEquals("existing theme preferences", reopenedStore.data.first()[theme])
        } finally {
            beforeClose.cancelAndJoin()
            afterClose.cancelAndJoin()
            file.delete()
        }
        Unit
    }
}
