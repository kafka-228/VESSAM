package com.vessam.music.playback

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The service checkpoints only the active track, independently of any Activity. */
internal class PlaybackBookmark(
    private val context: Context,
    private val preferences: SharedPreferences = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
) {

    suspend fun restore(player: Player) {
        val item = withContext(Dispatchers.IO) {
            val uri = preferences.getString("uri", null)?.toUri() ?: return@withContext null
            val readable = try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (_: java.io.IOException) { false } catch (_: SecurityException) { false }
            if (!readable) return@withContext null
            val metadata = MediaMetadata.Builder()
                .setTitle(preferences.getString("title", null))
                .setArtist(preferences.getString("artist", null))
                .setAlbumTitle(preferences.getString("album", null))
                .setArtworkUri(preferences.getString("artwork", null)?.toUri()).build()
            MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(metadata).build()
        }
        if (player.mediaItemCount != 0 || item == null) return
        player.repeatMode = preferences.getInt("repeat", Player.REPEAT_MODE_OFF)
        player.shuffleModeEnabled = preferences.getBoolean("shuffle", false)
        player.setMediaItem(item, preferences.getLong("position", 0).coerceAtLeast(0))
        player.prepare()
    }

    fun save(player: Player) {
        val item = player.currentMediaItem ?: return
        val metadata = item.mediaMetadata
        preferences.edit {
            putString("uri", item.mediaId)
            putString("title", metadata.title?.toString())
            putString("artist", metadata.artist?.toString())
            putString("album", metadata.albumTitle?.toString())
            putString("artwork", metadata.artworkUri?.toString())
            putLong("position", if (player.playbackState == Player.STATE_ENDED) 0 else player.currentPosition.coerceAtLeast(0))
            putInt("repeat", player.repeatMode)
            putBoolean("shuffle", player.shuffleModeEnabled)
        }
    }

    fun clear() { preferences.edit { clear() } }
}
