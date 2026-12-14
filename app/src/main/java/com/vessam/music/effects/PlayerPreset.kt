package com.vessam.music.effects

import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerColorStyle
import com.vessam.music.visualizer.VisualizerMode
import com.vessam.music.visualizer.VisualizerSettings

internal enum class CoverShape { DEFAULT, ROUNDED, CIRCLE, SQUARE }

internal data class PlayerPalette(val accent: Int, val background: Int)

internal data class PlayerLook(
    val palette: PlayerPalette? = null,
    val coverScale: Float = 1f,
    val coverShape: CoverShape = CoverShape.DEFAULT,
    val intensity: Float = 1f
) {
    fun bounded() = copy(
        palette = palette?.let { PlayerPalette(it.accent and 0xffffff, it.background and 0xffffff) },
        coverScale = if (coverScale.isFinite()) coverScale.coerceIn(.55f, 1f) else 1f,
        intensity = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 1f
    )
}

internal data class PlayerPresentation(
    val look: PlayerLook = PlayerLook(),
    val background: LiveBackgroundSettings = LiveBackgroundSettings(),
    val visualizer: VisualizerSettings = VisualizerSettings()
)

internal data class PlayerPreset(val id: String, val name: String, val presentation: PlayerPresentation)

internal val factoryPlayerPresets = listOf(
    PlayerPreset("void", "Void", PlayerPresentation(
        look = PlayerLook(PlayerPalette(0xFFFFFF, 0x000000), .86f, CoverShape.SQUARE, 0f)
    )),
    factoryPreset("cyber", "Cyber", 0x80FFE1, 0x080F16, 0x3597F5, LiveBackgroundMode.AURORA,
        VisualizerMode.SPECTRUM, PlayerVisualization.SPECTRUM, CoverShape.ROUNDED),
    factoryPreset("cosmos", "Cosmos", 0xD1A7FF, 0x10091F, 0x6265F0, LiveBackgroundMode.NEBULA,
        VisualizerMode.CIRCLE, PlayerVisualization.ORBIT, CoverShape.CIRCLE),
    factoryPreset("inferno", "Inferno", 0xFF8D85, 0x1F090D, 0xD13932, LiveBackgroundMode.PULSE,
        VisualizerMode.MIRROR_SPECTRUM, PlayerVisualization.PURE_SOUND, CoverShape.DEFAULT),
    factoryPreset("liquid-gold", "Liquid Gold", 0xFFD48A, 0x1C1109, 0xC58243, LiveBackgroundMode.LIQUID,
        VisualizerMode.WAVE, PlayerVisualization.PURE_SOUND, CoverShape.DEFAULT),
    factoryPreset("ghost", "Ghost", 0xB3DDF8, 0x0B1420, 0x6595B0, LiveBackgroundMode.AURORA,
        VisualizerMode.WAVE, PlayerVisualization.PURE_SOUND, CoverShape.DEFAULT, soft = true)
)

private fun factoryPreset(
    id: String, name: String, accent: Int, base: Int, secondary: Int,
    background: LiveBackgroundMode, mode: VisualizerMode, layout: PlayerVisualization,
    cover: CoverShape, soft: Boolean = false
) = PlayerPreset(id, name, PlayerPresentation(
    look = PlayerLook(PlayerPalette(accent, base), coverScale = .92f, coverShape = cover,
        intensity = if (soft) .62f else 1f),
    background = LiveBackgroundSettings(mode = background, palette = BackgroundPalette.CUSTOM,
        colorOne = accent, colorTwo = secondary, speed = if (soft) .55f else 1f),
    visualizer = VisualizerSettings(mode = mode, playerMode = layout, colorStyle = VisualizerColorStyle.DYNAMIC,
        glow = if (soft) .25f else .62f, opacity = if (soft) .58f else .9f)
))
