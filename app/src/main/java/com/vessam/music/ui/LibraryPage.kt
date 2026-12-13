package com.vessam.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport
import com.vessam.music.library.LibraryOrder
import com.vessam.music.library.Track

@Composable
internal fun LibraryPage(model: MusicViewModel, playback: Transport, add: (Track) -> Unit) {
    val catalog by model.library.collectAsStateWithLifecycle()
    val liked by model.favorites.collectAsStateWithLifecycle()
    val only by model.favoritesOnly.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val order by model.order.collectAsStateWithLifecycle()
    val feedback = playerHaptic()

    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace), verticalAlignment = Alignment.CenterVertically) {
            LibrarySearch(query, { model.query.value = it }, Modifier.weight(1f))
            PulseIconButton(stringResource(R.string.favorites),
                { feedback(); model.favoritesOnly.value = !only },
                Modifier.testTag("library-favorites").semantics { selected = only }) {
                PulseIcon(if (only) R.drawable.ic_pulse_heart_filled else R.drawable.ic_pulse_heart,
                    tint = if (only) Accent else Ink)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("library-list"),
            contentPadding = PaddingValues(top = Pulse.smallSpace, bottom = Pulse.space)) {
            item(key = "categories") { LibraryCategories(order, model::sort) }
            when {
                catalog.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = Pulse.smallSpace)) }
                catalog.failed -> item { Notice(R.string.load_error, R.string.retry, model::refresh) }
                catalog.tracks.isEmpty() -> item {
                    Text(stringResource(when {
                        query.isNotBlank() -> R.string.no_results
                        only -> R.string.empty_favorites
                        else -> R.string.empty
                    }), Modifier.padding(vertical = Pulse.space), color = Muted)
                }
                else -> {
                    fun section(tracks: List<Track>, group: String?) {
                        items(tracks, key = { "${group.orEmpty()}:${it.uri}" }) { track ->
                            LibraryTrackRow(track, playback.id == track.uri, playback.playing, track.uri in liked,
                                playback.connected, { model.play(track, tracks) }, { model.favorite(track.uri) },
                                { add(track) }, { model.enqueue(track) })
                        }
                    }
                    if (catalog.groups.isEmpty()) section(catalog.tracks, null)
                    else for ((group, tracks) in catalog.groups) {
                        item(key = "header:$group") {
                            Text(group.ifEmpty {
                                stringResource(if (order == LibraryOrder.GENRE) R.string.unknown_genre else R.string.unknown_category)
                            }, Modifier.padding(top = Pulse.space, bottom = Pulse.smallSpace),
                                color = Accent, style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        section(tracks, group)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearch(query: String, change: (String) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.search)
    val feedback = playerHaptic()
    BasicTextField(query, change, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), cursorBrush = SolidColor(Accent),
        modifier = modifier.clip(CardShape).background(Panel).testTag("library-search").semantics { contentDescription = label },
        decorationBox = { field ->
            Row(Modifier.heightIn(min = Pulse.touchTarget).padding(start = 12.dp,
                end = if (query.isEmpty()) 12.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace), verticalAlignment = Alignment.CenterVertically) {
                PulseIcon(R.drawable.ic_pulse_search, tint = Muted)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (query.isNotEmpty()) {
                    PulseIconButton(stringResource(R.string.clear_search), { feedback(); change("") },
                        Modifier.testTag("clear-library-search")) { PulseIcon(R.drawable.ic_pulse_clear) }
                }
            }
        })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryCategories(order: LibraryOrder, sort: (LibraryOrder) -> Unit) {
    val feedback = playerHaptic()
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup().padding(bottom = Pulse.smallSpace),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (category in LibraryOrder.entries) {
            val active = category == order
            val shape = CardShape
            val label = if (category == LibraryOrder.TITLE) R.string.tracks else category.label()
            Box(
                Modifier.heightIn(min = Pulse.touchTarget).clip(shape).background(if (active) Accent.copy(alpha = .10f) else Panel)
                    .border(Pulse.hairline, if (active) Accent.copy(alpha = .36f) else Color.Transparent, shape)
                    .testTag("library-category-${category.name}").selectable(active, role = Role.Tab) {
                        feedback()
                        sort(category)
                    }.padding(horizontal = 12.dp, vertical = Pulse.smallSpace),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(label), color = if (active) Accent else Ink, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun LibraryTrackRow(
    track: Track,
    active: Boolean,
    playing: Boolean,
    liked: Boolean,
    enabled: Boolean,
    play: () -> Unit,
    favorite: () -> Unit,
    playlist: () -> Unit,
    enqueue: () -> Unit
) {
    val currentTrackLabel = stringResource(R.string.current_track)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(CardShape)
        .background(if (active) Accent.copy(alpha = .08f) else Panel)
        .testTag("track:" + track.uri).clickable(enabled = enabled, onClick = play).padding(start = Pulse.smallSpace, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp)) {
            Cover(track.uri, track.artwork, Modifier.fillMaxSize())
            if (active) Box(Modifier.align(Alignment.BottomEnd).clip(CardShape).background(Background)
                .padding(3.dp)) {
                PlayingIndicator(playing, Modifier.clearAndSetSemantics { contentDescription = currentTrackLabel })
            }
        }
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (active) Accent else Ink,
                style = MaterialTheme.typography.bodyMedium)
            Text(track.artist.ifBlank { stringResource(R.string.unknown_artist) }, color = Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        MoreMenu(R.string.more, R.drawable.ic_pulse_more) { close ->
            MenuAction(if (liked) R.string.remove_favorite else R.string.add_favorite, close, action = favorite)
            MenuAction(R.string.add_to_playlist, close, action = playlist)
            MenuAction(R.string.add_to_queue, close, enabled, enqueue)
        }
    }
}
