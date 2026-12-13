package com.vessam.music

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.playback.CrossfadeController
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

@OptIn(UnstableApi::class)
class CrossfadePlaybackTest {
    @Test fun crossfadePlaysTwoDecodersAndHandsOffAtTheAdvancedPosition() = runBlocking {
        withPlayer { primary, scope ->
            var outgoing: ExoPlayer? = null
            var handoffPosition = 0L
            primary.addListener(object : Player.Listener {
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK && newPosition.mediaItemIndex == 1) {
                        handoffPosition = newPosition.positionMs
                    }
                }
            })
            val fade = CrossfadeController(primary, scope) { sessionId ->
                createPlayer().apply { setAudioSessionId(sessionId); outgoing = this }
            }
            try {
                fade.setDuration(2)
                primary.prepare()
                primary.play()
                await(primary, "Both decoders must play audibly during the fade", { outgoing }) {
                    outgoing?.let {
                        primary.isPlaying && it.isPlaying && primary.volume in 0.05f..0.95f &&
                            it.volume > .05f && primary.volume + it.volume <= 1.001f
                    } == true
                }
                primary.pause()
                await(primary, "Pausing the primary must stop the preview and restore volume", { outgoing }) {
                    !primary.isPlaying && outgoing?.isPlaying == false && primary.volume == 1f
                }

                primary.seekTo(0, 1000)
                primary.play()
                await(primary, "The next item must retain the position already heard through the preview", { outgoing }) {
                    primary.currentMediaItemIndex == 1 && primary.isPlaying &&
                        handoffPosition in 900L..4500L && primary.volume == 1f &&
                        outgoing?.isPlaying == false
                }
            } finally { fade.close() }
        }
        Unit
    }

    @Test fun zeroCrossfadeKeepsTheNativeQueueTransition() = runBlocking {
        withPlayer { primary, scope ->
            var created = false
            var automatic = false
            var bufferedBetweenTracks = false
            var started = false
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (primary.currentMediaItemIndex == 1) automatic = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY && primary.currentMediaItemIndex == 0) started = true
                    if (state == Player.STATE_BUFFERING && started) bufferedBetweenTracks = true
                }
            }
            val fade = CrossfadeController(primary, scope) {
                created = true
                createPlayer()
            }
            primary.addListener(listener)
            try {
                fade.setDuration(0)
                primary.prepare()
                primary.play()
                await(primary, "Media3 must advance through the native queue") {
                    primary.currentMediaItemIndex == 1 && primary.isPlaying
                }
                assertTrue(automatic)
                assertFalse(created)
                assertFalse(bufferedBetweenTracks)
            } finally {
                primary.removeListener(listener)
                fade.close()
            }
        }
        Unit
    }

    private fun createPlayer(): ExoPlayer =
        ExoPlayer.Builder(InstrumentationRegistry.getInstrumentation().targetContext)
            .setAudioAttributes(AudioAttributes.DEFAULT, false)
            .build()

    private suspend fun withPlayer(test: suspend (ExoPlayer, CoroutineScope) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val files = listOf(440, 880).map { frequency ->
            File.createTempFile("transition-", ".wav", context.cacheDir).apply {
                writeBytes(testWav(durationMs = 6000L, frequencyHz = frequency))
            }
        }
        try {
            withContext(Dispatchers.Main) {
                val primary = createPlayer()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                try {
                    primary.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) })
                    test(primary, scope)
                } finally {
                    scope.cancel()
                    primary.release()
                }
            }
        } finally { files.forEach { it.delete() } }
    }

    private suspend fun await(
        primary: ExoPlayer,
        description: String,
        preview: () -> ExoPlayer? = { null },
        condition: () -> Boolean
    ) {
        try {
            withTimeout(40000) {
                while (!condition()) {
                    primary.playerError?.let { throw AssertionError(description, it) }
                    preview()?.playerError?.let { throw AssertionError(description, it) }
                    delay(25)
                }
            }
        } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("$description. Primary: ${describe(primary)}. Preview: ${preview()?.let(::describe)}", error)
        }
    }

    private fun describe(player: ExoPlayer): String =
        "state=${player.playbackState}, item=${player.currentMediaItemIndex}, " +
            "position=${player.currentPosition}/${player.duration}, session=${player.audioSessionId}, volume=${player.volume}"
}
