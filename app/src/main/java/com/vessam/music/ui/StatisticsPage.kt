package com.vessam.music.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.library.ListeningRank
import com.vessam.music.library.StatisticsPeriod
import com.vessam.music.library.StatisticsSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val HISTORY_PAGE_SIZE = 40

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatisticsPage(model: MusicViewModel) {
    var period by rememberSaveable { mutableStateOf(StatisticsPeriod.ALL) }
    var limit by rememberSaveable { mutableIntStateOf(HISTORY_PAGE_SIZE) }
    var confirmation by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var resetFailed by remember { mutableStateOf(false) }
    val feedback = playerHaptic()

    Column(Modifier.fillMaxSize().testTag("statistics-page")) {
        FlowRow(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (option in StatisticsPeriod.entries) {
                PulseChoice(stringResource(option.label()), period == option, {
                    if (period != option) {
                        period = option
                        limit = HISTORY_PAGE_SIZE
                    }
                }, Modifier.testTag("stats-period-${option.name}"))
            }
        }
        key(period) {
            val stream = remember(model, period, limit) { model.statistics(period, limit + 1) }
            val summary by stream.collectAsStateWithLifecycle(initialValue = null)
            val snapshot = summary
            if (snapshot == null) {
                Text(stringResource(R.string.statistics_loading), color = Muted)
            } else {
                val title = stringResource(R.string.statistics_unknown_track)
                val zone = ZoneId.systemDefault()
                val formatter = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT) }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        SummaryTotals(snapshot)
                    }
                    if (snapshot.total.plays == 0L && snapshot.total.timeMs == 0L) {
                        item { PulseSection { Text(stringResource(R.string.statistics_empty), color = Muted) } }
                    } else {
                        item { ActivityChart(snapshot, period, zone) }
                        if (snapshot.tracks.isNotEmpty()) item { RankList(R.string.statistics_top_tracks, snapshot.tracks) }
                        if (snapshot.artists.isNotEmpty()) item { RankList(R.string.statistics_top_artists, snapshot.artists) }
                        if (snapshot.albums.isNotEmpty()) item { RankList(R.string.statistics_top_albums, snapshot.albums) }
                        if (snapshot.history.isNotEmpty()) {
                            item { StatisticsHeading(R.string.statistics_history) }
                            items(snapshot.history.take(limit), key = { it.id }) { play ->
                                PulseSection {
                                    Text(play.title.ifBlank { title }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val date = Instant.ofEpochMilli(play.startedAt).atZone(zone).format(formatter)
                                    Text(listOf(play.artist, date).filter(String::isNotBlank).joinToString(" · "),
                                        color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (snapshot.history.size > limit) item {
                                TextButton({ feedback(); limit += HISTORY_PAGE_SIZE }) {
                                    Text(stringResource(R.string.statistics_more))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (resetFailed) Text(stringResource(R.string.statistics_reset_error), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().heightIn(min = Pulse.touchTarget).clip(CardShape).background(Panel)
            .testTag("reset-statistics").clickable(role = Role.Button, enabled = !clearing) {
                feedback()
                confirmation = true
            }.padding(Pulse.smallSpace), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
            PulseIcon(R.drawable.ic_pulse_delete, tint = Muted)
            Text(stringResource(R.string.statistics_reset), color = Muted, style = MaterialTheme.typography.labelMedium)
        }
    }

    if (confirmation) AlertDialog(
        onDismissRequest = { confirmation = false }, shape = CardShape, containerColor = Panel,
        title = { Text(stringResource(R.string.statistics_reset)) },
        text = { Text(stringResource(R.string.statistics_reset_message)) },
        confirmButton = {
            TextButton({
                feedback()
                confirmation = false
                clearing = true
                model.resetStatistics { success ->
                    clearing = false
                    resetFailed = !success
                    if (success) limit = HISTORY_PAGE_SIZE
                }
            }, Modifier.testTag("confirm-reset-statistics")) { Text(stringResource(R.string.statistics_reset)) }
        },
        dismissButton = {
            TextButton({ confirmation = false }, Modifier.testTag("cancel-reset-statistics")) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun SummaryTotals(summary: StatisticsSummary) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val time = DateUtils.formatElapsedTime(summary.total.timeMs / 1000)
        if (maxWidth / scale < 250.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                StatTotal(R.string.statistics_time, time)
                StatTotal(R.string.statistics_plays, summary.total.plays.toString())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
                StatTotal(R.string.statistics_time, time, Modifier.weight(1f))
                StatTotal(R.string.statistics_plays, summary.total.plays.toString(), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatTotal(label: Int, value: String, modifier: Modifier = Modifier) {
    PulseSection(modifier) {
        Text(stringResource(label), color = Muted, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun ActivityChart(summary: StatisticsSummary, period: StatisticsPeriod, zone: ZoneId) {
    val bins = summary.bins
    var selected by rememberSaveable(period, bins.first().start) { mutableIntStateOf(-1) }
    val index = selected.takeIf { it in bins.indices } ?: summary.activity.indices.maxBy { summary.activity[it] }
    val maxDuration = summary.activity.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val dateFormatter = remember(period) {
        DateTimeFormatter.ofPattern(when (period) {
            StatisticsPeriod.DAY -> "HH:mm"
            StatisticsPeriod.WEEK, StatisticsPeriod.MONTH -> "d MMM"
            StatisticsPeriod.YEAR -> "MMM"
            StatisticsPeriod.ALL -> "yyyy"
        })
    }
    val labels = remember(bins, zone, dateFormatter) {
        bins.map { bin ->
            val start = Instant.ofEpochMilli(bin.start).atZone(zone).format(dateFormatter)
            val last = Instant.ofEpochMilli(bin.end - 1).atZone(zone).format(dateFormatter)
            if (period == StatisticsPeriod.ALL && start != last) "$start–$last" else start
        }
    }
    PulseSection(Modifier.testTag("statistics-activity")) {
        StatisticsHeading(R.string.statistics_activity)
        Text(stringResource(R.string.statistics_chart_value, labels[index],
            DateUtils.formatElapsedTime(summary.activity[index] / 1000)), color = Muted)
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = (maxWidth / bins.size).coerceAtLeast(Pulse.touchTarget)
            val state = key(period, bins.first().start) {
                rememberLazyListState(initialFirstVisibleItemIndex = if (width * bins.size > maxWidth) (index - 2).coerceAtLeast(0) else 0)
            }
            LazyRow(Modifier.fillMaxWidth().height(104.dp).selectableGroup(), state = state) {
                items(summary.activity.size) { column ->
                    val duration = summary.activity[column]
                    val label = stringResource(R.string.statistics_chart_value, labels[column], DateUtils.formatElapsedTime(duration / 1000))
                    Box(Modifier.width(width).fillMaxHeight().selectable(column == index, role = Role.Tab) { selected = column }
                        .semantics { contentDescription = label }, contentAlignment = Alignment.BottomCenter) {
                        val barHeight = if (duration == 0L) 2.dp else (104 * (duration.toFloat() / maxDuration)).dp.coerceAtLeast(3.dp)
                        Box(Modifier.fillMaxWidth(.65f).height(barHeight).clip(CardShape)
                            .background(Accent.copy(alpha = if (column == index) 1f else .42f)))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(Pulse.smallSpace)) {
            Text(labels.first(), Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (labels.size > 1) Text(labels.last(), Modifier.weight(1f), color = Muted,
                style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
private fun RankList(heading: Int, entries: List<ListeningRank>) {
    PulseSection {
        StatisticsHeading(heading)
        for (entry in entries) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(entry.label.ifBlank { stringResource(R.string.statistics_unknown_track) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.subtitle.isNotBlank()) Text(entry.subtitle, color = Muted,
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(entry.plays.toString(), color = Accent)
            }
        }
    }
}

@Composable
private fun StatisticsHeading(label: Int) {
    Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
}

private fun StatisticsPeriod.label() = when (this) {
    StatisticsPeriod.DAY -> R.string.statistics_day
    StatisticsPeriod.WEEK -> R.string.statistics_week
    StatisticsPeriod.MONTH -> R.string.statistics_month
    StatisticsPeriod.YEAR -> R.string.statistics_year
    StatisticsPeriod.ALL -> R.string.statistics_all
}
