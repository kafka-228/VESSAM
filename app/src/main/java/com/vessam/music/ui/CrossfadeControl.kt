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
import com.vessam.music.R
import com.vessam.music.playback.MAX_CROSSFADE_SECONDS
import kotlin.math.roundToInt

@Composable
internal fun CrossfadePanel(seconds: Int, save: (Int) -> Unit, close: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(seconds) }
    val feedback = playerHaptic()
    val title = stringResource(R.string.crossfade)
    AlertDialog(
        onDismissRequest = close,
        shape = CardShape, containerColor = Panel,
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
            TextButton({ feedback(); save(selected); close() },
                Modifier.testTag("save-crossfade")) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}
