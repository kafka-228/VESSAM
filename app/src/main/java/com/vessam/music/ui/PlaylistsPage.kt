package com.vessam.music.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.appearance.motionDuration
import com.vessam.music.library.Playlist
import com.vessam.music.library.Track

@Composable
internal fun PlaylistsPage(model: MusicViewModel, connected: Boolean) {
    val lists by model.playlists.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = lists.find { it.id == selectedId }
    var create by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    val feedback = playerHaptic()
    val duration = motionDuration(Pulse.FastMotionMs, LocalAppearance.current.motion)

    BackHandler(enabled = selected != null) { selectedId = null }
    AnimatedContent(selected, Modifier.fillMaxSize(), contentKey = { it?.id },
        transitionSpec = { fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)) },
        label = "Playlist selection") { displayed ->
        Column(Modifier.fillMaxSize()) {
            if (displayed == null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PageTitle(R.string.playlists) }
                    PulseIconButton(stringResource(R.string.new_playlist), { feedback(); create = true },
                        Modifier.testTag("create-playlist")) { PulseIcon(R.drawable.ic_pulse_add, tint = Accent) }
                }
                if (lists.isEmpty()) PlaylistMessage(R.string.playlists_empty)
                else LazyColumn(contentPadding = PaddingValues(vertical = Pulse.smallSpace),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(lists, key = { it.id }) { list ->
                        Row(Modifier.fillMaxWidth().clip(CardShape).background(Panel),
                            verticalAlignment = Alignment.CenterVertically) {
                            PlaylistLink(list, { feedback(); selectedId = list.id }, Modifier.weight(1f))
                            PlaylistActions(list, rename = { renameId = list.id }, delete = { deleteId = list.id })
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PulseIconButton(stringResource(R.string.back), { feedback(); selectedId = null },
                        Modifier.testTag("close-playlist")) { PulseIcon(R.drawable.ic_pulse_back) }
                    Text(displayed.name, Modifier.weight(1f).padding(vertical = Pulse.smallSpace)
                        .semantics { heading() }.testTag("playlist-title"),
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineMedium)
                    PlaylistActions(displayed, rename = { renameId = displayed.id }, delete = { deleteId = displayed.id })
                }
                PlaylistTracks(displayed.id, model, connected)
            }
        }
    }

    if (create) PlaylistNameDialog(R.string.new_playlist, "", { create = false }) { model.createPlaylist(it) }
    lists.find { it.id == renameId }?.let { list ->
        PlaylistNameDialog(R.string.rename, list.name, { renameId = null }) { model.renamePlaylist(list.id, it) }
    }
    lists.find { it.id == deleteId }?.let { list ->
        AlertDialog(onDismissRequest = { deleteId = null }, shape = CardShape, containerColor = Panel,
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_playlist, list.name), maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                PulseButton(stringResource(R.string.delete), {
                    feedback()
                    model.deletePlaylist(list.id)
                    deleteId = null
                }, Modifier.testTag("confirm-delete-playlist"))
            },
            dismissButton = { TextButton({ deleteId = null }, Modifier.testTag("cancel-delete-playlist")) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun PlaylistActions(list: Playlist, rename: () -> Unit, delete: () -> Unit) {
    MoreMenu(R.string.list_actions, R.drawable.ic_pulse_more, Modifier.testTag("playlist-actions-${list.id}")) { close ->
        MenuAction(R.string.rename, close, action = rename)
        MenuAction(R.string.delete, close, action = delete)
    }
}

@Composable
private fun PlaylistTracks(playlistId: Long, model: MusicViewModel, connected: Boolean) {
    val entries by remember(playlistId) { model.entries(playlistId) }.collectAsStateWithLifecycle(emptyList())
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val byUri = remember(catalog.tracks) { catalog.tracks.associateBy { it.uri } }
    val playable = remember(entries, byUri) { entries.mapNotNull { byUri[it.uri] } }
    val feedback = playerHaptic()

    if (entries.isEmpty()) PlaylistMessage(R.string.playlist_empty)
    else LazyColumn(contentPadding = PaddingValues(vertical = Pulse.smallSpace),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(entries, key = { it.id }) { entry ->
            val track = byUri[entry.uri]
            Row(Modifier.fillMaxWidth().clip(CardShape).background(Panel).testTag("playlist-track-${entry.id}"),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = Pulse.touchTarget).clickable(enabled = connected && track != null) {
                    if (track != null) { feedback(); model.play(track, playable) }
                }.padding(Pulse.smallSpace), horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (track != null) Cover(track.uri, track.artwork, Modifier.size(40.dp))
                    else PlaylistGlyph(Modifier.size(40.dp), tint = Muted)
                    Column(Modifier.weight(1f)) {
                        Text(track?.title ?: entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        Text(track?.artist ?: stringResource(R.string.unavailable), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                MoreMenu(R.string.more, R.drawable.ic_pulse_more, Modifier.testTag("playlist-track-actions-${entry.id}")) { close ->
                    MenuAction(R.string.add_to_queue, close, connected && track != null) {
                        if (track != null) model.enqueue(track)
                    }
                    MenuAction(R.string.remove_track, close) { model.removeFromPlaylist(entry.id) }
                }
            }
        }
    }
}

@Composable
internal fun AddToPlaylist(model: MusicViewModel, track: Track, close: () -> Unit) {
    val playlists by model.playlists.collectAsStateWithLifecycle()
    var create by rememberSaveable { mutableStateOf(false) }
    val feedback = playerHaptic()
    if (create) PlaylistNameDialog(R.string.new_playlist, "", close) { model.createPlaylist(it, track) }
    else AlertDialog(
        onDismissRequest = close, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                Text(track.title, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (playlists.isEmpty()) Text(stringResource(R.string.playlists_empty), color = Muted)
                else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(playlists, key = { it.id }) { list ->
                        PlaylistLink(list, {
                            feedback()
                            model.addToPlaylist(list.id, track)
                            close()
                        }, Modifier.fillMaxWidth().background(Background, CardShape), tag = "pick-playlist-${list.id}")
                    }
                }
            }
        },
        confirmButton = { PulseButton(stringResource(R.string.new_playlist), { feedback(); create = true }) },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun PlaylistLink(list: Playlist, open: () -> Unit, modifier: Modifier = Modifier, tag: String = "open-playlist-${list.id}") {
    Row(modifier.heightIn(min = Pulse.touchTarget).clip(CardShape)
        .testTag(tag).clickable(role = Role.Button, onClick = open).padding(Pulse.smallSpace),
        horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace), verticalAlignment = Alignment.CenterVertically) {
        PlaylistGlyph(Modifier.size(40.dp))
        Text(list.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun PlaylistMessage(@StringRes message: Int) {
    Row(Modifier.fillMaxWidth().padding(top = Pulse.smallSpace).clip(CardShape).background(Panel).padding(Pulse.space),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
        PlaylistGlyph(Modifier.size(40.dp))
        Text(stringResource(message), Modifier.weight(1f), color = Muted)
    }
}

@Composable
private fun PlaylistGlyph(modifier: Modifier = Modifier, tint: Color = Accent) {
    Box(modifier.clip(CardShape).background(tint.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
        PulseIcon(R.drawable.ic_pulse_playlists, tint = tint)
    }
}

@Composable
private fun PlaylistNameDialog(@StringRes title: Int, initial: String, close: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val feedback = playerHaptic()
    val confirm = {
        if (name.isNotBlank()) {
            feedback()
            save(name.trim())
            close()
        }
    }
    AlertDialog(onDismissRequest = close, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(title)) },
        text = {
            val label = stringResource(R.string.playlist_name)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, color = Muted, style = MaterialTheme.typography.labelMedium)
                BasicTextField(name, { name = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().clip(CardShape).background(Background)
                        .border(Pulse.hairline, Muted.copy(alpha = .42f), CardShape)
                        .testTag("playlist-name").semantics { contentDescription = label },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().heightIn(min = Pulse.touchTarget).padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart) { field() }
                    })
            }
        },
        confirmButton = { PulseButton(stringResource(R.string.save), confirm, Modifier.testTag("save-playlist"), enabled = name.isNotBlank()) },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}
