package com.vessam.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.os.Build
import android.os.PowerManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vessam.music.visualizer.playbackCapture
import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerFrameRate
import kotlin.math.PI
import kotlin.math.sin
import com.vessam.music.equalizer.EqualizerState
import com.vessam.music.equalizer.EqualizerStatus
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import com.vessam.music.library.Track
import com.vessam.music.library.libraryPreferences
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import com.vessam.music.playback.SleepTimerCommand
import com.vessam.music.playback.SleepTimerStatus
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.vessam.music.playback.PlaybackService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class BackgroundPlaybackTest {
    private val ui = createAndroidComposeRule<MainActivity>()
    private val permission = GrantPermissionRule.grant(if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    @get:Rule val rules: RuleChain = RuleChain.outerRule(permission).around(ui)

    @Test fun selectingIndexedWavKeepsPlayingAfterActivityStops() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "Vessam-test-${System.nanoTime()}.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/VessamTests")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }))
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).setApplicationLooper(context.mainLooper).buildAsync()
        try {
            val remote = future.get(15, TimeUnit.SECONDS)
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(testWav()) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            // Inserts through "external" target the primary volume. The library enumerates named volumes.
            val id = android.content.ContentUris.parseId(uri)
            val volume = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val tag = "track:" + android.content.ContentUris.withAppendedId(volume, id)
            ui.onNodeWithTag("nav-${R.string.settings}").activate()
            val haptics = ui.onNodeWithTag("settings-haptics")
            haptics.assertIsOn().activate()
            ui.waitUntil(15000) { runCatching { haptics.assertIsOff() }.isSuccess }
            ui.activityRule.scenario.recreate()
            ui.waitUntil(15000) { runCatching { haptics.assertIsOff() }.isSuccess }
            haptics.activate()
            ui.waitUntil(15000) { runCatching { haptics.assertIsOn() }.isSuccess }
            ui.onNodeWithTag("open-appearance").performScrollTo().activate()
            val crimson = ui.onNodeWithTag("theme-CRIMSON")
            crimson.performScrollTo().activate()
            ui.waitUntil(15000) { runCatching { crimson.assertIsSelected() }.isSuccess }
            ui.activityRule.scenario.recreate()
            ui.waitUntil(15000) { runCatching { crimson.assertIsSelected() }.isSuccess }
            val original = ui.onNodeWithTag("theme-ORIGINAL")
            original.performScrollTo().activate()
            ui.waitUntil(15000) { runCatching { original.assertIsSelected() }.isSuccess }
            ui.onNodeWithTag("close-appearance").activate()
            ui.onNodeWithTag("nav-${R.string.library}").activate()
            ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("library-search").performTextReplacement("vessam-no-match-${System.nanoTime()}")
            ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithTag("clear-library-search").activate()
            ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag(tag).activate()
            ui.waitUntil(15000) {
                var started = false
                instrumentation.runOnMainSync { started = remote.isPlaying && remote.duration == WAV_DURATION_MS }
                started
            }
            ui.onNodeWithTag("nav-${R.string.home}").activate()
            ui.waitUntil(15000) { ui.onAllNodesWithTag("home-recent").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("open-statistics").activate()
            ui.onNodeWithTag("statistics-page").assertExists()
            ui.waitUntil(15000) { ui.onAllNodesWithTag("statistics-activity").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("stats-period-DAY").activate()
            ui.onNodeWithTag("stats-period-DAY").assertIsSelected()
            ui.onNodeWithTag("reset-statistics").activate()
            ui.onNodeWithTag("confirm-reset-statistics").assertExists()
            ui.onNodeWithTag("cancel-reset-statistics").activate()
            ui.onNodeWithTag("confirm-reset-statistics").assertDoesNotExist()
            ui.onNodeWithTag("nav-${R.string.home}").activate()
            ui.onNodeWithTag("open-player").activate()
            ui.onNodeWithTag("open-equalizer").activate()
            ui.onNodeWithTag("equalizer-page").assertExists()
            ui.waitUntil(15000) { EqualizerStatus.state.value != EqualizerState.Waiting }
            if (EqualizerStatus.state.value is EqualizerState.Ready) {
                val eq = ui.onNodeWithTag("eq-toggle")
                ui.onNodeWithTag("eq-preset-ROCK").activate()
                eq.activate()
                ui.waitUntil(15000) { (EqualizerStatus.state.value as? EqualizerState.Ready)?.active == true }
                eq.activate()
                ui.waitUntil(15000) { (EqualizerStatus.state.value as? EqualizerState.Ready)?.active == false }
            } else {
                ui.onNodeWithTag("eq-status").assertExists()
            }
            ui.onNodeWithTag("close-equalizer").activate()
            ui.onNodeWithTag("open-visualizer").activate()
            ui.onNodeWithTag("visualizer-page").assertExists()
            ui.waitUntil(15000) {
                playbackCapture.isActive && ui.onAllNodesWithTag("visualizer-status").fetchSemanticsNodes().isEmpty()
            }
            val waveform = ui.onNodeWithTag("visualizer-mode-WAVE")
            waveform.activate()
            ui.waitUntil(15000) { runCatching { waveform.assertIsSelected() }.isSuccess }
            ui.onNodeWithTag("close-visualizer").activate()
            ui.waitUntil(15000) { !playbackCapture.isActive }
            ui.onNodeWithTag("full-player").assertExists()
            ui.onNodeWithTag("player-layout-CLASSIC").assertExists()
            chooseVisualization("SPECTRUM")
            ui.waitUntil(15000) { playbackCapture.isActive }
            chooseVisualization("ORBIT")
            chooseVisualization("ATMOSPHERE")
            ui.onNodeWithTag("player-atmosphere").assertExists()
            chooseVisualization("PURE_SOUND")
            ui.waitUntil(15000) { ui.onAllNodesWithTag("visualizer-status").fetchSemanticsNodes().isEmpty() }
            openPlayerMenuItem("player-visualization-settings")
            for (mode in listOf("SPECTRUM", "MIRROR_SPECTRUM", "WAVE", "CIRCLE", "PARTICLES", "PULSE")) {
                val choice = ui.onNodeWithTag("visualizer-mode-$mode")
                choice.performScrollTo().activate()
                ui.waitUntil(15000) { runCatching { choice.assertIsSelected() }.isSuccess }
            }
            ui.onNodeWithTag("visualizer-color-style-GRADIENT").performScrollTo().activate()
            ui.onNodeWithTag("visualizer-bands-128").performScrollTo().activate()
            ui.onNodeWithTag("visualizer-mirror").performScrollTo().assertIsOff().activate()
            val fps60 = ui.onNodeWithTag("visualizer-fps-60")
            fps60.performScrollTo().activate()
            ui.waitUntil(15000) { runCatching { fps60.assertIsSelected() }.isSuccess }
            val savedVisualizer = runBlocking { context.libraryPreferences.data.first() }
            assertTrue(savedVisualizer[stringPreferencesKey("player_visualization")] == "PURE_SOUND")
            assertTrue(savedVisualizer[stringPreferencesKey("visualizer_frame_rate")] == "FPS_60")
            assertTrue(savedVisualizer[stringPreferencesKey("visualizer_mode")] == "PULSE")
            assertTrue(savedVisualizer[stringPreferencesKey("visualizer_color_style")] == "GRADIENT")
            assertTrue(savedVisualizer[intPreferencesKey("visualizer_bands")] == 128)
            assertTrue(savedVisualizer[booleanPreferencesKey("visualizer_mirror")] == true)
            ui.onNodeWithTag("close-player-visualization-settings").activate()
            instrumentation.runOnMainSync { remote.pause() }
            ui.waitUntil(15000) {
                !playbackCapture.isActive && ui.onAllNodesWithTag("visualizer-status").fetchSemanticsNodes().isNotEmpty()
            }
            instrumentation.runOnMainSync { remote.play() }
            ui.waitUntil(15000) { playbackCapture.isActive }
            chooseVisualization("CLASSIC")
            ui.waitUntil(15000) { !playbackCapture.isActive }
            openPlayerMenuItem("open-live-background")
            for (background in listOf("AURORA", "NEBULA", "LIQUID", "PULSE")) {
                ui.onNodeWithTag("background-mode-$background").performScrollTo().activate()
                ui.waitUntil(15000) { ui.onAllNodesWithTag("live-background-$background").fetchSemanticsNodes().isNotEmpty() }
            }
            ui.waitUntil(15000) { playbackCapture.isActive }
            ui.onNodeWithTag("background-palette-THEME").performScrollTo().activate()
            ui.onNodeWithTag("background-reactive").performScrollTo().assertIsOn().activate()
            ui.waitUntil(15000) { !playbackCapture.isActive }
            val savedBackground = runBlocking { context.libraryPreferences.data.first() }
            assertTrue(savedBackground[stringPreferencesKey("live_background_mode")] == "PULSE")
            assertTrue(savedBackground[stringPreferencesKey("live_background_palette")] == "THEME")
            ui.onNodeWithTag("close-live-background").activate()
            awaitController(remote, "Changing the background must keep the WAV playing") { it.isPlaying }
            chooseVisualization("SPECTRUM")
            ui.waitUntil(15000) { playbackCapture.isActive }
            ui.onNodeWithTag("live-background-PULSE").assertExists()
            chooseVisualization("CLASSIC")
            openPlayerMenuItem("open-live-background")
            ui.onNodeWithTag("background-reactive").performScrollTo().assertIsOff().activate()
            ui.onNodeWithTag("background-palette-ARTWORK").performScrollTo().activate()
            ui.onNodeWithTag("background-mode-STATIC").performScrollTo().activate()
            ui.onNodeWithTag("close-live-background").activate()
            ui.waitUntil(15000) { !playbackCapture.isActive }
            openPlayerMenuItem("open-player-presets")
            ui.onNodeWithTag("quick-preset-cosmos").performScrollTo().activate()
            ui.waitUntil(15000) { playbackCapture.isActive &&
                ui.onAllNodesWithTag("player-layout-ORBIT").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithTag("live-background-NEBULA").fetchSemanticsNodes().isNotEmpty() }
            awaitController(remote, "Applying Cosmos must keep the track playing") { it.isPlaying && it.mediaItemCount > 0 }
            openPlayerMenuItem("open-player-presets")
            ui.onNodeWithTag("quick-preset-void").performScrollTo().activate()
            ui.waitUntil(15000) { !playbackCapture.isActive &&
                ui.onAllNodesWithTag("player-layout-CLASSIC").fetchSemanticsNodes().isNotEmpty() }
            val like = ui.onNodeWithTag("player-favorite")
            like.activate()
            ui.waitUntil(15000) { runCatching { like.assertIsSelected() }.isSuccess }
            like.activate()
            val shuffle = ui.onNodeWithTag("player-shuffle")
            shuffle.activate()
            awaitController(remote, "Shuffle must change from the full player") { it.shuffleModeEnabled }
            shuffle.activate()
            val repeat = ui.onNodeWithTag("player-repeat")
            repeat.activate()
            awaitController(remote, "Repeat must change from the full player") { it.repeatMode == Player.REPEAT_MODE_ALL }
            repeat.activate()
            awaitController(remote, "Repeat one must follow repeat all") { it.repeatMode == Player.REPEAT_MODE_ONE }
            repeat.activate()
            awaitController(remote, "Repeat and shuffle must return to off") {
                it.repeatMode == Player.REPEAT_MODE_OFF && !it.shuffleModeEnabled
            }
            ui.onNodeWithTag("player-seek").performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
            awaitController(remote, "Seeking from the full player must advance the track") { it.currentPosition in 29_000..45_000 }
            openPlayerMenuItem("open-sleep-timer")
            ui.onNodeWithTag("start-sleep-timer").activate()
            ui.waitUntil(15000) {
                SleepTimerStatus.deadline.value != null &&
                    ui.onAllNodesWithTag("start-sleep-timer").fetchSemanticsNodes().isEmpty()
            }
            openPlayerMenuItem("open-sleep-timer")
            ui.onNodeWithTag("sleep-timer-active").assertExists()
            ui.onNodeWithTag("cancel-sleep-timer").activate()
            ui.waitUntil(15000) { SleepTimerStatus.deadline.value == null }
            openPlayerMenuItem("open-crossfade")
            val duration = ui.onNodeWithTag("crossfade-duration")
            duration.performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
            ui.onNodeWithTag("save-crossfade").activate()
            val model = ui.runOnIdle { ViewModelProvider(ui.activity)[MusicViewModel::class.java] }
            ui.waitUntil(15000) { model.crossfadeSeconds.value == 4 }
            openPlayerMenuItem("open-crossfade")
            duration.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
            ui.onNodeWithTag("save-crossfade").activate()
            ui.waitUntil(15000) { model.crossfadeSeconds.value == 0 }
            ui.onNodeWithTag("player-queue").activate()
            ui.onNodeWithTag("queue-page").assertExists()
            ui.onNodeWithTag("close-queue").activate()
            chooseVisualization("ORBIT")
            ui.waitUntil(15000) { playbackCapture.isActive }
            assertTrue(ui.runOnIdle { ui.activity.window.decorView.isHardwareAccelerated })
            openPlayerMenuItem("open-fx-quality")
            for (quality in listOf("ECONOMY", "MAXIMUM", "BALANCED")) {
                val option = ui.onNodeWithTag("fx-quality-$quality")
                option.performScrollTo().activate()
                ui.waitUntil(15000) { runCatching { option.assertIsSelected() }.isSuccess }
            }
            val savedQuality = runBlocking { context.libraryPreferences.data.first()[stringPreferencesKey("fx_quality")] }
            assertTrue(savedQuality == "BALANCED")
            ui.onNodeWithTag("close-fx-quality").activate()
            awaitController(remote, "Playback must continue through quality changes") { it.isPlaying }
            val power = context.getSystemService(PowerManager::class.java)
            fun shell(command: String) {
                val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            }
            try {
                shell("input keyevent KEYCODE_SLEEP")
                ui.waitUntil(15000) { !power.isInteractive && !playbackCapture.isActive }
                awaitController(remote, "Playback must continue with the display off") { it.isPlaying }
            } finally {
                shell("input keyevent KEYCODE_WAKEUP")
                ui.waitUntil(15000) { power.isInteractive }
                shell("wm dismiss-keyguard")
            }
            ui.waitUntil(15000) { power.isInteractive && playbackCapture.isActive }
            ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue("Backgrounding must stop PCM capture", !playbackCapture.isActive)
            var before = 0L
            instrumentation.runOnMainSync { before = remote.currentPosition }
            awaitController(remote, "Playback must advance while the Activity is stopped") {
                it.isPlaying && it.currentPosition > before + 500
            }
            model.setVisualizer {
                it.copy(playerMode = PlayerVisualization.CLASSIC,
                    frameRate = VisualizerFrameRate.FPS_30)
            }
            var originalCount = 0
            var originalIndex = 0
            instrumentation.runOnMainSync {
                originalCount = remote.mediaItemCount
                originalIndex = remote.currentMediaItemIndex
                remote.pause()
                remote.seekTo(4000)
            }
            ui.activityRule.scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[MusicViewModel::class.java]
                val id = tag.removePrefix("track:")
                model.enqueue(Track(id, "Second entry", "", "", "", null, WAV_DURATION_MS))
                model.move(originalCount, id, 0)
                model.remove(originalIndex + 1, id)
                model.shuffle()
                model.repeatMode()
            }
            awaitController(remote, "Queue edits and mode changes must reach the service") {
                it.mediaItemCount == originalCount && it.getMediaItemAt(0).mediaMetadata.title == "Second entry" &&
                    it.shuffleModeEnabled && it.repeatMode == Player.REPEAT_MODE_ALL
            }
            instrumentation.runOnMainSync { remote.play() }
            awaitController(remote, "Playback must restart for the sleep timer test") { it.isPlaying }
            lateinit var result: ListenableFuture<SessionResult>
            var timerStartPosition = 0L
            instrumentation.runOnMainSync {
                timerStartPosition = remote.currentPosition
                result = remote.sendCustomCommand(SleepTimerCommand.command, SleepTimerCommand.arguments(3))
            }
            assertTrue(result.get(15, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            awaitController(remote, "The service timer must pause audio with the Activity stopped") {
                !it.playWhenReady && SleepTimerStatus.deadline.value == null
            }
            instrumentation.runOnMainSync {
                assertTrue("The sleep timer must retain the playback position",
                    remote.currentPosition > timerStartPosition + 500)
            }
        } finally {
            instrumentation.runOnMainSync {
                if (future.isDone && !future.isCancelled) runCatching { future.get().stop() }
                MediaController.releaseFuture(future)
            }
            resolver.delete(uri, null, null)
        }
    }

    private fun openPlayerMenuItem(tag: String) {
        ui.onNodeWithTag("player-menu").activate()
        ui.onNodeWithTag(tag).performScrollTo().activate()
    }

    private fun chooseVisualization(mode: String) {
        openPlayerMenuItem("choose-player-visualization")
        ui.onNodeWithTag("select-player-layout-$mode").activate()
        ui.waitUntil(15000) { ui.onAllNodesWithTag("player-layout-$mode").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun SemanticsNodeInteraction.activate() = performSemanticsAction(SemanticsActions.OnClick) { it() }

    private fun awaitController(remote: MediaController, description: String, condition: (MediaController) -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + 15000
        var met = false
        do {
            instrumentation.runOnMainSync { met = condition(remote) }
            if (met) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        instrumentation.runOnMainSync {
            throw AssertionError("$description: state=${remote.playbackState}, position=${remote.currentPosition}, " +
                "duration=${remote.duration}, playing=${remote.isPlaying}, items=${remote.mediaItemCount}")
        }
    }

}

private const val WAV_DURATION_MS = 120000L

internal fun testWav(durationMs: Long = WAV_DURATION_MS, frequencyHz: Int = 440): ByteArray {
    val rate = 8000
    val bytes = (durationMs * rate * 2 / 1000).toInt()
    val tone = ShortArray(200) { sample ->
        (8000 * sin(2 * PI * frequencyHz * sample / rate)).toInt().toShort()
    }
    return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2)
        putShort(2); putShort(16); put("data".toByteArray()); putInt(bytes)
        repeat(bytes / 2) { putShort(tone[it % tone.size]) }
    }.array()
}
