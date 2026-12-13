package com.vessam.music.playback

import android.database.sqlite.SQLiteException
import android.os.SystemClock
import android.util.Log
import com.vessam.music.library.ListeningPlay
import com.vessam.music.library.ListeningSegment
import com.vessam.music.library.ListeningStatisticsDao
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class PlayedTrack(val uri: String, val title: String, val artist: String, val album: String)

// The service and statistics screen use the same recorder on the main thread.
internal class ListeningRecorder(private val dao: ListeningStatisticsDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Mutex()
    private var generation = 0L
    private val timeline = ListeningTimeline({ UUID.randomUUID().toString() }) { play, segment ->
        val recordedGeneration = generation
        scope.launch {
            writes.withLock {
                if (recordedGeneration != generation) return@withLock
                try {
                    dao.record(play, segment)
                } catch (error: SQLiteException) {
                    Log.w("ListeningRecorder", "Could not save listening activity", error)
                }
            }
        }
    }

    fun update(track: PlayedTrack?, playing: Boolean, transition: Boolean = false) =
        timeline.update(track, playing, transition, System.currentTimeMillis(), SystemClock.elapsedRealtime())

    fun checkpoint() = timeline.checkpoint(SystemClock.elapsedRealtime())

    suspend fun reset(): Boolean = withContext(NonCancellable) {
        writes.withLock {
            try {
                dao.reset()
                generation++
                timeline.reset(System.currentTimeMillis(), SystemClock.elapsedRealtime())
                true
            } catch (error: SQLiteException) {
                Log.w("ListeningRecorder", "Could not reset listening activity", error)
                false
            }
        }
    }
}

internal class ListeningTimeline(
    private val id: () -> String,
    private val write: (ListeningPlay, ListeningSegment?) -> Unit
) {
    private data class Active(val id: String, val wall: Long, val elapsed: Long)

    private var play: ListeningPlay? = null
    private var active: Active? = null

    fun update(track: PlayedTrack?, playing: Boolean, transition: Boolean, wall: Long, elapsed: Long) {
        val changed = transition || track?.uri != play?.uri
        if (changed || !playing || track == null) {
            checkpoint(elapsed)
            active = null
        }
        if (changed) play = null
        if (!playing || track == null || active != null) return

        if (play == null) {
            play = ListeningPlay(id(), track.uri, track.title, track.artist, track.album, wall)
                .also { write(it, null) }
        }
        active = Active(id(), wall, elapsed)
    }

    fun checkpoint(elapsed: Long) {
        val current = play ?: return
        val slice = active ?: return
        val duration = elapsed - slice.elapsed
        if (duration > 0) write(current, ListeningSegment(current.id, slice.id, slice.wall, slice.wall + duration))
    }

    fun reset(wall: Long, elapsed: Long) {
        play = if (active == null) null else play?.copy(id = id(), startedAt = wall)
        active = if (play == null) null else Active(id(), wall, elapsed)
    }
}
