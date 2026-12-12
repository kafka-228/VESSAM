package com.vessam.music.library

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(
    tableName = "playlist_entries",
    foreignKeys = [ForeignKey(entity = Playlist::class, parentColumns = ["id"], childColumns = ["playlistId"],
        onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["playlistId", "uri"], unique = true)]
)
data class PlaylistEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val uri: String,
    val title: String
)

@Dao
abstract class Playlists {
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE, id")
    abstract fun observe(): Flow<List<Playlist>>

    @Query("SELECT * FROM playlist_entries WHERE playlistId = :id ORDER BY id")
    abstract fun entries(id: Long): Flow<List<PlaylistEntry>>

    @Insert
    protected abstract suspend fun insert(playlist: Playlist): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM playlist_entries WHERE id = :entryId")
    abstract suspend fun remove(entryId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(entry: PlaylistEntry)

    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE id = :id)")
    protected abstract suspend fun exists(id: Long): Boolean

    @Transaction
    open suspend fun add(id: Long, track: Track) {
        if (exists(id)) insert(PlaylistEntry(playlistId = id, uri = track.uri, title = track.title))
    }

    @Transaction
    open suspend fun create(name: String, track: Track? = null): Long {
        require(name.isNotBlank())
        val id = insert(Playlist(name = name.trim()))
        if (track != null) insert(PlaylistEntry(playlistId = id, uri = track.uri, title = track.title))
        return id
    }
}
