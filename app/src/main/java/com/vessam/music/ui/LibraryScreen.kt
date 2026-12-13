package com.vessam.music.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import androidx.core.net.toUri
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size as DrawSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport
import com.vessam.music.appearance.motionDuration
import com.vessam.music.library.LibraryOrder
import com.vessam.music.library.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

@StringRes
private fun LibraryOrder.label() = when (this) {
    LibraryOrder.TITLE -> R.string.title
    LibraryOrder.ARTIST -> R.string.artist
    LibraryOrder.ALBUM -> R.string.album
    LibraryOrder.FOLDER -> R.string.folder
    LibraryOrder.GENRE -> R.string.genre
}

private enum class PlayerPane { PLAYER, QUEUE, EQUALIZER, VISUALIZER, LYRICS }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LibraryScreen(model: MusicViewModel, granted: Boolean, needsSettings: Boolean, request: () -> Unit) {
    val liked by model.favorites.collectAsStateWithLifecycle()
    val order by model.order.collectAsStateWithLifecycle()
    val haptics by model.haptics.collectAsStateWithLifecycle()
    val collection by model.appearance.collectAsStateWithLifecycle()
    val motion = collection.active.motion
    var appearanceOpen by rememberSaveable { mutableStateOf(false) }
    val pageState = rememberSaveableStateHolder()
    val playback by model.playback.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(R.string.home) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var equalizerOpen by rememberSaveable { mutableStateOf(false) }
    var visualizerOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    var add by remember { mutableStateOf<Track?>(null) }
    BackHandler(enabled = playerOpen || page != R.string.home || appearanceOpen) {
        when {
            playerOpen && lyricsOpen -> lyricsOpen = false
            playerOpen && visualizerOpen -> visualizerOpen = false
            playerOpen && equalizerOpen -> equalizerOpen = false
            playerOpen && queueOpen -> queueOpen = false
            playerOpen -> playerOpen = false
            appearanceOpen -> appearanceOpen = false
            else -> page = R.string.home
        }
    }
    LaunchedEffect(playback.id) {
        if (playback.id == null) {
            playerOpen = false
            queueOpen = false
            equalizerOpen = false
            visualizerOpen = false
            lyricsOpen = false
        }
    }
    VessamTheme(collection.active) {
        CompositionLocalProvider(LocalPlayerHaptics provides haptics) {
            val feedback = playerHaptic()
            val hapticsLabel = stringResource(R.string.player_haptics)
            Surface(color = Background, contentColor = Ink) {
                SharedTransitionLayout(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    AnimatedContent(
                        targetState = playerOpen,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            (fadeIn(tween(motionDuration(240, motion))) +
                                scaleIn(tween(motionDuration(240, motion)), initialScale = 1f - .015f * motion)) togetherWith
                                fadeOut(tween(motionDuration(160, motion)))
                        },
                        label = "Player expansion"
                    ) { expanded ->
                        val art = if (motion > 0) Modifier.sharedBounds(rememberSharedContentState("player-artwork"), this,
                            boundsTransform = { _, _ -> tween(motionDuration(330, motion)) }) else Modifier
                        Column(Modifier.fillMaxSize()) {
                            if (expanded) {
                                val pane = when {
                                    lyricsOpen -> PlayerPane.LYRICS
                                    visualizerOpen -> PlayerPane.VISUALIZER
                                    equalizerOpen -> PlayerPane.EQUALIZER
                                    queueOpen -> PlayerPane.QUEUE
                                    else -> PlayerPane.PLAYER
                                }
                                AnimatedContent(pane, Modifier.fillMaxSize(), transitionSpec = {
                                    fadeIn(tween(motionDuration(Pulse.PageMotionMs, motion))) togetherWith
                                        fadeOut(tween(motionDuration(Pulse.FastMotionMs, motion)))
                                }, label = "Player panels") { shown ->
                                    when (shown) {
                                        PlayerPane.LYRICS -> LyricsPage(model, playback) { feedback(); lyricsOpen = false }
                                        PlayerPane.VISUALIZER -> VisualizerPage(model, playerOpen && pane == shown, playback.audioPlaying) {
                                            feedback()
                                            visualizerOpen = false
                                        }
                                        PlayerPane.QUEUE, PlayerPane.EQUALIZER -> {
                                            val equalizer = shown == PlayerPane.EQUALIZER
                                            Column(Modifier.fillMaxSize().padding(horizontal = Pulse.space)) {
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                    PulseIconButton(stringResource(R.string.back), {
                                                        feedback()
                                                        if (equalizer) equalizerOpen = false else queueOpen = false
                                                    }, Modifier.testTag(if (equalizer) "close-equalizer" else "close-queue")) {
                                                        PulseIcon(R.drawable.ic_pulse_back)
                                                    }
                                                    Box(Modifier.weight(1f)) {
                                                        PageTitle(if (equalizer) R.string.equalizer else R.string.queue)
                                                    }
                                                }
                                                if (equalizer) EqualizerPage(model)
                                                else Column(Modifier.testTag("queue-page")) { QueuePage(model, playback) }
                                            }
                                        }
                                        PlayerPane.PLAYER -> FullPlayer(playback, playback.id in liked, model, playerOpen && pane == shown, art,
                                            collapse = { playerOpen = false },
                                            openQueue = { queueOpen = true },
                                            openVisualizer = { visualizerOpen = true },
                                            openEqualizer = { equalizerOpen = true },
                                            openLyrics = { lyricsOpen = true })
                                    }
                                }
                            } else {
                                AnimatedContent(page, Modifier.weight(1f).fillMaxWidth().padding(horizontal = Pulse.space),
                                    transitionSpec = { fadeIn(tween(motionDuration(Pulse.PageMotionMs, motion))) togetherWith
                                        fadeOut(tween(motionDuration(Pulse.FastMotionMs, motion))) },
                                    label = "Library pages") { tab ->
                                    pageState.SaveableStateProvider(tab) {
                                        Column(Modifier.fillMaxSize()) {
                                            PageTitle(when {
                                                tab == R.string.settings && appearanceOpen -> R.string.theme_editor
                                                tab == R.string.settings -> R.string.nav_settings
                                                else -> tab
                                            })
                                            if (tab == R.string.settings && appearanceOpen) {
                                                AppearancePage(model, collection) { appearanceOpen = false }
                                            } else if (tab == R.string.statistics) {
                                                StatisticsPage(model)
                                            } else if (tab == R.string.home) {
                                                TextButton({ feedback(); page = R.string.statistics },
                                                    Modifier.testTag("open-statistics")) { Text(stringResource(R.string.statistics)) }
                                                if (granted) HomePage(model, playback.connected) { page = R.string.library }
                                                else Notice(R.string.permission, if (needsSettings) R.string.settings else R.string.grant, request)
                                            } else if (tab == R.string.settings) {
                                                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                                    Text(stringResource(R.string.library_preferences), color = Muted)
                                                    Categories(order, model::sort)
                                                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Text(stringResource(R.string.player_haptics), Modifier.weight(1f))
                                                        Switch(haptics, model::setHaptics, Modifier.testTag("settings-haptics").semantics {
                                                            contentDescription = hapticsLabel
                                                        })
                                                    }
                                                    TextButton({ appearanceOpen = true }, Modifier.testTag("open-appearance")) {
                                                        Text(stringResource(R.string.theme_editor))
                                                    }
                                                }
                                            } else if (tab == R.string.playlists) PlaylistsPage(model, playback.connected)
                                            else if (!granted) {
                                                Notice(R.string.permission, if (needsSettings) R.string.settings else R.string.grant, request)
                                            } else {
                                                TracksTab(model, playback) { add = it }
                                            }
                                        }
                                    }
                                }
                                if (playback.failed) Notice(R.string.player_error, R.string.retry, model::connect)
                                if (playback.id != null) MiniPlayer(playback, model, art) {
                                    feedback()
                                    playerOpen = true
                                }
                                PulseNavigation(if (page == R.string.statistics) R.string.home else page, select = {
                                    if (page != it) { feedback(); appearanceOpen = false; page = it }
                                })
                            }
                        }
                    }
                }
            }
            add?.let { AddToPlaylist(model, it) { add = null } }
        }
    }
}

@Composable
private fun TracksTab(model: MusicViewModel, playback: Transport, add: (Track) -> Unit) {
    val catalog by model.library.collectAsStateWithLifecycle()
    val liked by model.favorites.collectAsStateWithLifecycle()
    val only by model.favoritesOnly.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val order by model.order.collectAsStateWithLifecycle()
    SearchBox(query) { model.query.value = it }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Categories(order, model::sort) }
        val favoriteLabel = stringResource(R.string.favorites)
        IconButton({ model.favoritesOnly.value = !only },
            Modifier.semantics { contentDescription = favoriteLabel; selected = only }) {
            Text(if (only) "♥" else "♡", color = if (only) Accent else Muted, fontSize = 23.sp)
        }
    }
    when {
        catalog.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        catalog.failed -> Notice(R.string.load_error, R.string.retry, model::refresh)
        catalog.tracks.isEmpty() -> Text(stringResource(when {
            query.isNotBlank() -> R.string.no_results
            only -> R.string.empty_favorites
            else -> R.string.empty
        }), color = Muted)
        else -> LazyColumn {
            fun section(tracks: List<Track>, group: String?) {
                items(tracks, key = { "${group.orEmpty()}:${it.uri}" }) { track ->
                    TrackRow(track, playback.id == track.uri, playback.playing, track.uri in liked, playback.connected,
                        { model.play(track, tracks) }, { model.favorite(track.uri) },
                        { add(track) }, { model.enqueue(track) })
                }
            }
            if (catalog.groups.isEmpty()) section(catalog.tracks, null)
            else for ((genre, tracks) in catalog.groups) {
                item(key = "header:$genre") {
                    Text(genre.ifEmpty { stringResource(if (order == LibraryOrder.GENRE) R.string.unknown_genre else R.string.unknown_category) },
                        Modifier.padding(vertical = 10.dp), color = Accent,
                        style = MaterialTheme.typography.titleSmall)
                }
                section(tracks, genre)
            }
        }
    }
}

@Composable
private fun Notice(@StringRes message: Int, @StringRes action: Int, click: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(message), color = Muted)
        PulseButton(stringResource(action), click)
    }
}

private val covers = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

internal fun loadCover(resolver: ContentResolver, uri: String, artwork: String?, pixels: Int = 144): Bitmap? {
    val key = "$pixels:${artwork ?: uri}"
    covers.get(key)?.let { return it }
    return try {
        resolver.loadThumbnail(uri.toUri(), Size(pixels, pixels), null).also { covers.put(key, it) }
    } catch (_: IOException) { null } catch (_: SecurityException) { null }
}

@Composable
private fun TrackRow(track: Track, active: Boolean, playing: Boolean, liked: Boolean, enabled: Boolean, play: () -> Unit, favorite: () -> Unit,
                     playlist: () -> Unit, enqueue: () -> Unit) {
    val currentTrackLabel = stringResource(R.string.current_track)
    Row(Modifier.fillMaxWidth().testTag("track:" + track.uri).clickable(enabled = enabled, onClick = play).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(track.uri, track.artwork, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (active) Accent else Ink)
            Text(track.artist.ifBlank { stringResource(R.string.unknown_artist) }, color = Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (active) PlayingIndicator(playing, Modifier.clearAndSetSemantics {
            contentDescription = currentTrackLabel
        })
        MoreMenu(R.string.more) { close ->
            MenuAction(if (liked) R.string.remove_favorite else R.string.add_favorite, close, action = favorite)
            MenuAction(R.string.add_to_playlist, close, action = playlist)
            MenuAction(R.string.add_to_queue, close, enabled, enqueue)
        }
    }
}

@Composable
internal fun Cover(uri: String, artwork: String?, modifier: Modifier, animate: Boolean = false) {
    val resolver = LocalContext.current.contentResolver
    val image by produceState<Bitmap?>(null, uri, artwork) {
        if (!animate) value = null
        value = withContext(Dispatchers.IO) { loadCover(resolver, uri, artwork) }
    }
    val hue = (uri.hashCode().toUInt() % 360u).toFloat()
    Box(modifier.clip(RoundedCornerShape((LocalAppearance.current.corner * .65f).dp)).background(Brush.linearGradient(listOf(
        Color.hsv(hue, .52f, .34f), Panel))), contentAlignment = Alignment.Center) {
        if (animate) {
            Crossfade(image, animationSpec = tween(motionDuration(200, LocalAppearance.current.motion)), label = "Mini player cover") { CoverImage(it) }
        } else CoverImage(image)
    }
}

@Composable
private fun CoverImage(bitmap: Bitmap?) {
    if (bitmap == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("♪", color = Ink, fontSize = 19.sp)
    } else Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun MiniPlayer(state: Transport, model: MusicViewModel, artworkMotion: Modifier, open: () -> Unit) {
    val position = playbackPosition(state, model)
    val accent = Accent
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(CardShape).background(Panel)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val label = stringResource(R.string.now_playing)
            Row(Modifier.weight(1f).testTag("open-player").clickable(onClickLabel = label, onClick = open)
                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(state.id.orEmpty(), state.artwork, artworkMotion.size(38.dp), animate = true)
                Column(Modifier.weight(1f)) {
                    Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(if (state.trackFailed) stringResource(R.string.file_error) else state.artist,
                        color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            PlaybackToggle(state, model)
            MediaButton(R.drawable.ic_next, R.string.next, state.next, model::next)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).drawBehind {
            val fraction = if (state.duration > 0) (position.value.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
            drawRect(accent, size = DrawSize(size.width * fraction, size.height))
        })
    }
}

@Composable
private fun SearchBox(query: String, change: (String) -> Unit) {
    val label = stringResource(R.string.search)
    BasicTextField(query, change, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), cursorBrush = SolidColor(Accent),
        modifier = Modifier.fillMaxWidth().clip(CardShape).background(Panel).semantics { contentDescription = label },
        decorationBox = { field ->
            Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (query.isBlank()) Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
                    field()
                }
            }
        })
}

@Composable
private fun Categories(order: LibraryOrder, sort: (LibraryOrder) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (category in LibraryOrder.entries) {
            val active = category == order
            Box(Modifier.heightIn(min = 44.dp).clip(CardShape).background(if (active) Panel else Background)
                .selectable(active, role = Role.Tab) { sort(category) }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center) {
                val label = if (category == LibraryOrder.TITLE) R.string.tracks else category.label()
                Text(stringResource(label), color = if (active) Accent else Muted,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun playbackPosition(state: Transport, model: MusicViewModel, intervalMs: Long = 400): State<Long> {
    val owner = LocalLifecycleOwner.current
    val position = remember(state.id) { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(owner, state.id, state.playing, state.positionMs.takeUnless { state.playing }, intervalMs) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                position.longValue = model.position()
                if (state.playing) delay(intervalMs)
            } while (state.playing)
        }
    }
    return position
}

@Composable
internal fun PlaybackToggle(state: Transport, model: MusicViewModel, tint: Color = Ink) {
    val playing = state.playing && !state.trackFailed
    val feedback = playerHaptic()
    val motion = LocalAppearance.current.motion
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    PulseIconButton(label, onClick = { feedback(); model.toggle() }) {
        Crossfade(playing, animationSpec = tween(motionDuration(Pulse.FastMotionMs, motion)), label = "Play pause icon") { showPause ->
            PulseIcon(if (showPause) R.drawable.ic_pause else R.drawable.ic_play, tint = tint)
        }
    }
}

@Composable
internal fun MediaButton(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean, click: () -> Unit) {
    val feedback = playerHaptic()
    PulseIconButton(stringResource(label), onClick = { feedback(); click() }, enabled = enabled) {
        PulseIcon(icon)
    }
}
