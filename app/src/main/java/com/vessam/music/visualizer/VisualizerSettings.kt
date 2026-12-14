package com.vessam.music.visualizer

// Existing enum names are also DataStore values.
enum class VisualizerMode {
    SPECTRUM, MIRROR_SPECTRUM, WAVE, CIRCLE, PARTICLES, PULSE;

    internal val usesSpectrum get() = this != WAVE && this != PULSE
}
enum class PlayerVisualization { CLASSIC, SPECTRUM, ORBIT, ATMOSPHERE, PURE_SOUND }

enum class VisualizerFrameRate(val fps: Int) {
    FPS_30(30), FPS_60(60);

    internal val periodNanos get() = (1_000_000_000L + fps - 1) / fps
    internal val delayMillis get() = (1000L + fps - 1) / fps
}

enum class VisualizerColor { MINT, MAGENTA, BLUE, GOLD }

enum class VisualizerColorStyle { SOLID, GRADIENT, DYNAMIC }

internal val visualizerBandCounts = listOf(16, 32, 48, 64, 96, 128)
internal val visualizerThicknessRange = .35f..1f
internal val visualizerAmplitudeRange = .10f..1f
internal val visualizerAttackRange = 0.01f..0.30f
internal val visualizerReleaseRange = .04f..1f

data class VisualizerSettings(
    val mode: VisualizerMode = VisualizerMode.SPECTRUM,
    val color: VisualizerColor = VisualizerColor.MINT,
    val sensitivity: Float = 1f,
    val intensity: Float = .75f,
    val playerMode: PlayerVisualization = PlayerVisualization.CLASSIC,
    val glow: Float = .35f,
    val opacity: Float = .85f,
    val frameRate: VisualizerFrameRate = VisualizerFrameRate.FPS_30,
    val bands: Int = 32,
    val thickness: Float = .75f,
    val spacing: Float = .22f,
    val amplitude: Float = .85f,
    val smoothing: Float = .20f,
    val attack: Float = .06f,
    val release: Float = .20f,
    val rounding: Float = .65f,
    val mirror: Boolean = false,
    val colorStyle: VisualizerColorStyle? = null
)
