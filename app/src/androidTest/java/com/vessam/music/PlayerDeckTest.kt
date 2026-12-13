package com.vessam.music

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.appearance.Appearance
import com.vessam.music.ui.FullPlayer
import com.vessam.music.ui.VessamTheme
import org.junit.Rule
import org.junit.Test

class PlayerDeckTest {
    @get:Rule val ui = createComposeRule()

    @Test fun playerKeepsTheTransportVisibleAt320DpWithDoubleFontScale() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val store = ViewModelStore()
        lateinit var model: MusicViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            model = ViewModelProvider.create(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[MusicViewModel::class]
        }
        try {
            val scale = mutableFloatStateOf(1f)
            ui.setContent {
                val density = Density(LocalDensity.current.density, scale.floatValue)
                CompositionLocalProvider(LocalDensity provides density) {
                    VessamTheme(Appearance()) {
                        Box(Modifier.requiredSize(320.dp, 480.dp)) {
                            FullPlayer(
                                state = Transport(id = "file:///nonexistent-test-track", title = "A long track title · Album version",
                                    artist = "A long artist name", duration = 180_000),
                                favorite = false, model = model, visible = true, artworkMotion = Modifier,
                                collapse = {}, openQueue = {}, openVisualizer = {}, openEqualizer = {}, openLyrics = {}
                            )
                        }
                    }
                }
            }

            ui.runOnIdle { scale.floatValue = 2f }
            for (tag in listOf("close-player", "player-menu", "player-seek", "player-shuffle", "player-repeat",
                "player-queue", "open-visualizer", "open-equalizer", "open-lyrics")) {
                ui.onNodeWithTag(tag).assertIsDisplayed()
            }
            for (control in listOf(R.string.previous, R.string.play, R.string.next)) {
                ui.onNodeWithContentDescription(app.getString(control)).assertIsDisplayed()
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
        }
    }
}
