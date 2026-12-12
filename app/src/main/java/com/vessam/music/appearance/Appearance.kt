package com.vessam.music.appearance

import kotlin.math.pow
import kotlin.math.roundToInt

enum class PlayerStyle { ARTWORK, COMPACT }

data class Appearance(
    val accent: Int = 0x80FFE1,
    val background: Int = 0x08090C,
    val glow: Float = .46f,
    val blur: Int = 44,
    val corner: Int = 14,
    val panelOpacity: Float = 1f,
    val motion: Float = 1f,
    val playerStyle: PlayerStyle = PlayerStyle.ARTWORK,
    val artworkColors: Boolean = true
)

enum class BuiltInAppearance(val displayName: String, val value: Appearance) {
    ORIGINAL("VESSAM Original", Appearance()),
    CRIMSON("Crimson", Appearance(accent = 0xFF7784, background = 0x10090D)),
    ABYSS("Abyss", Appearance(accent = 0x80CCFF, background = 0x060E21)),
    AMETHYST("Amethyst", Appearance(accent = 0xD6A4FF, background = 0x11091C)),
    MONOCHROME("Monochrome", Appearance(accent = 0xFFFFFF, background = 0x151515, artworkColors = false)),
    AMOLED("AMOLED", Appearance(background = 0x000000, glow = .2f))
}

data class SavedAppearance(val name: String, val value: Appearance)
data class AppearanceCollection(val active: Appearance = Appearance(), val saved: List<SavedAppearance> = emptyList())

internal fun parseHexColor(text: String): Int? =
    text.trim().removePrefix("#").takeIf { it.length == 6 && it.all { digit -> digit.digitToIntOrNull(16) != null } }
        ?.toIntOrNull(16)

internal fun luminanceOf(rgb: Int): Double {
    fun linear(shift: Int): Double {
        val value = (rgb shr shift and 0xff) / 255.0
        return if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
    }
    return linear(16) * .2126 + linear(8) * .7152 + linear(0) * .0722
}

internal fun contrast(first: Int, second: Int): Double {
    val a = luminanceOf(first)
    val b = luminanceOf(second)
    return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
}

internal fun blendRgb(from: Int, to: Int, fraction: Float): Int {
    fun channel(shift: Int): Int {
        val a = from shr shift and 0xff
        val b = to shr shift and 0xff
        return (a + (b - a) * fraction).roundToInt()
    }
    return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

internal fun readableAccent(accent: Int, background: Int, surface: Int): Int {
    val toward = when {
        minOf(contrast(0xFFFFFF, background), contrast(0xFFFFFF, surface)) >=
            minOf(contrast(0, background), contrast(0, surface)) -> 0xFFFFFF
        else -> 0
    }
    for (step in 0..20) {
        val candidate = blendRgb(accent, toward, step / 20f)
        if (contrast(candidate, background) >= 4.5 && contrast(candidate, surface) >= 4.5) return candidate
    }
    return toward
}

internal fun motionDuration(milliseconds: Int, strength: Float) = (milliseconds * strength).roundToInt()
