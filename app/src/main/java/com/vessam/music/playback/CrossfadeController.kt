package com.vessam.music.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the MediaSession queue on the primary player. A private player previews only its next item. */
@OptIn(UnstableApi::class)
internal class CrossfadeController(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val createPreview: (Int) -> ExoPlayer
) : Player.Listener {
    private data class Transition(
        val from: Int,
        val to: Int,
        val preview: ExoPlayer,
        var scheduled: Boolean = false,
        var fadeMs: Long = 0,
        var volume: Float = 1f,
        var handingOver: Boolean = false,
        var handoffChecks: Int = 0
    )

    private var durationMs = 0L
    private var job: Job? = null
    private var transition: Transition? = null
    private var internalSeek = false
    private var skipped: Pair<Int, Int>? = null
    private val window = Timeline.Window()

    init { player.addListener(this) }

    fun setDuration(seconds: Int) {
        val duration = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS) * 1000L
        if (duration == durationMs) return
        durationMs = duration
        reset()
        startIfNeeded()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val current = transition
        val changedQueue = events.contains(Player.EVENT_TIMELINE_CHANGED) &&
            (current == null || nextItemChanged(current))
        if (changedQueue || events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                Player.EVENT_AUDIO_SESSION_ID, Player.EVENT_PLAYER_ERROR) ||
            !player.playWhenReady || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            reset()
        }
        startIfNeeded()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (internalSeek) return
        val current = transition ?: return
        if (current.handingOver && reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT &&
            newPosition.mediaItemIndex == current.to) return
        val reachedNext = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && current.scheduled &&
            current.preview.isPlaying && newPosition.mediaItemIndex == current.to
        if (!reachedNext) reset()
    }

    private fun nextItemChanged(current: Transition): Boolean {
        return current.to >= player.mediaItemCount ||
            player.getMediaItemAt(current.to) != current.preview.currentMediaItem ||
            (!current.handingOver && player.currentMediaItemIndex == current.from && player.nextMediaItemIndex != current.to)
    }

    private fun startIfNeeded() {
        if (job != null || durationMs == 0L || !canRun()) return
        val playbackJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while (durationMs > 0 && (canRun() || bridging())) {
                    delay(step())
                }
            } finally {
                // reset() clears ownership and releases before cancelling this job.
                if (job != null && job === coroutineContext[Job]) {
                    job = null
                    stopPreview()
                }
            }
        }
        job = playbackJob
        playbackJob.start()
    }

    private fun bridging(): Boolean {
        val current = transition ?: return false
        return current.scheduled && player.currentMediaItemIndex == current.to &&
            player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
    }

    private fun canRun() =
        player.isPlaying && player.repeatMode != Player.REPEAT_MODE_ONE &&
            player.playbackParameters.speed == 1f && player.audioSessionId != C.AUDIO_SESSION_ID_UNSET

    private fun step(): Long {
        val current = transition
        if (current?.handingOver == true) {
            if (player.isPlaying || ++current.handoffChecks > 40 || current.preview.playbackState != Player.STATE_READY) {
                stopPreview()
                return 200
            }
            return 25
        }

        if (current?.scheduled == true && player.currentMediaItemIndex == current.to && current.preview.isPlaying) {
            beginHandoff(current)
            return 25
        }

        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next == player.currentMediaItemIndex || !player.isCurrentMediaItemSeekable ||
            player.duration <= 0) {
            stopPreview()
            return 500
        }

        val remaining = player.duration - player.currentPosition
        val planned = minOf(durationMs, player.duration / 2)
        if (remaining > planned + 1500) return (remaining - planned - 1500).coerceIn(25, 1000)

        val indices = player.currentMediaItemIndex to next
        if (skipped == indices) return 500
        val active = current ?: prepare(next) ?: run {
            skipped = indices
            return 500
        }
        if (active.preview.playerError != null) {
            // Restore the original stream if a second decoder or output is unavailable.
            stopPreview()
            skipped = indices
            return 500
        }
        if (active.preview.playbackState != Player.STATE_READY || active.preview.duration <= 0) return 50

        if (!active.scheduled) {
            val overlap = overlapMillis(durationMs, player.duration, active.preview.duration)
            if (remaining > overlap) return (remaining - overlap).coerceIn(25, 200)
            if (remaining < 250) return 25
            active.volume = player.volume
            active.fadeMs = remaining
            active.scheduled = true
            active.preview.play()
        }
        if (!active.preview.isPlaying) return 25

        val progress = fadeProgress(active.preview.currentPosition, active.fadeMs)
        player.volume = active.volume * (1f - progress)
        active.preview.volume = active.volume * progress
        if (progress >= 1f) beginHandoff(active)
        return 25
    }

    private fun prepare(next: Int): Transition? {
        val item = player.getMediaItemAt(next)
        if (item.localConfiguration?.uri?.scheme !in listOf("content", "file")) return null
        if (player.currentTimeline.getWindow(next, window).isLive) return null
        try {
            val preview = createPreview(player.audioSessionId)
            val candidate = Transition(player.currentMediaItemIndex, next, preview)
            transition = candidate
            preview.volume = 0f
            preview.setMediaItem(item)
            preview.prepare()
            return candidate
        } catch (_: RuntimeException) {
            stopPreview()
            return null
        }
    }

    private fun beginHandoff(current: Transition) {
        if (current.handingOver) return
        current.handingOver = true
        player.volume = 0f
        current.preview.volume = current.volume
        internalSeek = true
        try {
            player.seekTo(current.to, current.preview.currentPosition)
        } finally {
            internalSeek = false
        }
    }

    private fun stopPreview() {
        val current = transition ?: return
        transition = null
        current.preview.volume = 0f
        if (current.scheduled) player.volume = current.volume
        current.preview.release()
    }

    private fun reset() {
        val running = job
        job = null
        skipped = null
        running?.cancel()
        stopPreview()
    }

    fun close() {
        player.removeListener(this)
        reset()
    }
}
