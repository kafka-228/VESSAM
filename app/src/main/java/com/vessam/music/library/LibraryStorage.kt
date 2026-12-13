package com.vessam.music.library

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import com.vessam.music.playback.ListeningRecorder

val Context.libraryPreferences by preferencesDataStore("library")

@Entity(tableName = "favorites")
data class Favorite(@PrimaryKey val uri: String)

@Dao
abstract class Favorites {
    @Query("SELECT uri FROM favorites")
    abstract fun observe(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(value: Favorite): Long

    @Query("DELETE FROM favorites WHERE uri = :uri")
    abstract suspend fun remove(uri: String)

    @Transaction
    open suspend fun toggle(uri: String) {
        if (insert(Favorite(uri)) == -1L) remove(uri)
    }
}

@Database(entities = [Favorite::class, Playlist::class, PlaylistEntry::class, ListeningHistory::class,
    ListeningPlay::class, ListeningSegment::class], version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)])
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun favorites(): Favorites
    abstract fun playlists(): Playlists

    abstract fun listeningHistory(): ListeningHistoryDao
    abstract fun listeningStatistics(): ListeningStatisticsDao

    internal val listeningRecorder by lazy { ListeningRecorder(listeningStatistics()) }

    companion object {
        private var instance: LibraryDatabase? = null

        @Synchronized
        fun get(context: Context): LibraryDatabase = instance ?: Room.databaseBuilder(
            context.applicationContext, LibraryDatabase::class.java, "library.db"
        ).build().also { instance = it }
    }
}
