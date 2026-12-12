package com.vessam.music.visualizer

enum class VisualizerMode { SPECTRUM, WAVE, CIRCLE, PARTICLES, PULSE }
enum class VisualizerColor { MINT, MAGENTA, BLUE, GOLD }

data class VisualizerSettings(
    val mode: VisualizerMode = VisualizerMode.SPECTRUM,
    val color: VisualizerColor = VisualizerColor.MINT,
    val sensitivity: Float = 1f,
    val intensity: Float = .75f
)
