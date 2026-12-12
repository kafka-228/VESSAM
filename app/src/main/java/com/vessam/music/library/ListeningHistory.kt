package com.vessam.music.library

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Transaction
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "listening_history")
data class ListeningHistory(@PrimaryKey val uri: String, val lastPlayedAt: Long, val plays: Long)

@Dao
abstract class ListeningHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(entry: ListeningHistory): Long

    @Query("UPDATE listening_history SET lastPlayedAt = MAX(lastPlayedAt, :time), plays = plays + 1 WHERE uri = :uri")
    protected abstract suspend fun increment(uri: String, time: Long)

    @Transaction
    open suspend fun record(uri: String, time: Long) {
        if (insert(ListeningHistory(uri, time, 1L)) == -1L) increment(uri, time)
    }

    @Query("SELECT * FROM listening_history")
    abstract fun observe(): Flow<List<ListeningHistory>>
}
