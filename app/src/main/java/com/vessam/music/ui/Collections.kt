package com.vessam.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

@Composable
internal fun MoreMenu(
    label: Int,
    pulseIcon: Int? = null,
    modifier: Modifier = Modifier,
    actions: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(label)
    Box {
        if (pulseIcon != null) {
            PulseIconButton(description, { open = true }, modifier) { PulseIcon(pulseIcon) }
            DropdownMenu(open, { open = false }, shape = CardShape, containerColor = Panel) { actions { open = false } }
        } else {
            IconButton({ open = true }, modifier.semantics { contentDescription = description }) {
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
