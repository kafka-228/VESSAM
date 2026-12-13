package com.vessam.music.library

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

@Entity(tableName = "listening_plays", indices = [Index("startedAt")])
data class ListeningPlay(
    @PrimaryKey val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val startedAt: Long
)

@Entity(
    tableName = "listening_segments",
    foreignKeys = [ForeignKey(entity = ListeningPlay::class, parentColumns = ["id"],
        childColumns = ["playId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("playId"), Index("endMs")]
)
data class ListeningSegment(val playId: String, @PrimaryKey val startId: String, val startMs: Long, val endMs: Long)

data class ListeningTotal(val timeMs: Long, val plays: Long)
data class ListeningRank(val label: String, val subtitle: String, val plays: Long)
internal data class ListeningBin(val start: Long, val end: Long)
internal enum class StatisticsPeriod { DAY, WEEK, MONTH, YEAR, ALL }
internal data class StatisticsSummary(
    val total: ListeningTotal,
    val bins: List<ListeningBin>,
    val activity: List<Long>,
    val tracks: List<ListeningRank>,
    val artists: List<ListeningRank>,
    val albums: List<ListeningRank>,
    val history: List<ListeningPlay>
)

@Dao
abstract class ListeningStatisticsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertPlay(play: ListeningPlay): Long

    @Upsert
    protected abstract suspend fun upsertSegment(segment: ListeningSegment)

    @Query("""
        INSERT OR IGNORE INTO listening_history (uri, lastPlayedAt, plays)
        VALUES (:uri, :startedAt, 0)
    """)
    protected abstract suspend fun ensureHomeEntry(uri: String, startedAt: Long)

    @Query("UPDATE listening_history SET lastPlayedAt = MAX(lastPlayedAt, :startedAt), plays = plays + 1 WHERE uri = :uri")
    protected abstract suspend fun updateHomeEntry(uri: String, startedAt: Long)

    @Transaction
    open suspend fun record(play: ListeningPlay?, segment: ListeningSegment?) {
        if (play != null && insertPlay(play) != -1L) {
            ensureHomeEntry(play.uri, play.startedAt)
            updateHomeEntry(play.uri, play.startedAt)
        }
        if (segment != null) upsertSegment(segment)
    }

    @Query("DELETE FROM listening_plays")
    protected abstract suspend fun clearPlays()

    @Query("DELETE FROM listening_history")
    protected abstract suspend fun clearHomeHistory()

    @Transaction
    open suspend fun reset() {
        clearPlays()
        clearHomeHistory()
    }

    @Query("SELECT MIN(startedAt) FROM listening_plays")
    protected abstract suspend fun oldest(): Long?

    @Query("SELECT COUNT(*) FROM listening_plays WHERE startedAt >= :start AND startedAt < :end")
    protected abstract suspend fun playCount(start: Long, end: Long): Long

    @Query("""
        SELECT MAX(title) AS label, MAX(artist) AS subtitle, COUNT(*) AS plays
        FROM listening_plays WHERE startedAt >= :start AND startedAt < :end
        GROUP BY uri ORDER BY plays DESC, label COLLATE NOCASE, uri LIMIT 5
    """)
    protected abstract suspend fun topTracks(start: Long, end: Long): List<ListeningRank>

    @Query("""
        SELECT MAX(artist) AS label, '' AS subtitle, COUNT(*) AS plays
        FROM listening_plays WHERE startedAt >= :start AND startedAt < :end AND artist != ''
        GROUP BY artist COLLATE NOCASE ORDER BY plays DESC, label COLLATE NOCASE LIMIT 5
    """)
    protected abstract suspend fun topArtists(start: Long, end: Long): List<ListeningRank>

    @Query("""
        SELECT MAX(album) AS label, MAX(artist) AS subtitle, COUNT(*) AS plays
        FROM listening_plays WHERE startedAt >= :start AND startedAt < :end AND album != ''
        GROUP BY album COLLATE NOCASE, artist COLLATE NOCASE ORDER BY plays DESC, label COLLATE NOCASE, subtitle COLLATE NOCASE LIMIT 5
    """)
    protected abstract suspend fun topAlbums(start: Long, end: Long): List<ListeningRank>

    @Query("""
        SELECT * FROM listening_plays WHERE startedAt >= :start AND startedAt < :end
        ORDER BY startedAt DESC, id DESC LIMIT :limit
    """)
    abstract suspend fun history(start: Long, end: Long, limit: Int): List<ListeningPlay>

    @RawQuery
    protected abstract suspend fun durations(query: SupportSQLiteQuery): List<Long>

    @Transaction
    internal open suspend fun summary(period: StatisticsPeriod, now: ZonedDateTime, limit: Int): StatisticsSummary {
        val bins = statisticsBins(period, now, if (period == StatisticsPeriod.ALL) oldest() else null)
        val start = if (period == StatisticsPeriod.ALL) Long.MIN_VALUE else bins.first().start
        val end = bins.last().end
        val args = bins.flatMap { listOf(it.end, it.start, it.start, it.end) }.toTypedArray()
        val queries = bins.indices.joinToString(" UNION ALL ") { index ->
            "SELECT $index AS bin, COALESCE(SUM(MIN(endMs, ?) - MAX(startMs, ?)), 0) AS duration " +
                "FROM listening_segments WHERE endMs > ? AND startMs < ?"
        }
        val activity = durations(SimpleSQLiteQuery("SELECT duration FROM ($queries) ORDER BY bin", args))
        return StatisticsSummary(ListeningTotal(activity.sum(), playCount(start, end)), bins, activity,
            topTracks(start, end), topArtists(start, end), topAlbums(start, end), history(start, end, limit))
    }
}

internal fun statisticsBins(period: StatisticsPeriod, now: ZonedDateTime, oldest: Long? = null): List<ListeningBin> {
    val day = now.toLocalDate()
    val zone: ZoneId = now.zone
    val currentYear = day.withDayOfYear(1)
    val today = day.atStartOfDay(zone)
    val boundaries = when (period) {
        StatisticsPeriod.DAY -> {
            val end = day.plusDays(1).atStartOfDay(zone)
            generateSequence(today) { it.plusHours(1).takeIf { next -> next.isBefore(end) } }.toList() + end
        }
        StatisticsPeriod.WEEK -> {
            val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            (0L..7L).map { monday.plusDays(it).atStartOfDay(zone) }
        }
        StatisticsPeriod.MONTH -> (0..day.lengthOfMonth()).map {
            day.withDayOfMonth(1).plusDays(it.toLong()).atStartOfDay(zone)
        }
        StatisticsPeriod.YEAR -> (0L..12L).map { currentYear.plusMonths(it).atStartOfDay(zone) }
        StatisticsPeriod.ALL -> {
            val first = oldest?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().withDayOfYear(1) }
                ?.coerceAtMost(currentYear) ?: currentYear
            val recent = first.coerceAtLeast(currentYear.minusYears(10))
            val years = generateSequence(recent) { it.plusYears(1).takeIf { year -> year <= currentYear.plusYears(1) } }.toList()
            (if (first < recent) listOf(first) + years else years).map { it.atStartOfDay(zone) }
        }
    }
    return boundaries.zipWithNext { start, end -> ListeningBin(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli()) }
}
