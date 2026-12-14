package com.vessam.music.effects

import com.vessam.music.visualizer.VisualizerFrameRate

internal enum class FxQuality(
    val frameRate: VisualizerFrameRate,
    val spectrumBands: Int,
    val wavePoints: Int,
    val waveLayers: Int,
    val particles: Int,
    val backgroundParticles: Int,
    val colorSteps: Int,
    val backgroundLayers: Int
) {
    ECONOMY(VisualizerFrameRate.FPS_30, 32, 96, 1, 40, 24, 8, 1),
    BALANCED(VisualizerFrameRate.FPS_60, 64, 160, 3, 96, 56, 12, 2),
    MAXIMUM(VisualizerFrameRate.FPS_60, 128, 256, 3, 256, 96, 16, 3);

    fun cap(requested: VisualizerFrameRate) = if (requested.fps < frameRate.fps) requested else frameRate

    fun effective(powerSaving: Boolean) = if (powerSaving) ECONOMY else this
}

/** Allow minor vsync jitter while keeping the long-term deadline on the selected cadence. */
internal class FxFramePacer(private val rate: VisualizerFrameRate) {
    private var previous = Long.MIN_VALUE
    private var next = Long.MIN_VALUE

    fun step(now: Long): Float? {
        if (next != Long.MIN_VALUE && now < next - 500_000L) return null
        val elapsed = if (previous == Long.MIN_VALUE) 1f / rate.fps else (now - previous) / 1e9f
        next = if (next == Long.MIN_VALUE || now - next >= rate.periodNanos)
            now + rate.periodNanos else next + rate.periodNanos
        previous = now
        return elapsed.coerceIn(0f, .08f)
    }
}
