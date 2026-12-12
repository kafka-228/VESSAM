package com.vessam.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import com.vessam.music.library.Track
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.vessam.music.playback.PlaybackService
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
            ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag(tag).performClick()
            ui.waitUntil(15000) {
                var started = false
                instrumentation.runOnMainSync { started = remote.isPlaying && remote.duration >= 19000 }
                started
            }
            ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            var before = 0L
            instrumentation.runOnMainSync { before = remote.currentPosition }
            SystemClock.sleep(1200)
            instrumentation.runOnMainSync {
                assertTrue(remote.isPlaying && remote.currentPosition > before + 500)
                remote.pause()
                remote.seekTo(4000)
            }
            ui.activityRule.scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[MusicViewModel::class.java]
                val id = tag.removePrefix("track:")
                model.enqueue(Track(id, "Second entry", "", "", "", null, 20000))
                model.move(1, id, 0)
                model.remove(1, id)
                model.shuffle()
                model.repeatMode()
            }
            val deadline = SystemClock.elapsedRealtime() + 10000
            var updated = false
            while (!updated && SystemClock.elapsedRealtime() < deadline) {
                instrumentation.runOnMainSync {
                    updated = remote.mediaItemCount == 1 &&
                        remote.getMediaItemAt(0).mediaMetadata.title == "Second entry" &&
                        remote.shuffleModeEnabled && remote.repeatMode == Player.REPEAT_MODE_ALL
                }
                if (!updated) SystemClock.sleep(50)
            }
            assertTrue("Queue edits and mode changes must reach the service", updated)
        } finally {
            instrumentation.runOnMainSync {
                if (future.isDone && !future.isCancelled) runCatching { future.get().stop() }
                MediaController.releaseFuture(future)
            }
            resolver.delete(uri, null, null)
        }
    }

}

internal fun testWav(): ByteArray {
    val rate = 8000
    val bytes = 20 * rate * 2
    return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2)
        putShort(2); putShort(16); put("data".toByteArray()); putInt(bytes)
    }.array()
}
