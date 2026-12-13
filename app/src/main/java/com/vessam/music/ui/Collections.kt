package com.vessam.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport
import com.vessam.music.library.Playlist
import com.vessam.music.library.Track

@Composable
internal fun MoreMenu(label: Int, pulseIcon: Int? = null, actions: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(label)
    Box {
        if (pulseIcon != null) {
            PulseIconButton(description, { open = true }) { PulseIcon(pulseIcon) }
            DropdownMenu(open, { open = false }, shape = CardShape, containerColor = Panel) { actions { open = false } }
        } else {
            IconButton({ open = true }, Modifier.semantics { contentDescription = description }) {
                Text("⋮", fontSize = 24.sp)
            }
            DropdownMenu(open, { open = false }) { actions { open = false } }
        }
    }
}

@Composable
internal fun MenuAction(label: Int, close: () -> Unit, enabled: Boolean = true, action: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, enabled = enabled, onClick = {
        close()
        action()
    })
}

@Composable
private fun NameDialog(title: Int, initial: String, close: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true,
            label = { Text(stringResource(R.string.playlist_name)) }) },
        confirmButton = { TextButton({ save(name.trim()); close() }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun AddToPlaylist(model: MusicViewModel, track: Track, close: () -> Unit) {
    val playlists by model.playlists.collectAsStateWithLifecycle()
    var create by rememberSaveable { mutableStateOf(false) }
    if (create) NameDialog(R.string.new_playlist, "", close) { model.createPlaylist(it, track) }
    else AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(playlists, key = { it.id }) { list ->
                    Text(list.name, Modifier.fillMaxWidth().clickable { model.addToPlaylist(list.id, track); close() }.padding(12.dp))
                }
            }
        },
        confirmButton = { TextButton({ create = true }) { Text(stringResource(R.string.new_playlist)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun PlaylistsPage(model: MusicViewModel, connected: Boolean) {
    val lists by model.playlists.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = lists.find { it.id == selectedId }
    var create by rememberSaveable { mutableStateOf(false) }
    var rename by remember { mutableStateOf<Playlist?>(null) }
    var delete by remember { mutableStateOf<Playlist?>(null) }

    if (selected == null) {
        TextButton({ create = true }) { Text(stringResource(R.string.new_playlist)) }
        if (lists.isEmpty()) Text(stringResource(R.string.playlists_empty))
        LazyColumn {
            items(lists, key = { it.id }) { list ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(list.name, Modifier.weight(1f).clickable { selectedId = list.id }.padding(vertical = 14.dp))
                    MoreMenu(R.string.list_actions) { close ->
                        MenuAction(R.string.rename, close) { rename = list }
                        MenuAction(R.string.delete, close) { delete = list }
                    }
                }
            }
        }
    } else {
        BackHandler { selectedId = null }
        TextButton({ selectedId = null }) { Text(stringResource(R.string.back)) }
        Text(selected.name, style = MaterialTheme.typography.headlineSmall)
        val entries by remember(selected.id) { model.entries(selected.id) }.collectAsStateWithLifecycle(emptyList())
        val catalog by model.catalog.collectAsStateWithLifecycle()
        val byUri = remember(catalog.tracks) { catalog.tracks.associateBy { it.uri } }
        val playable = remember(entries, byUri) { entries.mapNotNull { byUri[it.uri] } }
        if (entries.isEmpty()) Text(stringResource(R.string.playlist_empty), Modifier.padding(vertical = 12.dp))
        LazyColumn {
            items(entries, key = { it.id }) { entry ->
                val track = byUri[entry.uri]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(enabled = connected && track != null) {
                        if (track != null) model.play(track, playable)
                    }.padding(vertical = 10.dp)) {
                        Text(track?.title ?: entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track?.artist ?: stringResource(R.string.unavailable), style = MaterialTheme.typography.bodySmall)
                    }
                    MoreMenu(R.string.more) { close ->
                        MenuAction(R.string.add_to_queue, close, connected && track != null) { if (track != null) model.enqueue(track) }
                        MenuAction(R.string.remove_track, close) { model.removeFromPlaylist(entry.id) }
                    }
                }
            }
        }
    }
    if (create) NameDialog(R.string.new_playlist, "", { create = false }) { model.createPlaylist(it) }
    rename?.let { list -> NameDialog(R.string.rename, list.name, { rename = null }) { model.renamePlaylist(list.id, it) } }
    delete?.let { list ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text(stringResource(R.string.delete_playlist, list.name)) },
            confirmButton = { TextButton({ model.deletePlaylist(list.id); delete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ delete = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
internal fun QueuePage(model: MusicViewModel, state: Transport) {
    val items by model.queue.collectAsStateWithLifecycle()
    if (items.isEmpty()) {
        Text(stringResource(R.string.queue_empty), Modifier.padding(vertical = 12.dp))
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(state.shuffle, model::shuffle, { Text(stringResource(R.string.shuffle)) })
        FilterChip(state.repeat != Player.REPEAT_MODE_OFF, model::repeatMode, { Text(stringResource(repeatLabel(state.repeat))) })
    }
    LazyColumn {
        itemsIndexed(items) { index, item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = item.mediaMetadata.title?.toString().orEmpty()
                Text(title, Modifier.weight(1f).clickable { model.select(index, item.mediaId) }.padding(vertical = 13.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (index == state.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                MoreMenu(R.string.more) { close ->
                    MenuAction(R.string.move_up, close, index > 0) { model.move(index, item.mediaId, index - 1) }
                    MenuAction(R.string.move_down, close, index < items.lastIndex) { model.move(index, item.mediaId, index + 1) }
                    MenuAction(R.string.remove_track, close) { model.remove(index, item.mediaId) }
                }
            }
        }
    }
}
