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

private val Mint = Color(0xFF87FFE2)
private val Panel = Color(0xFF16191E)
private val Muted = Color(0xFFA5ADB9)
private val scheme = darkColorScheme(primary = Mint, onPrimary = Color.Black,
    surface = Panel, background = Color.Black, onBackground = Color.White)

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
    var page by rememberSaveable { mutableIntStateOf(R.string.library) }
    var add by remember { mutableStateOf<Track?>(null) }
    BackHandler(enabled = page != R.string.library) { page = R.string.library }
    MaterialTheme(colorScheme = scheme) {
        Surface(color = Color.Black, contentColor = Color.White) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text("VESSAM", color = Mint, fontSize = 13.sp, letterSpacing = 4.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (section in listOf(R.string.library, R.string.playlists, R.string.queue)) {
                            FilterChip(page == section, { page = section }, { Text(stringResource(section)) })
                        }
                    }
                    if (page == R.string.playlists) PlaylistsPage(model, playback.connected)
                    else if (page == R.string.queue) QueuePage(model, playback)
                    else if (!granted) {
                        Notice(R.string.permission, if (needsSettings) R.string.settings else R.string.grant, request)
                    } else {
                        OutlinedTextField(value = query, onValueChange = { model.query.value = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            shape = RoundedCornerShape(16.dp), label = { Text(stringResource(R.string.search)) })
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!only, { model.favoritesOnly.value = false }, { Text(stringResource(R.string.all)) })
                            FilterChip(only, { model.favoritesOnly.value = true }, { Text(stringResource(R.string.favorites)) })
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                TextButton({ menu = true }) { Text(stringResource(R.string.sort, stringResource(order.label()))) }
                                DropdownMenu(menu, { menu = false }) {
                                    LibraryOrder.entries.forEach { value ->
                                        DropdownMenuItem({ Text(stringResource(value.label())) }, {
                                            model.sort(value)
                                            menu = false
                                        })
                                    }
                                }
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
                                if (catalog.genres.isEmpty()) section(catalog.tracks, null)
                                else for ((genre, tracks) in catalog.genres) {
                                    item(key = "header:$genre") {
                                        Text(genre.ifEmpty { stringResource(R.string.unknown_genre) },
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
                if (playback.id != null) NowPlaying(playback, model)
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

private fun loadCover(resolver: ContentResolver, track: Track): Bitmap? {
    val key = track.artwork ?: track.uri
    covers.get(key)?.let { return it }
    return try {
        resolver.loadThumbnail(track.uri.toUri(), Size(144, 144), null).also { covers.put(key, it) }
    } catch (_: IOException) { null } catch (_: SecurityException) { null }
}

@Composable
private fun TrackRow(track: Track, active: Boolean, liked: Boolean, enabled: Boolean, play: () -> Unit, favorite: () -> Unit,
                     playlist: () -> Unit, enqueue: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val image by produceState<Bitmap?>(null, track.uri, track.artwork) {
        value = withContext(Dispatchers.IO) { loadCover(resolver, track) }
    }
    Row(Modifier.fillMaxWidth().testTag("track:" + track.uri).clickable(enabled = enabled, onClick = play).padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).background(Panel), contentAlignment = Alignment.Center) {
            val cover = image
            if (cover == null) Text(track.title.take(1), fontSize = 21.sp, color = if (active) Mint else Muted)
            else Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) Mint else Color.White)
            Text(track.artist.ifBlank { stringResource(R.string.unknown_artist) }, color = Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        MoreMenu(R.string.more) { close ->
            MenuAction(R.string.add_to_playlist, close, action = playlist)
            MenuAction(R.string.add_to_queue, close, enabled, enqueue)
        }
        val label = stringResource(if (liked) R.string.remove_favorite else R.string.add_favorite)
        IconButton(favorite, Modifier.semantics { contentDescription = label }) {
            Text(if (liked) "♥" else "♡", fontSize = 25.sp, color = if (liked) Mint else Muted)
        }
    }
}

@Composable
private fun NowPlaying(state: Transport, model: MusicViewModel) {
    val owner = LocalLifecycleOwner.current
    var position by remember(state.id) { mutableLongStateOf(0L) }
    var drag by remember(state.id) { mutableStateOf<Float?>(null) }
    LaunchedEffect(owner, state.id, state.playing) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                position = model.position()
                if (state.playing) delay(400)
            } while (state.playing)
        }
    }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF173431), Panel)))
        .padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.title, color = Mint, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(if (state.trackFailed) stringResource(R.string.file_error) else state.artist,
                    color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            MediaButton(R.drawable.ic_previous, R.string.previous, state.previous, model::previous)
            MediaButton(if (state.playing && !state.trackFailed) R.drawable.ic_pause else R.drawable.ic_play,
                if (state.playing && !state.trackFailed) R.string.pause else R.string.play, true, model::toggle)
            MediaButton(R.drawable.ic_next, R.string.next, state.next, model::next)
        }
        if (state.duration > 0) {
            val label = stringResource(R.string.position)
            Slider(value = drag ?: (position.toFloat() / state.duration).coerceIn(0f, 1f),
                onValueChange = { drag = it }, onValueChangeFinished = {
                    drag?.let { position = (it * state.duration).toLong(); model.seek(position) }
                    drag = null
                }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
        }
    }
}

@Composable
private fun MediaButton(icon: Int, label: Int, enabled: Boolean, click: () -> Unit) {
    IconButton(click, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(24.dp))
    }
}
