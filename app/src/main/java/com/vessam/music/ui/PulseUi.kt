package com.vessam.music.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessam.music.R
import com.vessam.music.appearance.motionDuration

internal object Pulse {
    const val BackgroundRgb = 0x08090C
    const val SurfaceRgb = 0x151C23
    const val AccentRgb = 0x80FFE1
    const val TextRgb = 0xF4F6F8
    const val MutedRgb = 0x9299A6
    val space = 16.dp
    val smallSpace = 8.dp
    val hairline = 1.dp
    val touchTarget = 48.dp
    val iconSize = 24.dp
    const val FastMotionMs = 120
    const val PageMotionMs = 180
}

private fun pulseText(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = tracking.sp, platformStyle = PlatformTextStyle(includeFontPadding = false))

internal val PulseTypography = Typography(
    displayLarge = pulseText(28, 34, FontWeight.Bold),
    displayMedium = pulseText(26, 32, FontWeight.Bold),
    displaySmall = pulseText(24, 30, FontWeight.Bold),
    headlineLarge = pulseText(28, 34, FontWeight.Bold),
    headlineMedium = pulseText(26, 32, FontWeight.SemiBold),
    headlineSmall = pulseText(24, 30, FontWeight.SemiBold),
    titleLarge = pulseText(18, 24, FontWeight.SemiBold),
    titleMedium = pulseText(16, 22, FontWeight.SemiBold),
    titleSmall = pulseText(14, 20, FontWeight.SemiBold),
    bodyLarge = pulseText(16, 24),
    bodyMedium = pulseText(14, 20),
    bodySmall = pulseText(12, 16),
    labelLarge = pulseText(14, 20, FontWeight.Medium),
    labelMedium = pulseText(13, 18, FontWeight.Medium),
    labelSmall = pulseText(12, 16, FontWeight.Medium, .1)
)

@Composable
internal fun PageTitle(@StringRes title: Int) {
    Text(stringResource(title), color = Ink, style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.fillMaxWidth().padding(vertical = Pulse.smallSpace).testTag("page-title"))
}

@Composable
internal fun PulseButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null
) {
    val fill = if (enabled) Accent else Panel
    val foreground = if (enabled) MaterialTheme.colorScheme.onPrimary else Muted
    Row(modifier.heightIn(min = Pulse.touchTarget).clip(CardShape).background(fill)
        .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
        .padding(horizontal = Pulse.space, vertical = Pulse.smallSpace),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) {
            PulseIcon(icon, tint = foreground)
            Spacer(Modifier.width(Pulse.smallSpace))
        }
        Text(label, color = foreground, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun PulseIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalAppearance.current.motion
    val scale by animateFloatAsState(if (pressed) 1f - .12f * motion else 1f,
        tween(motionDuration(Pulse.FastMotionMs, motion)), label = "Pulse button press")
    Box(modifier.sizeIn(minWidth = Pulse.touchTarget, minHeight = Pulse.touchTarget).clip(CircleShape)
        .background(if (pressed) Accent.copy(alpha = .14f) else Color.Transparent)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (enabled) 1f else .38f
        }) { content() }
    }
}

@Composable
internal fun PulseIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, tint: Color = Ink) {
    Icon(painterResource(icon), contentDescription = null, modifier = modifier.size(Pulse.iconSize), tint = tint)
}

private data class PulseDestination(
    @param:StringRes val page: Int,
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int = page
)

private val destinations = listOf(
    PulseDestination(R.string.home, R.drawable.ic_pulse_home),
    PulseDestination(R.string.library, R.drawable.ic_pulse_library),
    PulseDestination(R.string.playlists, R.drawable.ic_pulse_playlists),
    PulseDestination(R.string.settings, R.drawable.ic_pulse_settings, R.string.nav_settings)
)

@Composable
internal fun PulseNavigation(page: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    val labels = destinations.map { stringResource(it.label) }
    val style = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val widestLabel = remember(labels, style, measurer) { labels.maxOf { measurer.measure(it, style).size.width } }
    val density = LocalDensity.current
    val duration = motionDuration(Pulse.FastMotionMs, LocalAppearance.current.motion)
    Column(modifier.fillMaxWidth().background(Panel)) {
        Spacer(Modifier.fillMaxWidth().height(Pulse.hairline).background(Muted.copy(alpha = .24f)))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Pulse.smallSpace)) {
            val showLabels = with(density) { (maxWidth / destinations.size - Pulse.smallSpace).roundToPx() >= widestLabel }
            Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for ((index, destination) in destinations.withIndex()) {
                    val active = page == destination.page
                    val tint by animateColorAsState(if (active) Accent else Muted, tween(duration), label = "Tab icon")
                    val surface by animateColorAsState(if (active) Accent.copy(alpha = .10f) else Panel,
                        tween(duration), label = "Tab surface")
                    val outline by animateColorAsState(Accent.copy(alpha = if (active) .3f else 0f),
                        tween(duration), label = "Tab outline")
                    val shape = CardShape
                    val label = labels[index]
                    Column(Modifier.weight(1f).heightIn(min = Pulse.touchTarget).clip(shape)
                        .background(surface)
                        .border(Pulse.hairline, outline, shape)
                        .selectable(active, role = Role.Tab) { select(destination.page) }
                        .testTag("nav-${destination.page}")
                        .then(if (showLabels) Modifier else Modifier.semantics { contentDescription = label })
                        .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Icon(painterResource(destination.icon), contentDescription = null,
                            modifier = Modifier.size(22.dp), tint = tint)
                        if (showLabels) Text(label, color = if (active) Ink else Muted, style = style,
                            softWrap = false, maxLines = 1)
                    }
                }
            }
        }
    }
}
