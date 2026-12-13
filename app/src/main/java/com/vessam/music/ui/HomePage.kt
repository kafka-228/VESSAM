package com.vessam.music.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.library.Track

@Composable
internal fun HomeHeading(openStatistics: () -> Unit) {
    val feedback = playerHaptic()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { PageTitle(R.string.home) }
        PulseIconButton(stringResource(R.string.statistics), { feedback(); openStatistics() },
            Modifier.testTag("open-statistics")) { PulseIcon(R.drawable.ic_pulse_statistics) }
    }
}

@Composable
internal fun HomePage(model: MusicViewModel, connected: Boolean, openLibrary: () -> Unit) {
    val home by model.home.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val feedback = playerHaptic()
    LazyColumn(Modifier.fillMaxSize().testTag("home-feed"), verticalArrangement = Arrangement.spacedBy(Pulse.space),
        contentPadding = PaddingValues(bottom = Pulse.space)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace),
                verticalAlignment = Alignment.CenterVertically) {
                PulseButton(stringResource(R.string.shuffle), { feedback(); model.playRandom(home.tracks) },
                    Modifier.weight(1f).testTag("home-shuffle"), enabled = connected && home.tracks.isNotEmpty(),
                    icon = R.drawable.ic_pulse_shuffle)
                PulseIconButton(stringResource(R.string.library), { feedback(); openLibrary() },
                    Modifier.clip(CardShape).background(Panel).testTag("home-open-library")) {
                    PulseIcon(R.drawable.ic_pulse_library)
                }
            }
        }
        when {
            catalog.failed -> item {
                Notice(R.string.load_error, R.string.retry, model::refresh)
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
    Column(verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = Ink)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace), content = content)
    }
}

@Composable
private fun HomeCard(track: Track, title: String, subtitle: String, enabled: Boolean, play: () -> Unit) {
    val width = (112 + (LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f) * 40).dp
    Column(Modifier.width(width).clip(CardShape).background(Panel).clickable(enabled = enabled, onClick = play)) {
        Cover(track.uri, track.artwork, Modifier.fillMaxWidth().aspectRatio(1f))
        Column(Modifier.fillMaxWidth().padding(Pulse.smallSpace), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(subtitle.ifBlank { stringResource(R.string.unknown_artist) }, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}
