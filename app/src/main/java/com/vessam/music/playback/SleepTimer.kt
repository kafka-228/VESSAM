package com.vessam.music.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val MAX_SLEEP_SECONDS = 180 * 60

internal object SleepTimerStatus {
    private val current = MutableStateFlow<Long?>(null)
    val deadline = current.asStateFlow()

    fun publish(deadlineMs: Long?) { current.value = deadlineMs }
}

/** All operations run on the player application looper. The deadline uses elapsed realtime, not the wall clock. */
internal class SleepTimer(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val publish: (Long?) -> Unit,
    private val onExpired: () -> Unit,
    private val wait: suspend (Long) -> Unit = { delay(it) }
) {
    private var countdown: Job? = null

    fun schedule(seconds: Int) {
        require(seconds in 1..MAX_SLEEP_SECONDS)
        countdown?.cancel()
        val end = now() + seconds * 1000L
        publish(end)
        countdown = scope.launch {
            var remaining = end - now()
            while (remaining > 0) {
                wait(remaining)
                remaining = end - now()
            }
            countdown = null
            publish(null)
            onExpired()
        }
    }

    fun cancel() {
        countdown?.cancel()
        countdown = null
        publish(null)
    }
}

internal fun secondsRemaining(deadlineMs: Long, nowMs: Long): Long =
    (deadlineMs - nowMs).coerceAtLeast(0).let { remaining -> (remaining + 999) / 1000 }
