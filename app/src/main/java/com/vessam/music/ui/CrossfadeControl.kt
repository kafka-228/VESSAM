package com.vessam.music.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.playback.MAX_CROSSFADE_SECONDS
import kotlin.math.roundToInt

@Composable
internal fun CrossfadeControl(model: MusicViewModel) {
    val seconds by model.crossfadeSeconds.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val feedback = playerHaptic()
    val title = stringResource(R.string.crossfade)
    TextButton(onClick = { feedback(); selected = seconds; open = true }, modifier = Modifier.testTag("open-crossfade")) {
        Text(if (seconds == 0) title else stringResource(R.string.crossfade_active, seconds))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column {
                Text(if (selected == 0) stringResource(R.string.crossfade_off)
                    else stringResource(R.string.crossfade_seconds, selected), color = Accent)
                Slider(selected.toFloat(), { selected = it.roundToInt() },
                    valueRange = 0f..MAX_CROSSFADE_SECONDS.toFloat(), steps = MAX_CROSSFADE_SECONDS - 1,
                    modifier = Modifier.fillMaxWidth().testTag("crossfade-duration").semantics { contentDescription = title })
            }
        },
        confirmButton = {
            TextButton({ feedback(); model.setCrossfade(selected); open = false },
                Modifier.testTag("save-crossfade")) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } }
    )
}
