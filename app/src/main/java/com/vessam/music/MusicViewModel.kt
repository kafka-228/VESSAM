package com.vessam.music

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import com.vessam.music.library.*
import com.vessam.music.lyrics.LocalLyrics
import com.vessam.music.appearance.Appearance
import com.vessam.music.appearance.AppearanceCollection
import com.vessam.music.appearance.AppearanceFile
import com.vessam.music.appearance.AppearancePreferences
import com.vessam.music.appearance.MAX_SAVED_THEMES
import com.vessam.music.appearance.SavedAppearance
import com.vessam.music.appearance.THEME_FILE_LIMIT
import java.io.IOException
import com.vessam.music.equalizer.EqualizerPreferences
import com.vessam.music.equalizer.EqualizerPreset
import com.vessam.music.equalizer.EqualizerSettings
import com.vessam.music.equalizer.EqualizerStatus
import com.vessam.music.equalizer.bandLevels
import com.vessam.music.playback.PlaybackService
import com.vessam.music.playback.SleepTimerCommand
import com.vessam.music.playback.SleepTimerStatus
import com.vessam.music.playback.MAX_CROSSFADE_SECONDS
import com.vessam.music.playback.crossfadeSecondsKey
import com.vessam.music.effects.FxQuality
import com.vessam.music.effects.LiveBackgroundPreferences
import com.vessam.music.effects.LiveBackgroundSettings
import com.vessam.music.effects.PlayerLook
import com.vessam.music.effects.PlayerPresentation
import com.vessam.music.effects.PlayerPreset
import com.vessam.music.effects.PlayerPresetFile
import com.vessam.music.effects.PlayerPresetPreferences
import com.vessam.music.effects.PLAYER_PRESET_FILE_LIMIT
import com.vessam.music.visualizer.VisualizerPreferences
import com.vessam.music.visualizer.VisualizerSettings
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Catalog(val tracks: List<Track> = emptyList(), val loading: Boolean = true, val failed: Boolean = false,
                   val groups: Map<String, List<Track>> = emptyMap())
data class Transport(
    val connected: Boolean = false, val failed: Boolean = false, val trackFailed: Boolean = false,
    val id: String? = null, val title: String = "", val artist: String = "",
    val playing: Boolean = false, val previous: Boolean = false, val next: Boolean = false,
    val currentIndex: Int = -1, val repeat: Int = Player.REPEAT_MODE_OFF, val shuffle: Boolean = false,
    val artwork: String? = null, val duration: Long = 0, val positionMs: Long = 0, val audioPlaying: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = LocalLibrary(application)
    private val database = LibraryDatabase.get(application)
    private val preferences = application.libraryPreferences
    internal val lyrics = LocalLyrics(application, preferences)

    internal fun importLyrics(id: String, uri: Uri, folder: Boolean, complete: (Boolean) -> Unit) {
        viewModelScope.launch { complete(if (folder) lyrics.linkFolder(id, uri) else lyrics.import(id, uri)) }
    }

    internal fun adjustLyrics(id: String, changeMs: Int) {
        viewModelScope.launch { lyrics.adjustDelay(id, changeMs) }
    }

    internal fun seekLyric(id: String, timeMs: Long) {
        val player = controller?.takeIf { it.currentMediaItem?.mediaId == id } ?: return
        val duration = player.duration
        if (player.isCurrentMediaItemSeekable && duration > 0) player.seekTo(timeMs.coerceIn(0, duration))
    }

    private val appearancePreferences = AppearancePreferences(preferences)
    val appearance = appearancePreferences.themes
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceCollection())

    fun editAppearance(change: (Appearance) -> Appearance) {
        viewModelScope.launch { appearancePreferences.update { it.copy(active = change(it.active)) } }
    }

    fun saveAppearance(name: String) {
        val label = name.trim().take(32)
        if (label.isBlank()) return
        viewModelScope.launch {
            appearancePreferences.update { collection ->
                val others = collection.saved.filterNot { it.name.equals(label, ignoreCase = true) }
                if (others.size >= MAX_SAVED_THEMES) collection
                else collection.copy(saved = others + SavedAppearance(label, collection.active))
            }
        }
    }

    fun deleteAppearance(name: String) {
        viewModelScope.launch {
            appearancePreferences.update { collection -> collection.copy(saved = collection.saved.filterNot { it.name == name }) }
        }
    }

    fun importAppearance(uri: Uri, complete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val theme = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = ByteArray(THEME_FILE_LIMIT + 1)
                        var size = 0
                        while (size < bytes.size) {
                            val count = input.read(bytes, size, bytes.size - size)
                            if (count <= 0) break
                            size += count
                        }
                        if (size <= THEME_FILE_LIMIT) AppearanceFile.decode(String(bytes, 0, size, Charsets.UTF_8))
                        else null
                    }
                } catch (_: IOException) { null } catch (_: SecurityException) { null }
            }
            if (theme != null) appearancePreferences.update { it.copy(active = theme) }
            complete(theme != null)
        }
    }

    fun exportAppearance(uri: Uri, complete: (Boolean) -> Unit) {
        val active = appearance.value.active
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(AppearanceFile.encode(active).toByteArray(Charsets.UTF_8))
                        true
                    } ?: false
                } catch (_: IOException) { false } catch (_: SecurityException) { false }
            }
            complete(saved)
        }
    }

    private val fxQualityKey = stringPreferencesKey("fx_quality")
    private val defaultFxQuality = if (application.getSystemService(ActivityManager::class.java).isLowRamDevice)
        FxQuality.ECONOMY else FxQuality.BALANCED
    internal val fxQuality = preferences.data.map { values ->
        FxQuality.entries.firstOrNull { it.name == values[fxQualityKey] } ?: defaultFxQuality
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), defaultFxQuality)

    internal fun setFxQuality(quality: FxQuality) {
        viewModelScope.launch { preferences.edit { it[fxQualityKey] = quality.name } }
    }

    private val visualizerPreferences = VisualizerPreferences(preferences)
    val visualizer = visualizerPreferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VisualizerSettings())

    fun setVisualizer(change: (VisualizerSettings) -> VisualizerSettings) {
        viewModelScope.launch { visualizerPreferences.update(change) }
    }

    private val liveBackgroundPreferences = LiveBackgroundPreferences(preferences)
    internal fun setLiveBackground(change: (LiveBackgroundSettings) -> LiveBackgroundSettings) {
        viewModelScope.launch { liveBackgroundPreferences.update(change) }
    }

    private val playerPresets = PlayerPresetPreferences(preferences)
    internal val playerPresentation = playerPresets.presentation
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerPresentation())
    internal val savedPlayerPresets = playerPresets.saved
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    internal fun applyPlayerPreset(value: PlayerPresentation, complete: (Boolean) -> Unit) = presetAction(complete) {
        playerPresets.apply(value)
        true
    }

    internal fun editPlayerLook(change: (PlayerLook) -> PlayerLook, complete: (Boolean) -> Unit) = presetAction(complete) {
        playerPresets.editLook(change)
        true
    }

    internal fun savePlayerPreset(name: String, complete: (Boolean) -> Unit) =
        presetAction(complete) { playerPresets.saveCurrent(name) }

    internal fun copyPlayerPreset(preset: PlayerPreset, name: String, complete: (Boolean) -> Unit) =
        presetAction(complete) { playerPresets.copy(preset, name) }

    internal fun renamePlayerPreset(id: String, name: String, complete: (Boolean) -> Unit) =
        presetAction(complete) { playerPresets.rename(id, name) }

    internal fun deletePlayerPreset(id: String, complete: (Boolean) -> Unit) = presetAction(complete) {
        playerPresets.delete(id)
        true
    }

    internal fun importPlayerPreset(uri: Uri, complete: (Boolean) -> Unit) = presetAction(complete) {
        val preset = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                val bytes = ByteArray(PLAYER_PRESET_FILE_LIMIT + 1)
                var size = 0
                while (size < bytes.size) {
                    val count = input.read(bytes, size, bytes.size - size)
                    if (count <= 0) break
                    size += count
                }
                if (size <= PLAYER_PRESET_FILE_LIMIT) PlayerPresetFile.decode(String(bytes, 0, size, Charsets.UTF_8))
                else null
            }
        }
        preset != null && playerPresets.copy(preset, preset.name)
    }

    internal fun exportPlayerPreset(uri: Uri, preset: PlayerPreset, complete: (Boolean) -> Unit) = presetAction(complete) {
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(PlayerPresetFile.encode(preset).toByteArray(Charsets.UTF_8))
                true
            } ?: false
        }
    }

    private fun presetAction(complete: (Boolean) -> Unit, action: suspend () -> Boolean) {
        viewModelScope.launch {
            val success = try { action() } catch (_: IOException) { false } catch (_: SecurityException) { false }
            complete(success)
        }
    }

    private val equalizerPreferences = EqualizerPreferences(preferences)
    val equalizer = equalizerPreferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EqualizerSettings())
    val equalizerStatus = EqualizerStatus.state

    fun enableEqualizer(enabled: Boolean) {
        viewModelScope.launch { equalizerPreferences.update { it.copy(enabled = enabled) } }
    }

    fun setEqualizerCurve(curve: Map<Int, Int>) {
        viewModelScope.launch { equalizerPreferences.update { it.copy(curve = curve) } }
    }

    fun setEqualizerBand(frequencies: List<Int>, range: IntRange, frequency: Int, gain: Int) {
        viewModelScope.launch {
            equalizerPreferences.update { settings ->
                val current = frequencies.zip(bandLevels(settings.curve, frequencies, range)).toMap()
                settings.copy(curve = current + (frequency to gain.coerceIn(range)))
            }
        }
    }

    fun saveEqualizerPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            equalizerPreferences.update { settings ->
                val updated = settings.customPresets.filterNot { it.name.equals(trimmed, ignoreCase = true) }
                settings.copy(customPresets = updated + EqualizerPreset(trimmed, settings.curve))
            }
        }
    }

    fun deleteEqualizerPreset(name: String) {
        viewModelScope.launch {
            equalizerPreferences.update { settings ->
                settings.copy(customPresets = settings.customPresets.filterNot { it.name == name })
            }
        }
    }

    private val sortKey = stringPreferencesKey("sort")
    private val hapticsKey = booleanPreferencesKey("player_haptics")
    val haptics = preferences.data.map { it[hapticsKey] ?: true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { preferences.edit { it[hapticsKey] = enabled } }
    }
    private val access = MutableStateFlow(false)
    private val reload = MutableStateFlow(0)
    val query = MutableStateFlow("")
    val favoritesOnly = MutableStateFlow(false)
    val favorites = database.favorites().observe().map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val order = preferences.data.map { values ->
        LibraryOrder.entries.find { it.name == values[sortKey] } ?: LibraryOrder.TITLE
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryOrder.TITLE)

    val catalog = combine(access, reload) { granted, _ -> granted }.flatMapLatest { granted ->
        if (!granted) flowOf(Catalog(loading = false))
        else repository.changes().mapLatest { Catalog(repository.read(), loading = false) }
            .onStart { emit(Catalog()) }.catch { emit(Catalog(loading = false, failed = true)) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Catalog())

    val library = combine(catalog, query, order, favorites, favoritesOnly) { state, text, sort, liked, only ->
        withContext(Dispatchers.Default) {
            val tracks = visibleTracks(state.tracks, text, sort, liked, only)
            state.copy(tracks = tracks, groups = libraryGroups(tracks, sort))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Catalog())

    val home = combine(catalog, favorites, database.listeningHistory().observe()) { state, liked, history ->
        withContext(Dispatchers.Default) { homeLibrary(state.tracks, liked, history) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeLibrary())

    internal fun statistics(period: StatisticsPeriod, limit: Int): Flow<StatisticsSummary> {
        val calendar = flow {
            while (true) {
                val now = ZonedDateTime.now()
                emit(now.toLocalDate().atStartOfDay(now.zone))
                delay(60_000)
            }
        }.distinctUntilChanged()
        return database.invalidationTracker.createFlow("listening_plays", "listening_segments")
            .combine(calendar) { _, date -> date }
            .mapLatest { database.listeningStatistics().summary(period, it, limit) }
    }

    internal fun resetStatistics(complete: (Boolean) -> Unit) {
        viewModelScope.launch { complete(database.listeningRecorder.reset()) }
    }

    fun playRandom(tracks: List<Track>) {
        val player = controller ?: return
        val first = tracks.randomOrNull() ?: return
        player.shuffleModeEnabled = true
        play(first, tracks)
    }

    fun permission(granted: Boolean) { access.value = granted }
    fun refresh() { reload.update { it + 1 } }
    fun sort(value: LibraryOrder) { viewModelScope.launch { preferences.edit { it[sortKey] = value.name } } }
    fun favorite(uri: String) { viewModelScope.launch { database.favorites().toggle(uri) } }

    private val lists = database.playlists()
    val playlists = lists.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun entries(id: Long) = lists.entries(id)
    fun createPlaylist(name: String, track: Track? = null) {
        if (name.isNotBlank()) viewModelScope.launch { lists.create(name, track) }
    }
    fun renamePlaylist(id: Long, name: String) {
        if (name.isNotBlank()) viewModelScope.launch { lists.rename(id, name.trim()) }
    }
    fun deletePlaylist(id: Long) { viewModelScope.launch { lists.delete(id) } }
    fun addToPlaylist(id: Long, track: Track) { viewModelScope.launch { lists.add(id, track) } }
    fun removeFromPlaylist(entry: Long) { viewModelScope.launch { lists.remove(entry) } }

    private val queueItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val queue = queueItems.asStateFlow()
    private fun updateQueue(player: Player) {
        queueItems.value = List(player.mediaItemCount, player::getMediaItemAt)
    }

    private var connection: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val playbackState = MutableStateFlow(Transport())
    val playback = playbackState.asStateFlow()
    private val events = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) updateQueue(player)
            synchronize(player)
        }
    }

    fun connect() {
        if (connection != null) return
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).setListener(object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                if (this@MusicViewModel.controller === controller) {
                    this@MusicViewModel.controller = null
                    connection = null
                    queueItems.value = emptyList()
                    playbackState.value = Transport(failed = true)
                }
            }
        }).buildAsync()
        connection = future
        future.addListener({
            if (connection === future) {
                try {
                    val remote = future.get()
                    controller = remote
                    remote.addListener(events)
                    updateQueue(remote)
                    synchronize(remote)
                } catch (_: java.util.concurrent.ExecutionException) {
                    connection = null
                    playbackState.value = Transport(failed = true)
                }
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private fun synchronize(player: Player) {
        playbackState.value = Transport(
            connected = true, trackFailed = player.playerError != null, id = player.currentMediaItem?.mediaId,
            title = player.mediaMetadata.title?.toString().orEmpty(),
            artist = player.mediaMetadata.artist?.toString().orEmpty(), playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            previous = player.hasPreviousMediaItem(), next = player.hasNextMediaItem(),
            currentIndex = player.currentMediaItemIndex, repeat = player.repeatMode, shuffle = player.shuffleModeEnabled,
            artwork = player.mediaMetadata.artworkUri?.toString(),
            duration = player.duration.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0),
            audioPlaying = player.isPlaying
        )
    }

    fun play(track: Track, queue: List<Track>) {
        val index = queue.indexOfFirst { it.uri == track.uri }
        val player = controller ?: return
        if (index < 0) return
        player.setMediaItems(queue.map { it.mediaItem() }, index, 0)
        player.prepare()
        player.play()
    }

    private fun Track.mediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setAlbumTitle(album).setArtworkUri(artwork?.let(Uri::parse)).build()
        return MediaItem.Builder().setMediaId(uri).setUri(uri).setMediaMetadata(metadata).build()
    }

    fun enqueue(track: Track) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) player.pause()
        player.addMediaItem(track.mediaItem())
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    private fun matchingPlayer(index: Int, id: String): Player? = controller?.takeIf {
        index in 0 until it.mediaItemCount && it.getMediaItemAt(index).mediaId == id
    }

    fun move(index: Int, id: String, destination: Int) {
        val player = matchingPlayer(index, id) ?: return
        if (destination in 0 until player.mediaItemCount) player.moveMediaItem(index, destination)
    }

    fun remove(index: Int, id: String) { matchingPlayer(index, id)?.removeMediaItem(index) }
    fun select(index: Int, id: String) {
        val player = matchingPlayer(index, id) ?: return
        player.seekToDefaultPosition(index)
        player.prepare()
        player.play()
    }

    fun repeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun shuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun toggle() {
        val player = controller ?: return
        if (player.playerError != null) { player.prepare(); player.play(); return }
        if (player.playbackState == Player.STATE_ENDED) { player.seekTo(0); player.play(); return }
        if (player.playWhenReady) player.pause() else player.play()
    }

    val crossfadeSeconds = preferences.data.map { it[crossfadeSecondsKey] ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun setCrossfade(seconds: Int) {
        viewModelScope.launch { preferences.edit { it[crossfadeSecondsKey] = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS) } }
    }

    val sleepDeadline = SleepTimerStatus.deadline

    fun setSleepTimer(seconds: Int, complete: (Boolean) -> Unit) {
        val player = controller
        if (player == null) {
            complete(false)
            return
        }
        val result = player.sendCustomCommand(SleepTimerCommand.command, SleepTimerCommand.arguments(seconds))
        result.addListener({
            complete(runCatching { result.get().resultCode == SessionResult.RESULT_SUCCESS }.getOrDefault(false))
        }, ContextCompat.getMainExecutor(getApplication<Application>()))
    }

    fun previous() { controller?.seekToPreviousMediaItem() }
    fun next() { controller?.seekToNextMediaItem() }
    fun position() = controller?.currentPosition?.coerceAtLeast(0) ?: 0
    fun seek(ms: Long) { controller?.seekTo(ms) }

    override fun onCleared() {
        controller?.removeListener(events)
        val pending = connection
        connection = null
        if (pending != null) MediaController.releaseFuture(pending)
        super.onCleared()
    }
}
