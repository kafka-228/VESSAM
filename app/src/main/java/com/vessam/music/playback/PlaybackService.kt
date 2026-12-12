package com.vessam.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.util.Log
import com.vessam.music.library.LibraryDatabase
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
    private var periodicSave: Job? = null
    private val starts = PlaybackStarts()
    private val listener = object : Player.Listener {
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
            if (player.mediaItemCount == 0 && events.contains(Player.EVENT_TIMELINE_CHANGED)) bookmark.clear()
            else if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) bookmark.save(player)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        bookmark = PlaybackBookmark(this)
        player.addListener(listener)
        scope.launch { bookmark.restore(player) }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf { controllerInfo.packageName == packageName || controllerInfo.isTrusted }

    override fun onDestroy() {
        scope.cancel()
        bookmark.save(session.player)
        session.player.removeListener(listener)
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
