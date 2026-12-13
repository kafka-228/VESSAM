package com.vessam.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.database.sqlite.SQLiteException
import android.util.Log
import com.vessam.music.library.LibraryDatabase
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.vessam.music.equalizer.EqualizerPreferences
import com.vessam.music.equalizer.PcmHeadroom
import com.vessam.music.equalizer.SessionEqualizer
import com.vessam.music.visualizer.playbackCapture
import com.vessam.music.library.libraryPreferences
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vessam.music.MainActivity

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var bookmark: PlaybackBookmark
    private lateinit var sleepTimer: SleepTimer
    private lateinit var crossfade: CrossfadeController
    private var periodicSave: Job? = null
    private val starts = PlaybackStarts()
    private val headroom = PcmHeadroom(playbackCapture)
    private val equalizer = SessionEqualizer(headroom)
    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            equalizer.attach(audioSessionId)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val started = starts.update(player.currentMediaItem?.mediaId, player.isPlaying,
                events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
            if (started != null) {
                val time = System.currentTimeMillis()
                scope.launch {
                    try {
                        LibraryDatabase.get(this@PlaybackService).listeningHistory().record(started, time)
                    } catch (error: SQLiteException) {
                        Log.w("PlaybackService", "Could not record listening history", error)
                    }
                }
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                periodicSave?.cancel()
                if (player.isPlaying) periodicSave = scope.launch {
                    while (true) {
                        delay(5000)
                        bookmark.save(player)
                    }
                }
            }
            if (player.mediaItemCount == 0 && events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                sleepTimer.cancel()
                bookmark.clear()
            }
            else if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) bookmark.save(player)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = createPlayer(headroom, handleAudioFocus = true)
        crossfade = CrossfadeController(player, scope) { sessionId ->
            createPlayer(PcmHeadroom(sharedGain = { headroom.gain }), handleAudioFocus = false).apply {
                setAudioSessionId(sessionId)
            }
        }
        scope.launch {
            libraryPreferences.data.map { it[crossfadeSecondsKey] ?: 0 }
                .distinctUntilChanged().collect(crossfade::setDuration)
        }
        bookmark = PlaybackBookmark(this)
        sleepTimer = SleepTimer(scope, SystemClock::elapsedRealtime, SleepTimerStatus::publish, player::pause)
        player.addListener(listener)
        equalizer.attach(player.audioSessionId)
        scope.launch { EqualizerPreferences(libraryPreferences).settings.collect(equalizer::update) }
        scope.launch { bookmark.restore(player) }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setCallback(sessionCallback).setSessionActivity(open).build()
    }

    private fun createPlayer(preamp: PcmHeadroom, handleAudioFocus: Boolean): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(preamp))
                    .build()
        }
        return ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(AudioAttributes.DEFAULT, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    private fun isAppController(controller: MediaSession.ControllerInfo) =
        controller.uid == applicationInfo.uid && controller.packageName == packageName

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!isAppController(controller)) return super.onConnect(session, controller)
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SleepTimerCommand.command).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands).build()
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo,
                                     customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand != SleepTimerCommand.command) return super.onCustomCommand(session, controller, customCommand, args)
            val seconds = SleepTimerCommand.seconds(args)
            val result = when {
                !isAppController(controller) -> SessionResult.RESULT_ERROR_PERMISSION_DENIED
                seconds !in 0..MAX_SLEEP_SECONDS -> SessionResult.RESULT_ERROR_BAD_VALUE
                seconds == 0 -> {
                    sleepTimer.cancel()
                    SessionResult.RESULT_SUCCESS
                }
                session.player.mediaItemCount == 0 -> SessionResult.RESULT_ERROR_INVALID_STATE
                else -> {
                    sleepTimer.schedule(seconds)
                    SessionResult.RESULT_SUCCESS
                }
            }
            return Futures.immediateFuture(SessionResult(result))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf { controllerInfo.packageName == packageName || controllerInfo.isTrusted }

    override fun onDestroy() {
        sleepTimer.cancel()
        crossfade.close()
        scope.cancel()
        bookmark.save(session.player)
        session.player.removeListener(listener)
        equalizer.close()
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
