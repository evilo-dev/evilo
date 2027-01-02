package crow.evilo.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

internal val READING_STATS_RANGES = listOf(7, 14, 30)

internal fun shouldShowStatsDayLabel(index: Int, totalDays: Int, isToday: Boolean, isSelected: Boolean): Boolean {
    if (totalDays <= 14) return true
    if (isToday || isSelected || index == 0) return true
    return index % 5 == 0
}

@Suppress("DEPRECATION")
@Composable
internal fun ReadingStatsScreen(
    library: MediaLibraryStore,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    todayProvider: () -> String = { Clock.System.now().toEpochMilliseconds().libraryDay() },
) {
    val stats by remember(library) { library.readingStats(90) }.collectAsState(emptyList())
    var today by remember { mutableStateOf(todayProvider()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val latest = todayProvider()
            if (latest != today) today = latest
        }
    }
    var recentDayCount by rememberSaveable { mutableStateOf(14) }
    val summary = remember(stats, today, recentDayCount) { summarizeReadingStats(stats, today, recentDayCount = recentDayCount) }
    val scope = rememberCoroutineScope()
    val toasts = LocalEviloToastState.current
    val clearedMessage = stringResource(Res.string.stats_cleared)
    val clearFailedMessage = stringResource(Res.string.stats_clear_failed)
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var selectedDayKey by rememberSaveable { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val copySummaryLabel = stringResource(Res.string.stats_copy_summary)
    val copiedMessage = stringResource(Res.string.stats_copied)
    val statsTitle = stringResource(Res.string.stats_title)
    val recentDuration = summary.recentDays.sumOf { it.durationMillis }
    val recentActiveDays = summary.recentDays.count { it.durationMillis > 0L || it.chaptersCompleted > 0 }
    val recentChapters = summary.recentDays.sumOf { it.chaptersCompleted }
    val recentSummary = stringResource(
        Res.string.stats_recent_summary,
        recentDayCount,
        formatStatDuration(recentDuration),
        recentActiveDays,
        recentChapters,
    )
    val totalTimeLabel = stringResource(Res.string.stats_total_time)
    val chaptersLabel = stringResource(Res.string.stats_chapters_finished)
    val activeDaysLabel = stringResource(Res.string.stats_active_days)
    val sessionsLabel = stringResource(Res.string.stats_sessions)
    val byKindLabel = stringResource(Res.string.stats_by_kind)
    val kindLines = summary.byKind.map { item ->
        formatStatDuration(item.durationMillis) + " · " + stringResource(
            Res.string.stats_kind_detail, mediaKindLabel(item.kind), item.chaptersCompleted, item.sessionsCount,
        )
    }
    val selectedDaySummary = summary.recentDays.firstOrNull { it.day == selectedDayKey }?.let { day ->
        if (day.durationMillis > 0L || day.chaptersCompleted > 0) {
            stringResource(
                Res.string.stats_day_detail,
                day.day,
                formatStatDuration(day.durationMillis),
                day.chaptersCompleted,
            )
        } else {
            stringResource(Res.string.stats_day_empty, day.day)
        }
    }
    val summaryText = (listOf(
        statsTitle,
        "$totalTimeLabel: ${formatStatDuration(summary.totalDurationMillis)}",
        "$chaptersLabel: ${summary.totalChapters}",
        "$activeDaysLabel: ${summary.activeDays}",
        "$sessionsLabel: ${summary.totalSessions}",
        byKindLabel,
    ) + kindLines + recentSummary + listOfNotNull(selectedDaySummary)).joinToString("\n")
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(recentDayCount, summary.recentDays) {
        if (selectedDayKey != null && summary.recentDays.none { it.day == selectedDayKey }) {
            selectedDayKey = null
        }
    }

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
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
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
                            val selectedDay = summary.recentDays.firstOrNull { it.day == selectedDayKey }
                            val todayLabel = stringResource(Res.string.stats_today)
                            val detailText = when {
                                selectedDay == null -> stringResource(Res.string.stats_tap_bar_hint)
                                selectedDay.durationMillis > 0L || selectedDay.chaptersCompleted > 0 -> {
                                    val dayLabel = if (selectedDay.day == today) "${selectedDay.day} ($todayLabel)" else selectedDay.day
                                    stringResource(
                                        Res.string.stats_day_detail,
                                        dayLabel,
                                        formatStatDuration(selectedDay.durationMillis),
                                        selectedDay.chaptersCompleted,
                                    )
                                }
                                else -> {
                                    val dayLabel = if (selectedDay.day == today) "${selectedDay.day} ($todayLabel)" else selectedDay.day
                                    stringResource(Res.string.stats_day_empty, dayLabel)
                                }
                            }
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = colors.surface,
                                border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                    ) {
                                        EviloAnimatedText(
                                            text = stringResource(Res.string.stats_recent_days, recentDayCount),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                            label = "stats-range-title",
                                        )
                                        EviloAnimatedText(
                                            text = detailText,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (selectedDay != null) colors.primary else colors.onSurfaceVariant,
                                            label = "stats-selected-day",
                                        )
                                    }
                                    EviloSingleChoice(
                                        title = stringResource(Res.string.stats_range_title),
                                        current = recentDayCount,
                                        choices = READING_STATS_RANGES.map { days ->
                                            days to stringResource(Res.string.stats_range_days, days)
                                        },
                                        enabled = enabled,
                                        onSelect = { recentDayCount = it },
                                        labelStyle = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    )
                                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                                        val dayCount = summary.recentDays.size
                                        val spacing = EviloSpacing.ExtraSmall
                                        val fitWidth = (maxWidth - spacing * (dayCount - 1)) / dayCount
                                        val cellWidth = maxOf(EviloLayout.MinimumTouchTarget, fitWidth)
                                        val scrollState = rememberScrollState()
                                        LaunchedEffect(dayCount, cellWidth) {
                                            var applied = -1
                                            snapshotFlow { scrollState.maxValue }.collect { max ->
                                                if (max in 1 until Int.MAX_VALUE && max != applied) {
                                                    applied = max
                                                    scrollState.scrollTo(max)
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().height(136.dp)
                                                .horizontalScroll(scrollState),
                                            horizontalArrangement = Arrangement.spacedBy(spacing),
                                            verticalAlignment = Alignment.Bottom,
                                        ) {
                                        summary.recentDays.forEachIndexed { index, day ->
                                            val isSelected = selectedDay?.day == day.day
                                            val isToday = day.day == today
                                            val hasActivity = day.durationMillis > 0L || day.chaptersCompleted > 0
                                            val showDayLabel = shouldShowStatsDayLabel(index, summary.recentDays.size, isToday, isSelected)
                                            val dayLabel = if (isToday) "${day.day} ($todayLabel)" else day.day
                                            val fraction = (day.durationMillis.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
                                            val targetHeight = if (barsRevealed && day.durationMillis > 0L) (fraction * 96f).coerceAtLeast(6f).dp else 2.dp
                                            val animatedHeight by animateDpAsState(
                                                targetValue = targetHeight,
                                                animationSpec = EviloMotion.spatialSpec(),
                                                label = "stats-bar-${day.day}",
                                            )
                                            val targetBarColor = when {
                                                isSelected && hasActivity -> colors.primary
                                                isSelected -> colors.secondary
                                                selectedDay != null && hasActivity -> colors.primary.copy(alpha = 0.42f)
                                                hasActivity -> colors.primary
                                                else -> colors.outlineVariant
                                            }
                                            val barColor by animateColorAsState(
                                                targetValue = targetBarColor,
                                                animationSpec = EviloMotion.componentSpec(),
                                                label = "stats-bar-color-${day.day}",
                                            )
                                            val barDescription = if (hasActivity) {
                                                stringResource(
                                                    Res.string.stats_day_detail,
                                                    dayLabel,
                                                    formatStatDuration(day.durationMillis),
                                                    day.chaptersCompleted,
                                                )
                                            } else {
                                                stringResource(Res.string.stats_day_empty, dayLabel)
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .width(cellWidth)
                                                    .fillMaxHeight()
                                                    .clip(MaterialTheme.shapes.small)
                                                    .clickable(
                                                        enabled = enabled,
                                                        role = Role.Button,
                                                        onClickLabel = stringResource(Res.string.stats_day_action, dayLabel),
                                                    ) {
                                                        selectedDayKey = if (isSelected) null else day.day
                                                    }
                                                    .semantics {
                                                        contentDescription = barDescription
                                                        selected = isSelected
                                                    },
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Bottom,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.72f)
                                                        .height(animatedHeight)
                                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                        .background(barColor),
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = if (showDayLabel) day.day.takeLast(2) else "",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    color = if (isSelected || isToday) colors.primary else colors.onSurfaceVariant,
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 2.dp)
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isToday) colors.primary
                                                            else androidx.compose.ui.graphics.Color.Transparent,
                                                        ),
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "stats-clear") {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(summaryText))
                                    toasts.show(copiedMessage)
                                },
                                enabled = enabled && !clearing,
                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Copy, null, Modifier.size(16.dp))
                                Text(
                                    copySummaryLabel,
                                    Modifier.padding(start = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            FilledTonalButton(
                                onClick = { confirmClear = true },
                                enabled = enabled && !clearing,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colors.errorContainer,
                                    contentColor = colors.onErrorContainer,
                                ),
                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Delete, null, Modifier.size(16.dp))
                                Text(
                                    stringResource(Res.string.stats_clear),
                                    Modifier.padding(start = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        EviloDialog(
            onDismissRequest = { confirmClear = false },
            title = stringResource(Res.string.stats_clear),
            icon = EviloIcons.Delete,
            tone = EviloDialogTone.DANGER,
            dismissEnabled = !clearing,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { confirmClear = false },
                    enabled = !clearing, primary = false)
                EviloDialogButton(
                    text = stringResource(Res.string.stats_clear),
                    enabled = !clearing,
                    danger = true,
                    onClick = {
                        clearing = true
                        scope.launch {
                            try {
                                library.clearReadingStats()
                                selectedDayKey = null
                                confirmClear = false
                                toasts.show(clearedMessage)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                confirmClear = false
                                toasts.show(clearFailedMessage, error = true)
                            } finally {
                                clearing = false
                            }
                        }
                    },
                )
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                Text(stringResource(Res.string.stats_clear_confirm))
                AnimatedVisibility(
                    visible = clearing,
                    enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                    exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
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
            EviloAnimatedText(
                value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                label = "stats-kpi-$label",
            )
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
