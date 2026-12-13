package com.vessam.music

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.appearance.Appearance
import com.vessam.music.library.LibraryDatabase
import com.vessam.music.library.Track
import com.vessam.music.ui.AddToPlaylist
import com.vessam.music.ui.PlaylistsPage
import com.vessam.music.ui.VessamTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test

class PlaylistsUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun createAddRenameRemoveAndDeleteAt320DpWithLargeText() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        val dao = LibraryDatabase.get(app).playlists()
        val store = ViewModelStore()
        lateinit var model: MusicViewModel
        instrumentation.runOnMainSync {
            model = ViewModelProvider.create(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[MusicViewModel::class]
        }
        val suffix = System.nanoTime().toString()
        val original = "Evening $suffix"
        val renamed = "After hours $suffix"
        val track = Track("content://media/external_primary/audio/media/999999999", "Saved track", "", "", "", null, 0)
        val picker = mutableStateOf(false)
        try {
            ui.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    VessamTheme(Appearance()) {
                        Box(Modifier.requiredWidth(320.dp).padding(horizontal = 16.dp)) {
                            PlaylistsPage(model, connected = false)
                            if (picker.value) AddToPlaylist(model, track) { picker.value = false }
                        }
                    }
                }
            }

            ui.onNodeWithTag("create-playlist").activate()
            ui.onNodeWithTag("save-playlist").assertIsNotEnabled()
            ui.onNodeWithTag("playlist-name").performTextReplacement(" $original ")
            ui.onNodeWithTag("save-playlist").activate()
            val id = runBlocking {
                withTimeout(15000) { dao.observe().first { lists -> lists.any { it.name == original } }.single { it.name == original }.id }
            }
            awaitNode("open-playlist-$id")

            ui.runOnIdle { picker.value = true }
            ui.onNodeWithTag("pick-playlist-$id").activate()
            val entryId = runBlocking {
                withTimeout(15000) { dao.entries(id).first { it.isNotEmpty() }.single().id }
            }
            ui.onNodeWithTag("open-playlist-$id").activate()
            awaitNode("playlist-track-$entryId")
            ui.onNodeWithTag("playlist-track-$entryId").assertIsDisplayed()
            ui.onNodeWithTag("playlist-actions-$id").activate()
            ui.onNodeWithText(app.getString(R.string.rename)).activate()
            ui.onNodeWithTag("playlist-name").performTextReplacement(renamed)
            ui.onNodeWithTag("save-playlist").activate()
            ui.waitUntil(15000) { runCatching { ui.onNodeWithTag("playlist-title").assertTextEquals(renamed) }.isSuccess }

            ui.onNodeWithTag("playlist-track-actions-$entryId").activate()
            ui.onNodeWithText(app.getString(R.string.remove_track)).activate()
            runBlocking { withTimeout(15000) { dao.entries(id).first { it.isEmpty() } } }
            ui.onNodeWithTag("playlist-actions-$id").activate()
            ui.onNodeWithText(app.getString(R.string.delete)).activate()
            ui.onNodeWithTag("cancel-delete-playlist").activate()
            ui.onNodeWithTag("playlist-title").assertTextEquals(renamed)
            ui.onNodeWithTag("playlist-actions-$id").activate()
            ui.onNodeWithText(app.getString(R.string.delete)).activate()
            ui.onNodeWithTag("confirm-delete-playlist").activate()
            runBlocking { withTimeout(15000) { dao.observe().first { lists -> lists.none { it.id == id } } } }
        } finally {
            instrumentation.runOnMainSync { store.clear() }
            runBlocking {
                dao.observe().first().filter { it.name == original || it.name == renamed }.forEach { dao.delete(it.id) }
            }
        }
    }

    private fun awaitNode(tag: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun SemanticsNodeInteraction.activate() = performSemanticsAction(SemanticsActions.OnClick) { it() }
}
