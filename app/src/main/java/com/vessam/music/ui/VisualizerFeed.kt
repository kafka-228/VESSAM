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
import com.vessam.music.effects.FxQuality
import com.vessam.music.visualizer.SignalAnalysis
import com.vessam.music.visualizer.VisualSignal
import com.vessam.music.visualizer.VisualizerEnvelope
import com.vessam.music.visualizer.VisualizerFrameRate
import com.vessam.music.visualizer.VisualizerSettings
import com.vessam.music.visualizer.playbackCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class VisualizerFrame(val signal: VisualSignal, val opacity: Float = 1f)

internal class VisualizerFeed(val frame: State<VisualizerFrame?>, val waiting: State<Boolean>)

internal data class FxDisplayState(val interactive: Boolean, val powerSaving: Boolean)

@Composable
internal fun rememberFxDisplay(): FxDisplayState {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val owner = LocalLifecycleOwner.current
    fun current() = FxDisplayState(power.isInteractive, power.isPowerSaveMode)
    var state by remember(power) { mutableStateOf(current()) }

    DisposableEffect(context, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state = current()
        }
        owner.lifecycle.addObserver(observer)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { state = current() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        state = current()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    return state
}

@Composable
internal fun rememberVisualizerFeed(
    enabled: Boolean,
    playing: Boolean,
    settings: VisualizerSettings,
    quality: FxQuality,
    interactive: Boolean,
    needsSpectrum: Boolean,
    needsWave: Boolean
): VisualizerFeed {
    val owner = LocalLifecycleOwner.current
    val rate = quality.cap(settings.frameRate)
    val currentSettings by rememberUpdatedState(settings)
    val bands by rememberUpdatedState(if (needsSpectrum) minOf(settings.bands, quality.spectrumBands) else 0)
    val wavePoints by rememberUpdatedState(if (needsWave) quality.wavePoints else 0)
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
                        val envelope = VisualizerEnvelope()
                        var previousFrame = 0L
                        while (true) {
                            val received = withTimeoutOrNull(1600) { capture.frames.receiveCatching() }
                            waiting.value = false
                            if (received == null) {
                                fadeVisualization(frame, rate, currentSettings.release)
                                continue
                            }
                            val audio = received.getOrNull() ?: break
                            val now = System.nanoTime()
                            val elapsed = if (previousFrame == 0L) 1f / rate.fps else (now - previousFrame) / 1e9f
                            previousFrame = now
                            val config = currentSettings
                            val bandCount = bands
                            val pointCount = wavePoints
                            val signal = withContext(Dispatchers.Default) {
                                envelope.apply(analysis.apply(audio, bandCount, pointCount), config, elapsed)
                            }
                            frame.value = VisualizerFrame(signal)
                        }
                    } finally {
                        playbackCapture.close(capture)
                    }
                } else {
                    fadeVisualization(frame, rate, currentSettings.release)
                }
            } finally {
                if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) frame.value = null
            }
        }
    }

    return remember { VisualizerFeed(frame, waiting) }
}

private suspend fun fadeVisualization(frame: MutableState<VisualizerFrame?>, rate: VisualizerFrameRate, release: Float) {
    val last = frame.value ?: return
    val start = System.nanoTime()
    val duration = (release * 1.6f * 1e9f).toLong()
    while (true) {
        delay(rate.delayMillis)
        val fraction = (System.nanoTime() - start).toFloat() / duration
        if (fraction >= 1f) break
        frame.value = last.copy(opacity = last.opacity * (1f - fraction))
    }
    frame.value = null
}
