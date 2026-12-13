package com.vessam.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport
import com.vessam.music.lyrics.Lyrics
import kotlinx.coroutines.flow.map

@Composable
internal fun LyricsPage(model: MusicViewModel, playback: Transport, back: () -> Unit) {
    val id = playback.id ?: return
    var importingTrack by rememberSaveable { mutableStateOf<String?>(null) }
    var folderTrack by rememberSaveable { mutableStateOf<String?>(null) }
    var errorTrack by rememberSaveable { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = importingTrack
        importingTrack = null
        if (uri != null && target != null) {
            model.importLyrics(target, uri, folder = false) { success -> errorTrack = target.takeUnless { success } }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val target = folderTrack
        folderTrack = null
        if (uri != null && target != null) {
            model.importLyrics(target, uri, folder = true) { success -> errorTrack = target.takeUnless { success } }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = Pulse.space).testTag("lyrics-page")) {
        PulseHeader(R.string.lyrics, back, Modifier.testTag("close-lyrics")) {
            PulseIconButton(stringResource(R.string.lyrics_import), {
                importingTrack = id
                importer.launch(arrayOf("*/*"))
            }, Modifier.testTag("import-lyrics")) { PulseIcon(R.drawable.ic_pulse_import) }
            PulseIconButton(stringResource(R.string.lyrics_folder), {
                folderTrack = id
                folderPicker.launch(null)
            }, Modifier.testTag("link-lyrics-folder")) { PulseIcon(R.drawable.ic_pulse_folder) }
        }
        Text(playback.title, Modifier.padding(bottom = Pulse.smallSpace),
            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (errorTrack == id) Text(stringResource(R.string.lyrics_error), color = MaterialTheme.colorScheme.error)

        key(id) {
            val source = remember(model, id) { model.lyrics.observe(id).map { LyricLoad(loading = false, document = it) } }
            val result by source.collectAsStateWithLifecycle(LyricLoad(loading = true, document = null))
            val document = result.document
            when {
                result.loading -> Text(stringResource(R.string.lyrics_loading), color = Muted)
                document == null -> PulseSection { Text(stringResource(R.string.lyrics_empty), color = Muted) }
                else -> LyricSheet(model, playback, document)
            }
        }
    }
}

private data class LyricLoad(val loading: Boolean, val document: Lyrics?)

@Composable
private fun ColumnScope.LyricSheet(model: MusicViewModel, playback: Transport, document: Lyrics) {
    val id = requireNotNull(playback.id)
    val list = key(document) { rememberLazyListState() }
    val feedback = playerHaptic()
    val delayFlow = remember(model, id) { model.lyrics.observeDelay(id) }
    val delay = delayFlow.collectAsStateWithLifecycle(0)
    val position = if (document.synchronized) playbackPosition(playback, model, intervalMs = 100) else null
    val current by remember(document, position, delay) {
        derivedStateOf { position?.let { document.activeLine(it.value, delay.value) } ?: -1 }
    }
    if (document.synchronized) {
        val delayMs = delay.value
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.lyrics_delay, delayMs), Modifier.weight(1f), color = Muted)
            PulseIconButton(stringResource(R.string.lyrics_earlier), { feedback(); model.adjustLyrics(id, -250) },
                Modifier.testTag("lyrics-earlier"), enabled = delayMs > -10000) { PulseIcon(R.drawable.ic_pulse_minus) }
            PulseIconButton(stringResource(R.string.lyrics_later), { feedback(); model.adjustLyrics(id, 250) },
                Modifier.testTag("lyrics-later"), enabled = delayMs < 10000) { PulseIcon(R.drawable.ic_pulse_add) }
        }
        val motion = LocalAppearance.current.motion
        LaunchedEffect(list, current, motion) {
            if (current < 0) return@LaunchedEffect
            val offset = -list.layoutInfo.viewportSize.height / 3
            if (motion > 0) list.animateScrollToItem(current, offset) else list.scrollToItem(current, offset)
        }
    }

    LazyColumn(
        Modifier.weight(1f).fillMaxWidth().testTag("lyric-lines"), state = list,
        contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(document.lines) { index, line ->
            val highlighted = index == current && line.text.isNotBlank()
            val action = if (document.synchronized && line.text.isNotBlank()) {
                Modifier.clickable {
                    feedback()
                    model.seekLyric(id, document.seekPosition(index, delay.value))
                }.semantics { selected = highlighted }
            } else Modifier
            Text(
                line.text,
                Modifier.fillMaxWidth()
                    .then(if (document.synchronized && line.text.isNotBlank()) Modifier.heightIn(min = Pulse.touchTarget) else Modifier)
                    .clip(CardShape).then(if (highlighted) Modifier.background(Panel) else Modifier)
                    .then(action).testTag("lyric-line-$index").padding(horizontal = Pulse.smallSpace, vertical = Pulse.smallSpace),
                color = if (highlighted) Accent else Ink,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}
