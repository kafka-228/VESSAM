package com.vessam.music

import android.content.Context
import androidx.core.net.toUri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.vessam.music.equalizer.EqualizerPreferences
import com.vessam.music.equalizer.EqualizerPreset
import com.vessam.music.equalizer.EqualizerSettings
import com.vessam.music.equalizer.FactoryPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import com.vessam.music.appearance.Appearance
import com.vessam.music.appearance.AppearanceFile
import com.vessam.music.appearance.AppearancePreferences
import com.vessam.music.appearance.PlayerStyle
import com.vessam.music.appearance.SavedAppearance
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.library.LibraryDatabase
import com.vessam.music.library.ListeningPlay
import com.vessam.music.library.ListeningSegment
import com.vessam.music.library.StatisticsPeriod
import java.time.ZonedDateTime
import com.vessam.music.library.Track
import com.vessam.music.playback.PlaybackBookmark
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class CollectionsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun upgradePreservesFavoritesAndPlaylistEditsSurviveReopen() = runBlocking {
        val name = "migration-${System.nanoTime()}.db"
        val track = Track("content://media/external_primary/audio/media/18", "A", "", "", "", null, 0)
        val other = track.copy(uri = track.uri + "5", title = "B")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use {
            it.execSQL("CREATE TABLE favorites (uri TEXT NOT NULL PRIMARY KEY)")
            it.execSQL("INSERT INTO favorites (uri) VALUES (?)", arrayOf(track.uri))
            it.version = 1
        }
        try {
            val db = Room.databaseBuilder(context, LibraryDatabase::class.java, name).build()
            val id = try {
                assertEquals(listOf(track.uri), db.favorites().observe().first())
                val lists = db.playlists()
                val id = lists.create(" Live ", track)
                lists.add(id, track)
                lists.add(id, other)
                assertEquals(listOf(track.uri, other.uri), lists.entries(id).first().map { it.uri })
                db.listeningHistory().record(track.uri, 200)
                db.listeningHistory().record(track.uri, 150)
                lists.rename(id, "Live set")
                lists.remove(lists.entries(id).first().last().id)
                id
            } finally { db.close() }
            val reopened = Room.databaseBuilder(context, LibraryDatabase::class.java, name).build()
            try {
                val lists = reopened.playlists()
                val history = reopened.listeningHistory().observe().first().single()
                assertEquals(2L, history.plays)
                assertEquals(200L, history.lastPlayedAt)
                assertEquals("Live set", lists.observe().first().single().name)
                assertEquals(track.uri, lists.entries(id).first().single().uri)
                lists.delete(id)
                assertTrue(lists.entries(id).first().isEmpty())
                assertEquals(listOf(track.uri), reopened.favorites().observe().first())
            } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
        Unit
    }

    @Test fun statisticsClipSegmentsAtMidnightAndResetOnlyListeningData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.listeningStatistics()
            val now = ZonedDateTime.parse("2026-12-13T12:00:00+03:00[Europe/Moscow]")
            val midnight = now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()
            val play = ListeningPlay("play-1", "test:track", "Song", "Artist", "Album", midnight - 2000)
            val segment = ListeningSegment(play.id, "span-1", midnight - 2000, midnight + 1000)
            dao.record(play, segment)
            dao.record(play, segment.copy(endMs = midnight + 3000))
            val today = dao.summary(StatisticsPeriod.DAY, now, 10)
            assertEquals(3000L, today.activity.first())
            assertEquals(3000L, today.total.timeMs)
            assertEquals(0L, today.total.plays)
            val all = dao.summary(StatisticsPeriod.ALL, now, 10)
            assertEquals(5000L, all.total.timeMs)
            assertEquals(1L, all.total.plays)
            assertEquals(listOf(play), all.history)
            assertEquals("Artist", all.artists.single().label)
            assertEquals("Album", all.albums.single().label)
            assertEquals(1L, db.listeningHistory().observe().first().single().plays)

            db.favorites().toggle(play.uri)
            val playlist = db.playlists().create("Kept", Track(play.uri, play.title, play.artist, play.album, "", null, 0))
            dao.reset()
            assertTrue(db.listeningHistory().observe().first().isEmpty())
            assertEquals(0L, dao.summary(StatisticsPeriod.ALL, now, 10).total.timeMs)
            assertTrue(dao.summary(StatisticsPeriod.ALL, now, 10).history.isEmpty())
            assertEquals(listOf(play.uri), db.favorites().observe().first())
            assertEquals(play.uri, db.playlists().entries(playlist).first().single().uri)
        } finally { db.close() }
        Unit
    }

    @Test fun equalizerPresetAndEnabledStateSurviveReopen() = runBlocking {
        val file = File(context.cacheDir, "eq-${System.nanoTime()}.preferences_pb")
        val curve = FactoryPreset.JAZZ.curve
        val expected = EqualizerSettings(true, curve, listOf(EqualizerPreset("Late night", curve)))
        val writeJob = Job()
        val readJob = Job()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + writeJob)) { file }
            EqualizerPreferences(store).update { expected }
            writeJob.cancelAndJoin()
            val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + readJob)) { file }
            assertEquals(expected, EqualizerPreferences(reopened).settings.first())
        } finally {
            writeJob.cancelAndJoin()
            readJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test fun themeFileAndNamedAppearanceSurviveReopen() = runBlocking {
        val style = Appearance(accent = 0xAABBCC, background = 0xEEEDEF, glow = .3f,
            blur = 0, corner = 24, panelOpacity = .65f, motion = .45f,
            playerStyle = PlayerStyle.COMPACT, artworkColors = false)
        val fileText = AppearanceFile.encode(style)
        assertEquals(style, AppearanceFile.decode(fileText))
        assertNull(AppearanceFile.decode(fileText.replace("vessamTheme", "unknownVersion")))
        assertNull(AppearanceFile.decode(fileText.replace(Regex("\"glow\": [^,]+"), "\"glow\": \"NaN\"")))
        val file = File(context.cacheDir, "theme-${System.nanoTime()}.preferences_pb")
        val writeJob = Job()
        val readJob = Job()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + writeJob)) { file }
            AppearancePreferences(store).update { it.copy(active = style, saved = listOf(SavedAppearance("Night", style))) }
            writeJob.cancelAndJoin()
            val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + readJob)) { file }
            val restored = AppearancePreferences(reopened).themes.first()
            assertEquals(style, restored.active)
            assertEquals(listOf(SavedAppearance("Night", style)), restored.saved)
        } finally {
            writeJob.cancelAndJoin()
            readJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test fun restoreReturnsToLastPositionPausedAndSkipsMissingFiles() = runBlocking {
        val file = File.createTempFile("bookmark", ".wav", context.cacheDir)
        file.writeBytes(testWav())
        val uri = file.toUri()
        val store = PlaybackBookmark(context, context.getSharedPreferences("bookmark-test", Context.MODE_PRIVATE))
        try {
            withContext(Dispatchers.Main) {
                val first = ExoPlayer.Builder(context).build()
                try {
                    val item = MediaItem.Builder().setMediaId(uri.toString()).setUri(uri)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle("Bookmark").build()).build()
                    first.setMediaItem(item, 4250L)
                    first.repeatMode = Player.REPEAT_MODE_ONE
                    first.shuffleModeEnabled = true
                    store.save(first)
                } finally { first.release() }
                val reopened = ExoPlayer.Builder(context).build()
                try {
                    store.restore(reopened)
                    assertEquals(uri.toString(), reopened.currentMediaItem?.mediaId)
                    assertEquals(4250L, reopened.currentPosition)
                    assertFalse(reopened.playWhenReady)
                    assertTrue(reopened.shuffleModeEnabled)
                    assertEquals(Player.REPEAT_MODE_ONE, reopened.repeatMode)
                    reopened.clearMediaItems()
                    check(file.delete())
                    store.restore(reopened)
                    assertEquals(0, reopened.mediaItemCount)
                } finally { reopened.release() }
            }
        } finally { store.clear(); file.delete() }
        Unit
    }
}
