package com.vessam.music.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.vessam.music.R

@Composable
internal fun PulseHeader(@StringRes title: Int, close: () -> Unit, modifier: Modifier = Modifier,
                         actions: @Composable RowScope.() -> Unit = {}) {
    val haptic = playerHaptic()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PulseIconButton(stringResource(R.string.back), { haptic(); close() }, modifier) {
            PulseIcon(R.drawable.ic_pulse_back)
        }
        Box(Modifier.weight(1f).semantics { heading() }) { PageTitle(title) }
        actions()
    }
}

@Composable
internal fun PulseSection(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(CardShape).background(Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable
internal fun PulseChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = if (selected) Accent else Ink
) {
    val feedback = playerHaptic()
    val shape = CardShape
    Box(modifier.heightIn(min = Pulse.touchTarget).clip(shape).background(if (selected) Accent.copy(alpha = .11f) else Panel)
        .border(Pulse.hairline, if (selected) Accent.copy(alpha = .45f) else Muted.copy(alpha = .24f), shape)
        .selectable(selected, role = Role.Tab) { feedback(); onClick() }
        .padding(horizontal = 10.dp, vertical = Pulse.smallSpace), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PulseToggleRow(label: String, checked: Boolean, change: (Boolean) -> Unit,
                            modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = Pulse.touchTarget),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (enabled) Ink else Muted)
        Switch(checked, change, modifier.semantics { contentDescription = label }, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PulseSlider(
    value: Float,
    change: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val accent = Accent
    val inactive = Muted.copy(alpha = .32f)
    Slider(value, change, modifier.fillMaxWidth().heightIn(min = Pulse.touchTarget),
        valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(12.dp).clip(CircleShape).background(accent)) },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(Pulse.touchTarget)) {
                val line = 3.dp.toPx()
                val y = (size.height - line) / 2
                val corner = CornerRadius(line / 2)
                drawRoundRect(inactive, topLeft = Offset(0f, y), size = Size(size.width, line), cornerRadius = corner)
                val width = valueRange.endInclusive - valueRange.start
                val fraction = if (width > 0) ((state.value - valueRange.start) / width).coerceIn(0f, 1f) else 0f
                val progress = size.width * fraction
                val start = if (layoutDirection == LayoutDirection.Rtl) size.width - progress else 0f
                drawRoundRect(accent, topLeft = Offset(start, y), size = Size(progress, line), cornerRadius = corner)
            }
        })
}
