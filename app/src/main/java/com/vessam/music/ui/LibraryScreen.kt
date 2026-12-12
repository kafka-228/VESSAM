package com.vessam.music.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import androidx.core.net.toUri
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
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
import com.vessam.music.library.LibraryOrder
import com.vessam.music.library.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

private val Mint = Color(0xFF80FFE1)
private val Panel = Color(0xFF12151B)
private val Muted = Color(0xFF9299A6)
private val Background = Color(0xFF08090C)
private val Ink = Color(0xFFF4F6F8)
private val CardShape = RoundedCornerShape(14.dp)
private val scheme = darkColorScheme(primary = Mint, onPrimary = Color.Black,
    surface = Panel, background = Background, onBackground = Ink, onSurface = Ink)

@StringRes
private fun LibraryOrder.label() = when (this) {
    LibraryOrder.TITLE -> R.string.title
    LibraryOrder.ARTIST -> R.string.artist
    LibraryOrder.ALBUM -> R.string.album
    LibraryOrder.FOLDER -> R.string.folder
    LibraryOrder.GENRE -> R.string.genre
}

@Composable
fun LibraryScreen(model: MusicViewModel, granted: Boolean, needsSettings: Boolean, request: () -> Unit) {
    val catalog by model.library.collectAsStateWithLifecycle()
    val liked by model.favorites.collectAsStateWithLifecycle()
    val only by model.favoritesOnly.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val order by model.order.collectAsStateWithLifecycle()
    val playback by model.playback.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(R.string.home) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var add by remember { mutableStateOf<Track?>(null) }
    BackHandler(enabled = playerOpen || page != R.string.home) {
        when {
            playerOpen && queueOpen -> queueOpen = false
            playerOpen -> playerOpen = false
            else -> page = R.string.home
        }
    }
    LaunchedEffect(playback.id) {
        if (playback.id == null) {
            playerOpen = false
            queueOpen = false
        }
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(color = Background, contentColor = Ink) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text(stringResource(if (playerOpen) R.string.now_playing else page),
                        color = Ink, style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(vertical = 12.dp).testTag("page-title"))
                    if (playerOpen) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ playerOpen = false; queueOpen = false }, Modifier.testTag("close-player")) { Text(stringResource(R.string.back)) }
                            TextButton({ queueOpen = !queueOpen }, Modifier.testTag("player-queue")) {
                                Text(stringResource(if (queueOpen) R.string.now_playing else R.string.queue))
                            }
                        }
                        if (queueOpen) Column(Modifier.testTag("queue-page")) { QueuePage(model, playback) }
                        else PlaybackDetails(playback, model)
                    } else if (page == R.string.home) {
                        Text(stringResource(R.string.app_name), color = Mint, style = MaterialTheme.typography.displaySmall)
                        TextButton({ page = R.string.library }) { Text(stringResource(R.string.open_library)) }
                        TextButton({ model.favoritesOnly.value = true; page = R.string.library }) {
                            Text(stringResource(R.string.favorites))
                        }
                    } else if (page == R.string.settings) {
                        Text(stringResource(R.string.library_preferences), color = Muted)
                        Categories(order, model::sort)
                    } else if (page == R.string.playlists) PlaylistsPage(model, playback.connected)
                    else if (!granted) {
                        Notice(R.string.permission, if (needsSettings) R.string.settings else R.string.grant, request)
                    } else {
                        SearchBox(query) { model.query.value = it }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Categories(order, model::sort) }
                            val favoriteLabel = stringResource(R.string.favorites)
                            IconButton({ model.favoritesOnly.value = !only },
                                Modifier.semantics { contentDescription = favoriteLabel; selected = only }) {
                                Text(if (only) "♥" else "♡", color = if (only) Mint else Muted, fontSize = 23.sp)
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
                                        TrackRow(track, playback.id == track.uri, track.uri in liked, playback.connected,
                                            { model.play(track, tracks) }, { model.favorite(track.uri) },
                                            { add = track }, { model.enqueue(track) })
                                    }
                                }
                                if (catalog.groups.isEmpty()) section(catalog.tracks, null)
                                else for ((genre, tracks) in catalog.groups) {
                                    item(key = "header:$genre") {
                                        Text(genre.ifEmpty { stringResource(if (order == LibraryOrder.GENRE) R.string.unknown_genre else R.string.unknown_category) },
                                            Modifier.padding(vertical = 10.dp), color = Mint,
                                            style = MaterialTheme.typography.titleSmall)
                                    }
                                    section(tracks, genre)
                                }
                            }
                        }
                    }
                }
                add?.let { AddToPlaylist(model, it) { add = null } }
                if (playback.failed) Notice(R.string.player_error, R.string.retry, model::connect)
                if (!playerOpen) {
                    if (playback.id != null) MiniPlayer(playback, model) { playerOpen = true }
                    BottomTabs(page) { page = it }
                }
            }
        }
    }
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

private fun loadCover(resolver: ContentResolver, uri: String, artwork: String?): Bitmap? {
    val key = artwork ?: uri
    covers.get(key)?.let { return it }
    return try {
        resolver.loadThumbnail(uri.toUri(), Size(144, 144), null).also { covers.put(key, it) }
    } catch (_: IOException) { null } catch (_: SecurityException) { null }
}

@Composable
private fun TrackRow(track: Track, active: Boolean, liked: Boolean, enabled: Boolean, play: () -> Unit, favorite: () -> Unit,
                     playlist: () -> Unit, enqueue: () -> Unit) {
    val currentTrackLabel = stringResource(R.string.current_track)
    Row(Modifier.fillMaxWidth().testTag("track:" + track.uri).clickable(enabled = enabled, onClick = play).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(track.uri, track.artwork, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (active) Mint else Ink)
            Text(track.artist.ifBlank { stringResource(R.string.unknown_artist) }, color = Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (active) Text("▂▅▃", color = Mint, modifier = Modifier.clearAndSetSemantics {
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
private fun Cover(uri: String, artwork: String?, modifier: Modifier) {
    val resolver = LocalContext.current.contentResolver
    val image by produceState<Bitmap?>(null, uri, artwork) {
        value = null
        value = withContext(Dispatchers.IO) { loadCover(resolver, uri, artwork) }
    }
    val hue = (uri.hashCode().toUInt() % 360u).toFloat()
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(listOf(
        Color.hsv(hue, .52f, .34f), Panel))), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap == null) Text("♪", color = Ink, fontSize = 19.sp)
        else Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun MiniPlayer(state: Transport, model: MusicViewModel, open: () -> Unit) {
    val position = playbackPosition(state, model)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(CardShape).background(Panel)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val label = stringResource(R.string.now_playing)
            Row(Modifier.weight(1f).testTag("open-player").clickable(onClickLabel = label, onClick = open)
                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(state.id.orEmpty(), state.artwork, Modifier.size(38.dp))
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
            drawRect(Mint, size = DrawSize(size.width * fraction, size.height))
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
                Text(icon, color = if (active) Mint else Muted, fontSize = 19.sp, modifier = Modifier.clearAndSetSemantics {})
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
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), cursorBrush = SolidColor(Mint),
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
                Text(stringResource(label), color = if (active) Mint else Muted,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun playbackPosition(state: Transport, model: MusicViewModel): State<Long> {
    val owner = LocalLifecycleOwner.current
    val position = remember(state.id) { mutableLongStateOf(0L) }
    LaunchedEffect(owner, state.id, state.playing) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                position.longValue = model.position()
                if (state.playing) delay(400)
            } while (state.playing)
        }
    }
    return position
}

@Composable
private fun PlaybackDetails(state: Transport, model: MusicViewModel) {
    val position by playbackPosition(state, model)
    var drag by remember(state.id) { mutableStateOf<Float?>(null) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
        Cover(state.id.orEmpty(), state.artwork, Modifier.align(Alignment.CenterHorizontally).size(144.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.title, color = Mint, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(if (state.trackFailed) stringResource(R.string.file_error) else state.artist,
                    color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            MediaButton(R.drawable.ic_previous, R.string.previous, state.previous, model::previous)
            PlaybackToggle(state, model)
            MediaButton(R.drawable.ic_next, R.string.next, state.next, model::next)
        }
        if (state.duration > 0) {
            val label = stringResource(R.string.position)
            Slider(value = drag ?: (position.toFloat() / state.duration).coerceIn(0f, 1f),
                onValueChange = { drag = it }, onValueChangeFinished = {
                    drag?.let { model.seek((it * state.duration).toLong()) }
                    drag = null
                }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
        }
    }
}

@Composable
private fun PlaybackToggle(state: Transport, model: MusicViewModel) {
    val playing = state.playing && !state.trackFailed
    MediaButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play,
        if (playing) R.string.pause else R.string.play, true, model::toggle)
}

@Composable
private fun MediaButton(icon: Int, label: Int, enabled: Boolean, click: () -> Unit) {
    IconButton(click, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(24.dp))
    }
}
