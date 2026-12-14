package com.vessam.music.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vessam.music.visualizer.SignalAnalysis
import com.vessam.music.visualizer.VisualSignal
import com.vessam.music.visualizer.VisualizerFrameRate
import com.vessam.music.visualizer.playbackCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class VisualizerFrame(val signal: VisualSignal, val opacity: Float = 1f)

internal class VisualizerFeed(val frame: State<VisualizerFrame?>, val waiting: State<Boolean>)

@Composable
internal fun rememberScreenInteractive(enabled: Boolean): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var interactive by remember(power) { mutableStateOf(power.isInteractive) }

    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        interactive = power.isInteractive
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                interactive = power.isInteractive
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return interactive
}

@Composable
internal fun rememberVisualizerFeed(
    enabled: Boolean,
    playing: Boolean,
    rate: VisualizerFrameRate,
    interactive: Boolean = rememberScreenInteractive(enabled)
): VisualizerFeed {
    val owner = LocalLifecycleOwner.current
    val frame = remember { mutableStateOf<VisualizerFrame?>(null) }
    val waiting = remember { mutableStateOf(true) }

    LaunchedEffect(owner, enabled, interactive, playing, rate) {
        if (!enabled || !interactive) {
            frame.value = null
            waiting.value = true
            return@LaunchedEffect
        }

        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                if (playing) {
                    val capture = playbackCapture.open(rate)
                    waiting.value = frame.value == null
                    try {
                        val analysis = SignalAnalysis()
                        while (true) {
                            val received = withTimeoutOrNull(1600) { capture.frames.receiveCatching() }
                            waiting.value = false
                            if (received == null) {
                                fadeVisualization(frame, rate)
                                continue
                            }
                            val audio = received.getOrNull() ?: break
                            val signal = withContext(Dispatchers.Default) { analysis.apply(audio) }
                            frame.value = VisualizerFrame(signal)
                            delay(rate.delayMillis)
                        }
                    } finally {
                        playbackCapture.close(capture)
                    }
                } else {
                    fadeVisualization(frame, rate)
                }
            } finally {
                if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) frame.value = null
            }
        }
    }

    return remember { VisualizerFeed(frame, waiting) }
}

private suspend fun fadeVisualization(frame: MutableState<VisualizerFrame?>, rate: VisualizerFrameRate) {
    val last = frame.value ?: return
    val start = System.nanoTime()
    val duration = 280_000_000L
    while (true) {
        delay(rate.delayMillis)
        val fraction = (System.nanoTime() - start).toFloat() / duration
        if (fraction >= 1f) break
        frame.value = last.copy(opacity = last.opacity * (1f - fraction))
    }
    frame.value = null
}
