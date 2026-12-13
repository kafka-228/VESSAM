package com.vessam.music.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.playback.MAX_SLEEP_SECONDS
import com.vessam.music.playback.secondsRemaining
import kotlinx.coroutines.delay

@Composable
internal fun SleepTimerControl(model: MusicViewModel) {
    val deadline by model.sleepDeadline.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableStateOf("30") }
    var error by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    val currentDeadline = deadline
    var remaining by remember(currentDeadline) {
        mutableLongStateOf(currentDeadline?.let { secondsRemaining(it, SystemClock.elapsedRealtime()) } ?: 0)
    }
    LaunchedEffect(owner, currentDeadline) {
        if (currentDeadline != null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val now = SystemClock.elapsedRealtime()
                remaining = secondsRemaining(currentDeadline, now)
                if (remaining > 0) delay(((currentDeadline - now) % 1000).takeIf { it > 0 } ?: 1000)
            } while (remaining > 0)
        }
    }
    val feedback = playerHaptic()
    val title = stringResource(R.string.sleep_timer)
    val countdown = stringResource(R.string.sleep_timer_remaining, playbackTime(remaining * 1000L))
    TextButton({ feedback(); error = false; open = true }, Modifier.testTag("open-sleep-timer")) {
        Text(if (currentDeadline == null) title else countdown)
    }
    if (!open) return

    val entered = minutes.toIntOrNull()?.takeIf { it in 1..MAX_SLEEP_SECONDS / 60 }
    val apply: (Int) -> Unit = { seconds ->
        feedback()
        error = false
        pending = true
        model.setSleepTimer(seconds) { success ->
            pending = false
            if (success) open = false else error = true
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentDeadline != null) Text(countdown, Modifier.testTag("sleep-timer-active"), color = Accent)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (preset in listOf(15, 30, 60)) {
                        FilterChip(minutes.toIntOrNull() == preset, { minutes = preset.toString() },
                            { Text(stringResource(R.string.sleep_minutes_short, preset)) })
                    }
                }
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(3) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.sleep_minutes)) },
                    supportingText = { Text(stringResource(R.string.sleep_minutes_range, MAX_SLEEP_SECONDS / 60)) },
                    modifier = Modifier.fillMaxWidth().testTag("sleep-timer-minutes"))
                if (currentDeadline != null) {
                    TextButton({ apply(0) }, Modifier.testTag("cancel-sleep-timer"), enabled = !pending) {
                        Text(stringResource(R.string.sleep_disable))
                    }
                }
                if (error) Text(stringResource(R.string.sleep_update_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({ entered?.let { apply(it * 60) } }, Modifier.testTag("start-sleep-timer"),
                enabled = entered != null && !pending) {
                Text(stringResource(if (currentDeadline == null) R.string.sleep_start else R.string.sleep_restart))
            }
        },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.back)) } }
    )
}
