package com.vessam.music

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import com.vessam.music.library.Track
import java.io.File
import org.junit.Rule
import org.junit.Test

class LyricsPlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun importedLyricsHighlightSeekAndRetainTheTrackDelay() {
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MusicViewModel::class.java] }
        val cache = ui.activity.cacheDir
        val audio = File.createTempFile("lyrics-audio-", ".wav", cache)
        val lyrics = File.createTempFile("lyrics-text-", ".lrc", cache)
        val id = Uri.fromFile(audio).toString()
        val track = Track(id, "Lyrics test", "", "", "", null, 120000)
        try {
            audio.writeBytes(testWav())
            lyrics.writeText("[00:00.00] Opening\n[00:12.00] Chorus")
            ui.waitUntil(15000) { model.playback.value.connected }
            ui.runOnIdle {
                model.play(track, listOf(track))
                model.importLyrics(id, Uri.fromFile(lyrics), folder = false) {}
            }
            ui.waitUntil(15000) { model.playback.value.let { it.id == id && it.duration > 0 } }
            ui.runOnIdle { model.toggle() }
            ui.onNodeWithTag("open-player").activate()
            openLyrics()
            val opening = ui.onNodeWithTag("lyric-line-0")
            ui.waitUntil(15000) { runCatching { opening.assertIsSelected() }.isSuccess }
            val chorus = ui.onNodeWithTag("lyric-line-1")
            chorus.performScrollTo().activate()
            ui.waitUntil(15000) { runCatching { chorus.assertIsSelected() }.isSuccess }
            ui.runOnIdle { check(model.position() in 12000..12100) }

            ui.onNodeWithTag("lyrics-later").activate()
            ui.waitUntil(15000) { runCatching { opening.assertIsSelected() }.isSuccess }
            ui.onNodeWithTag("close-lyrics").activate()
            openLyrics()
            ui.waitUntil(15000) { runCatching { opening.assertIsSelected() }.isSuccess }
            chorus.performScrollTo().activate()
            ui.waitUntil(15000) { runCatching { chorus.assertIsSelected() }.isSuccess }
            ui.runOnIdle { check(model.position() in 12250..12350) }
        } finally {
            ui.runOnIdle { model.remove(0, id) }
            audio.delete()
            lyrics.delete()
        }
    }

    private fun openLyrics() {
        ui.onNodeWithTag("open-lyrics").performScrollTo().activate()
        ui.onNodeWithTag("lyrics-page").assertExists()
    }

    private fun SemanticsNodeInteraction.activate() = performSemanticsAction(SemanticsActions.OnClick) { it() }
}
