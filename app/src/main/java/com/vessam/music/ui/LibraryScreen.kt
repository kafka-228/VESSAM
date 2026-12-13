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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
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
                            if (expanded && lyricsOpen) {
                                LyricsPage(model, playback) { feedback(); lyricsOpen = false }
                            } else if (expanded && visualizerOpen) {
                                VisualizerPage(model, playerOpen, playback.audioPlaying) { feedback(); visualizerOpen = false }
                            } else if (expanded) {
                                val header: @Composable () -> Unit = {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                        PageTitle(if (equalizerOpen) R.string.equalizer else R.string.now_playing)
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton({
                                                feedback()
                                                if (equalizerOpen) equalizerOpen = false
                                                else { playerOpen = false; queueOpen = false }
                                            }, Modifier.testTag(if (equalizerOpen) "close-equalizer" else "close-player")) {
                                                Text(stringResource(R.string.back))
                                            }
                                            if (!equalizerOpen) {
                                                TextButton({ feedback(); queueOpen = !queueOpen }, Modifier.testTag("player-queue")) {
                                                    Text(stringResource(if (queueOpen) R.string.now_playing else R.string.queue))
                                                }
                                                TextButton({ feedback(); equalizerOpen = true }, Modifier.testTag("open-equalizer")) {
                                                    Text(stringResource(R.string.equalizer))
                                                }
                                                TextButton({ feedback(); visualizerOpen = true }, Modifier.testTag("open-visualizer")) {
                                                    Text(stringResource(R.string.visualizer))
                                                }
                                                TextButton({ feedback(); lyricsOpen = true }, Modifier.testTag("open-lyrics")) {
                                                    Text(stringResource(R.string.lyrics))
                                                }
                                            }
                                        }
                                    }
                                }
                                if (equalizerOpen || queueOpen) {
                                    Column(Modifier.fillMaxSize()) {
                                        header()
                                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                            if (equalizerOpen) EqualizerPage(model)
                                            else Column(Modifier.testTag("queue-page")) { QueuePage(model, playback) }
                                        }
                                    }
                                } else {
                                    FullPlayer(playback, playback.id in liked, model, playerOpen, art, header)
                                }
                            } else {
                                AnimatedContent(page, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                                    transitionSpec = { fadeIn(tween(motionDuration(180, motion))) togetherWith fadeOut(tween(motionDuration(110, motion))) },
                                    label = "Library pages") { tab ->
                                    pageState.SaveableStateProvider(tab) {
                                        Column(Modifier.fillMaxSize()) {
                                            PageTitle(if (tab == R.string.settings && appearanceOpen) R.string.theme_editor else tab)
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
                                BottomTabs(if (page == R.string.statistics) R.string.home else page) { if (page != it) { feedback(); appearanceOpen = false; page = it } }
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
internal fun PageTitle(title: Int) {
    Text(stringResource(title), color = Ink, style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(vertical = 12.dp).testTag("page-title"))
}

@Composable
private fun Notice(@StringRes message: Int, @StringRes action: Int, click: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(message), color = Muted)
        Button(click) { Text(stringResource(action)) }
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
private fun BottomTabs(page: Int, select: (Int) -> Unit) {
    val tabs = listOf(R.string.home to "⌂", R.string.library to "♫", R.string.playlists to "≡", R.string.settings to "⚙")
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 4.dp)) {
        for ((target, icon) in tabs) {
            val active = page == target
            Column(Modifier.weight(1f).heightIn(min = 52.dp).clip(CardShape)
                .background(if (active) Panel else Background)
                .testTag("nav-$target").selectable(active, role = Role.Tab) { select(target) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(icon, color = if (active) Accent else Muted, fontSize = 19.sp, modifier = Modifier.clearAndSetSemantics {})
                Text(stringResource(target), color = if (active) Ink else Muted, fontSize = 10.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
internal fun PlaybackToggle(state: Transport, model: MusicViewModel) {
    val playing = state.playing && !state.trackFailed
    val feedback = playerHaptic()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalAppearance.current.motion
    val scale = animateFloatAsState(if (pressed) 1f - .16f * motion else 1f,
        if (motion == 0f) snap() else spring(dampingRatio = .58f), label = "Playback button press")
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    IconButton(onClick = { feedback(); model.toggle() }, interactionSource = interaction,
        modifier = Modifier.semantics { contentDescription = label }) {
        Crossfade(playing, Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }, animationSpec = tween(motionDuration(160, motion)), label = "Play pause icon") { showPause ->
            Icon(painterResource(if (showPause) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
internal fun MediaButton(icon: Int, label: Int, enabled: Boolean, click: () -> Unit) {
    val feedback = playerHaptic()
    IconButton({ feedback(); click() }, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(24.dp))
    }
}
