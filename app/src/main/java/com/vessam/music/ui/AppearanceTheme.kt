package com.vessam.music.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.vessam.music.appearance.Appearance
import com.vessam.music.appearance.blendRgb
import com.vessam.music.appearance.contrast
import com.vessam.music.appearance.readableAccent

private data class Palette(val accent: Color, val surface: Color, val background: Color, val text: Color, val muted: Color)

private val defaultAppearance = Appearance(accent = Pulse.AccentRgb, background = Pulse.BackgroundRgb)
internal val LocalAppearance = staticCompositionLocalOf { defaultAppearance }
private val LocalPalette = staticCompositionLocalOf { palette(defaultAppearance) }
internal val Accent @Composable get() = LocalPalette.current.accent
internal val Panel @Composable get() = LocalPalette.current.surface
internal val Background @Composable get() = LocalPalette.current.background
internal val Ink @Composable get() = LocalPalette.current.text
internal val Muted @Composable get() = LocalPalette.current.muted
internal val CardShape @Composable get() = RoundedCornerShape(LocalAppearance.current.corner.dp)

internal fun rgbColor(rgb: Int) = Color(rgb or 0xff000000.toInt())

private fun palette(appearance: Appearance): Palette {
    val base = appearance.background
    val isLight = contrast(0, base) >= contrast(0xFFFFFF, base)
    val ink = if (isLight) 0x13161C else Pulse.TextRgb
    val opaqueSurface = if (base == Pulse.BackgroundRgb) Pulse.SurfaceRgb else blendRgb(base, ink, .055f)
    val surface = blendRgb(base, opaqueSurface, appearance.panelOpacity)
    val ideal = if (isLight) 0 else 0xFFFFFF
    val shade = if (contrast(ideal, surface) >= 4.5) surface else base
    val foreground = readableAccent(ink, base, shade)
    val secondary = readableAccent(if (base == Pulse.BackgroundRgb) Pulse.MutedRgb else blendRgb(ink, base, .42f), base, shade)
    return Palette(rgbColor(readableAccent(appearance.accent, base, shade)), rgbColor(shade), rgbColor(base),
        rgbColor(foreground), rgbColor(secondary))
}

@Composable
internal fun VessamTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val palette = remember(appearance) { palette(appearance) }
    val shape = remember(appearance.corner) { RoundedCornerShape(appearance.corner.dp) }
    val isLight = contrast(0, appearance.background) >= contrast(0xFFFFFF, appearance.background)
    val base = if (isLight) lightColorScheme() else darkColorScheme()
    val onAccent = if (palette.accent.luminance() >= .179f) Color.Black else Color.White
    val colors = base.copy(
        primary = palette.accent, onPrimary = onAccent, surfaceTint = palette.accent,
        background = palette.background, onBackground = palette.text,
        surface = palette.surface, onSurface = palette.text, onSurfaceVariant = palette.muted,
        surfaceVariant = palette.surface, surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface, surfaceContainerHighest = palette.surface,
        secondary = palette.accent, secondaryContainer = palette.surface, onSecondaryContainer = palette.text,
        outline = palette.muted
    )
    CompositionLocalProvider(LocalAppearance provides appearance, LocalPalette provides palette) {
        MaterialTheme(colors, typography = PulseTypography, shapes = Shapes(extraSmall = shape, small = shape, medium = shape, large = shape,
            extraLarge = shape), content = content)
    }
}
