package com.vessam.music.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@Composable
internal fun StatisticsPage(model: MusicViewModel) {
    var period by rememberSaveable { mutableStateOf(StatisticsPeriod.ALL) }
    var limit by rememberSaveable { mutableIntStateOf(HISTORY_PAGE_SIZE) }
    var confirmation by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var resetFailed by remember { mutableStateOf(false) }
    val feedback = playerHaptic()

    Column(Modifier.fillMaxSize().testTag("statistics-page")) {
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in StatisticsPeriod.entries) {
                FilterChip(period == option, {
                    if (period != option) {
                        feedback()
                        period = option
                        limit = HISTORY_PAGE_SIZE
                    }
                }, label = { Text(stringResource(option.label())) }, modifier = Modifier.testTag("stats-period-${option.name}"))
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
                        item { Text(stringResource(R.string.statistics_empty), color = Muted) }
                    } else {
                        item { ActivityChart(snapshot, period, zone) }
                        if (snapshot.tracks.isNotEmpty()) item { RankList(R.string.statistics_top_tracks, snapshot.tracks) }
                        if (snapshot.artists.isNotEmpty()) item { RankList(R.string.statistics_top_artists, snapshot.artists) }
                        if (snapshot.albums.isNotEmpty()) item { RankList(R.string.statistics_top_albums, snapshot.albums) }
                        if (snapshot.history.isNotEmpty()) {
                            item { StatisticsHeading(R.string.statistics_history) }
                            items(snapshot.history.take(limit), key = { it.id }) { play ->
                                Column(Modifier.fillMaxWidth().clip(CardShape).background(Panel).padding(12.dp)) {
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
        TextButton({ confirmation = true }, Modifier.testTag("reset-statistics"), enabled = !clearing) {
            Text(stringResource(R.string.statistics_reset))
        }
    }

    if (confirmation) AlertDialog(
        onDismissRequest = { confirmation = false },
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).clip(CardShape).background(Panel).padding(12.dp)) {
            Text(stringResource(R.string.statistics_time), color = Muted)
            Text(DateUtils.formatElapsedTime(summary.total.timeMs / 1000), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).clip(CardShape).background(Panel).padding(12.dp)) {
            Text(stringResource(R.string.statistics_plays), color = Muted)
            Text(summary.total.plays.toString(), style = MaterialTheme.typography.titleLarge)
        }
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
    Column(Modifier.fillMaxWidth().testTag("statistics-activity").clip(CardShape).background(Panel).padding(12.dp)) {
        StatisticsHeading(R.string.statistics_activity)
        Text(stringResource(R.string.statistics_chart_value, labels[index],
            DateUtils.formatElapsedTime(summary.activity[index] / 1000)), color = Muted)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(104.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            summary.activity.forEachIndexed { column, duration ->
                val label = stringResource(R.string.statistics_chart_value, labels[column], DateUtils.formatElapsedTime(duration / 1000))
                Box(Modifier.weight(1f).fillMaxHeight().selectable(column == index, role = Role.Tab) { selected = column }
                    .semantics { contentDescription = label }, contentAlignment = Alignment.BottomCenter) {
                    val barHeight = if (duration == 0L) 2.dp else (104 * (duration.toFloat() / maxDuration)).dp.coerceAtLeast(3.dp)
                    Box(Modifier.fillMaxWidth().height(barHeight).clip(CardShape)
                        .background(Accent.copy(alpha = if (column == index) 1f else .42f)))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels.first(), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (labels.size > 1) Text(labels.last(), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RankList(heading: Int, entries: List<ListeningRank>) {
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
