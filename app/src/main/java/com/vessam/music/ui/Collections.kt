package com.vessam.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport

@Composable
internal fun MoreMenu(label: Int, modifier: Modifier = Modifier, actions: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PulseIconButton(stringResource(label), { open = true }, modifier) { PulseIcon(R.drawable.ic_pulse_more) }
        DropdownMenu(open, { open = false }, shape = CardShape, containerColor = Panel) { actions { open = false } }
    }
}

@Composable
internal fun MenuAction(label: Int, close: () -> Unit, enabled: Boolean = true, action: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, enabled = enabled, onClick = {
        close()
        action()
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QueuePage(model: MusicViewModel, state: Transport) {
    val items by model.queue.collectAsStateWithLifecycle()
    if (items.isEmpty()) {
        PulseSection { Text(stringResource(R.string.queue_empty), color = Muted) }
        return
    }
    val feedback = playerHaptic()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PulseChoice(stringResource(R.string.shuffle), state.shuffle, model::shuffle)
        PulseChoice(stringResource(repeatLabel(state.repeat)), state.repeat != Player.REPEAT_MODE_OFF, model::repeatMode)
    }
    LazyColumn(contentPadding = PaddingValues(vertical = Pulse.smallSpace),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(items) { index, item ->
            val active = index == state.currentIndex
            Row(Modifier.fillMaxWidth().clip(CardShape).background(if (active) Accent.copy(alpha = .09f) else Panel),
                verticalAlignment = Alignment.CenterVertically) {
                val title = item.mediaMetadata.title?.toString().orEmpty()
                Box(Modifier.weight(1f).heightIn(min = Pulse.touchTarget).clickable {
                    feedback()
                    model.select(index, item.mediaId)
                }.padding(horizontal = Pulse.smallSpace), contentAlignment = Alignment.CenterStart) {
                    Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (active) Accent else Ink, style = MaterialTheme.typography.bodyMedium)
                }
                MoreMenu(R.string.more) { close ->
                    MenuAction(R.string.move_up, close, index > 0) { model.move(index, item.mediaId, index - 1) }
                    MenuAction(R.string.move_down, close, index < items.lastIndex) { model.move(index, item.mediaId, index + 1) }
                    MenuAction(R.string.remove_track, close) { model.remove(index, item.mediaId) }
                }
            }
        }
    }
}
