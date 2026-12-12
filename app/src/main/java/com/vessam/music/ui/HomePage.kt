package com.vessam.music.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.library.Track

@Composable
internal fun HomePage(model: MusicViewModel, connected: Boolean, openLibrary: () -> Unit) {
    val home by model.home.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.testTag("home-feed")) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ model.playRandom(home.tracks) }, enabled = connected && home.tracks.isNotEmpty(),
                    modifier = Modifier.testTag("home-shuffle")) { Text(stringResource(R.string.shuffle)) }
                TextButton(openLibrary) { Text(stringResource(R.string.library)) }
            }
        }
        when {
            catalog.failed -> item {
                Text(stringResource(R.string.load_error), color = Muted)
                TextButton(model::refresh) { Text(stringResource(R.string.retry)) }
            }
            catalog.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            home.tracks.isEmpty() -> item { Text(stringResource(R.string.empty), color = Muted) }
            else -> {
                item {
                    if (home.recent.isEmpty()) Text(stringResource(R.string.home_no_history), color = Muted)
                    else Box(Modifier.testTag("home-recent")) {
                        TrackShelf(R.string.home_recent, home.recent, connected) { model.play(it, home.recent) }
                    }
                }
                if (home.favorites.isNotEmpty()) item {
                    TrackShelf(R.string.favorites, home.favorites, connected) { model.play(it, home.favorites) }
                }
                if (home.popular.isNotEmpty()) item {
                    TrackShelf(R.string.home_popular, home.popular, connected) { model.play(it, home.popular) }
                }
                if (home.albums.isNotEmpty()) item {
                    Shelf(R.string.home_albums) {
                        items(home.albums, key = { it.tracks.first().uri }) { album ->
                            HomeCard(album.cover, album.title, album.cover.artist, connected) {
                                model.play(album.tracks.first(), album.tracks)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackShelf(@StringRes title: Int, tracks: List<Track>, enabled: Boolean, play: (Track) -> Unit) {
    Shelf(title) {
        items(tracks, key = Track::uri) { track ->
            HomeCard(track, track.title, track.artist, enabled) { play(track) }
        }
    }
}

@Composable
private fun Shelf(@StringRes title: Int, content: LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = Ink)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun HomeCard(track: Track, title: String, subtitle: String, enabled: Boolean, play: () -> Unit) {
    Column(Modifier.width(128.dp).clip(CardShape).background(Panel).clickable(enabled = enabled, onClick = play)
        .padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Cover(track.uri, track.artwork, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(subtitle.ifBlank { stringResource(R.string.unknown_artist) }, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}
