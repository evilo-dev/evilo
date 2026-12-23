package crow.evilo.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReadingStatsScreen(
    library: MediaLibraryStore,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val stats by remember(library) { library.readingStats(90) }.collectAsState(emptyList())
    val today = remember { Clock.System.now().toEpochMilliseconds().libraryDay() }
    val summary = remember(stats, today) { summarizeReadingStats(stats, today, recentDayCount = 14) }
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    AnimatedContent(
        targetState = stats.isEmpty(),
        modifier = modifier.fillMaxSize(),
        label = "stats-phase",
        transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
    ) { empty ->
        if (empty) {
            Box(Modifier.fillMaxSize().padding(EviloLayout.PagePadding), contentAlignment = Alignment.Center) {
                EviloEmptyState(
                    icon = EviloIcons.BarChart,
                    title = stringResource(Res.string.stats_title),
                    description = stringResource(Res.string.stats_empty),
                )
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
                LazyColumn(
                    modifier = Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize(),
                    contentPadding = PaddingValues(padding),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                ) {
                    item(key = "stats-overview") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                            ) {
                                StatKpiCard(
                                    label = stringResource(Res.string.stats_total_time),
                                    value = formatStatDuration(summary.totalDurationMillis),
                                    modifier = Modifier.weight(1f),
                                )
                                StatKpiCard(
                                    label = stringResource(Res.string.stats_chapters_finished),
                                    value = summary.totalChapters.toString(),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                            ) {
                                StatKpiCard(
                                    label = stringResource(Res.string.stats_active_days),
                                    value = summary.activeDays.toString(),
                                    modifier = Modifier.weight(1f),
                                )
                                StatKpiCard(
                                    label = stringResource(Res.string.stats_sessions),
                                    value = summary.totalSessions.toString(),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    if (summary.byKind.isNotEmpty()) {
                        item(key = "stats-by-kind") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = colors.surface,
                                border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                                    Text(stringResource(Res.string.stats_by_kind), style = MaterialTheme.typography.titleMedium)
                                    summary.byKind.forEachIndexed { index, item ->
                                        if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                        ) {
                                            Icon(EviloIcons.kind(item.kind), null, tint = colors.primary)
                                            Column(Modifier.weight(1f)) {
                                                Text(mediaKindLabel(item.kind), style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    stringResource(
                                                        Res.string.stats_kind_detail,
                                                        formatStatDuration(item.durationMillis),
                                                        item.chaptersCompleted,
                                                        item.sessionsCount,
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (summary.recentDays.isNotEmpty()) {
                        item(key = "stats-recent-days") {
                            val maxDuration = summary.recentDays.maxOfOrNull { it.durationMillis }.let { if (it == null || it <= 0L) 1L else it }
                            var barsRevealed by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) { barsRevealed = true }
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = colors.surface,
                                border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                                    Text(stringResource(Res.string.stats_recent_14_days), style = MaterialTheme.typography.titleMedium)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(128.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        summary.recentDays.forEach { day ->
                                            val fraction = (day.durationMillis.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
                                            val targetHeight = if (barsRevealed && day.durationMillis > 0L) (fraction * 96f).coerceAtLeast(6f).dp else 2.dp
                                            val animatedHeight by animateDpAsState(
                                                targetValue = targetHeight,
                                                animationSpec = EviloMotion.spatialSpec(),
                                                label = "stats-bar-${day.day}",
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Bottom,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.7f)
                                                        .height(animatedHeight)
                                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                        .background(if (day.durationMillis > 0L) colors.primary else colors.outlineVariant),
                                                )
                                                Text(
                                                    text = day.day.takeLast(2),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "stats-clear") {
                        OutlinedButton(
                            enabled = enabled && !clearing,
                            onClick = { confirmClear = true },
                        ) {
                            Icon(EviloIcons.Delete, null)
                            Text(stringResource(Res.string.stats_clear), Modifier.padding(start = EviloSpacing.Small))
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { if (!clearing) confirmClear = false },
            title = { Text(stringResource(Res.string.stats_clear)) },
            text = { Text(stringResource(Res.string.stats_clear_confirm)) },
            confirmButton = {
                Button(
                    enabled = !clearing,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                    onClick = {
                        clearing = true
                        scope.launch {
                            try {
                                library.clearReadingStats()
                                confirmClear = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                confirmClear = false
                            } finally {
                                clearing = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.stats_clear))
                }
            },
            dismissButton = {
                TextButton(enabled = !clearing, onClick = { confirmClear = false }) {
                    Text(stringResource(Res.string.my_cancel))
                }
            },
        )
    }
}

@Composable
private fun StatKpiCard(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            EviloAnimatedText(value, style = MaterialTheme.typography.headlineSmall, label = "stats-kpi-$label")
        }
    }
}

@Composable
internal fun formatStatDuration(durationMillis: Long): String {
    val totalSeconds = (durationMillis.coerceAtLeast(0L) / 1000L)
    val totalMinutes = totalSeconds / 60L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L -> stringResource(Res.string.stats_duration_hours_minutes, hours, minutes)
        totalMinutes > 0L -> stringResource(Res.string.stats_duration_minutes, totalMinutes)
        else -> stringResource(Res.string.stats_duration_seconds, totalSeconds)
    }
}
