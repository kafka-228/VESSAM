package com.vessam.music.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

internal val LocalPlayerHaptics = staticCompositionLocalOf { true }

@Composable
internal fun playerHaptic(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalPlayerHaptics.current
    return {
        if (enabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}

@Composable
internal fun PlayingIndicator(playing: Boolean, modifier: Modifier = Modifier) {
    val accent = Accent
    val motion = LocalAppearance.current.motion
    val height = animateFloatAsState(if (playing) 1f else .25f,
        animationSpec = if (motion == 0f) snap() else spring(dampingRatio = 1f - .35f * motion, stiffness = 420f), label = "Playing indicator")
    Canvas(modifier.size(width = 18.dp, height = 16.dp)) {
        val width = size.width / 5
        val radius = CornerRadius(width / 2)
        for (index in 0..2) {
            val peak = when (index) {
                0 -> .54f
                1 -> .95f
                else -> .72f
            }
            val bar = size.height * (.21f + (peak - .21f) * height.value.coerceIn(0f, 1.15f))
            drawRoundRect(accent, Offset(index * 2 * width, size.height - bar), Size(width, bar), radius)
        }
    }
}
