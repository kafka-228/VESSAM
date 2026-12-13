package com.vessam.music.visualizer

enum class VisualizerMode { SPECTRUM, WAVE, CIRCLE, PARTICLES, PULSE }
enum class PlayerVisualization { CLASSIC, SPECTRUM, ORBIT, ATMOSPHERE, PURE_SOUND }

enum class VisualizerFrameRate(val fps: Int) {
    FPS_30(30), FPS_60(60);

    internal val periodNanos get() = (1_000_000_000L + fps - 1) / fps
    internal val delayMillis get() = (1000L + fps - 1) / fps
}

enum class VisualizerColor { MINT, MAGENTA, BLUE, GOLD }

data class VisualizerSettings(
    val mode: VisualizerMode = VisualizerMode.SPECTRUM,
    val color: VisualizerColor = VisualizerColor.MINT,
    val sensitivity: Float = 1f,
    val intensity: Float = .75f,
    val playerMode: PlayerVisualization = PlayerVisualization.CLASSIC,
    val glow: Float = .35f,
    val opacity: Float = .85f,
    val frameRate: VisualizerFrameRate = VisualizerFrameRate.FPS_30
)
