package com.vessam.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vessam.music.R
import com.vessam.music.effects.FxQuality

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FxQualityChoices(
    selected: FxQuality,
    effective: FxQuality,
    select: (FxQuality) -> Unit,
    showTitle: Boolean = true
) {
    if (showTitle) Text(stringResource(R.string.fx_quality), color = Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (profile in FxQuality.entries) {
            val title = when (profile) {
                FxQuality.ECONOMY -> R.string.fx_quality_economy
                FxQuality.BALANCED -> R.string.fx_quality_balanced
                FxQuality.MAXIMUM -> R.string.fx_quality_maximum
            }
            PulseChoice(stringResource(title), profile == selected, { select(profile) },
                Modifier.testTag("fx-quality-${profile.name}"))
        }
    }
    if (effective != selected) Text(stringResource(R.string.fx_quality_power_saving), color = Muted)
}
