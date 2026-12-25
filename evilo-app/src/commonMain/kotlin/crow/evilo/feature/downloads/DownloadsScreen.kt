package crow.evilo.feature.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal const val DOWNLOADS_FILTER_THRESHOLD = 4

internal fun matchesDownloadedWork(work: OfflineDownloadedWork, rawQuery: String): Boolean {
    val query = rawQuery.trim()
    if (query.isEmpty()) return true
    return work.title.contains(query, ignoreCase = true) ||
        work.pluginName.contains(query, ignoreCase = true) ||
        work.authors.any { it.contains(query, ignoreCase = true) }
}

@Composable
internal fun DownloadsScreen(
    dispatch: (PluginHomeIntent) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    manager: OfflineDownloadManager = koinInject(),
) {
    val queue by manager.queueState.collectAsState()
    val works by remember(manager) { manager.store.works() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val toasts = LocalEviloToastState.current
    val colors = MaterialTheme.colorScheme
    val deleteFailedMessage = stringResource(Res.string.downloads_delete_failed)
    val clearedAllMessage = stringResource(Res.string.downloads_cleared_toast)
    val retrySessionClosedMessage = stringResource(Res.string.downloads_retry_session_closed)
    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingDeleteWork by remember { mutableStateOf<OfflineDownloadedWork?>(null) }
    var busy by remember { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val totalBytes = remember(works) { works.sumOf { it.totalBytes.coerceAtLeast(0L) } }
    val filteredWorks = remember(works, filterQuery) {
        if (filterQuery.isBlank()) works else works.filter { matchesDownloadedWork(it, filterQuery) }
    }
    val isEmpty = queue.tasks.isEmpty() && works.isEmpty()

    AnimatedContent(
        targetState = isEmpty,
        modifier = modifier.fillMaxSize(),
        label = "downloads-phase",
        transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
    ) { empty ->
        if (empty) {
            Box(Modifier.fillMaxSize().padding(EviloLayout.PagePadding), contentAlignment = Alignment.Center) {
                EviloEmptyState(
                    icon = EviloIcons.Download,
                    title = stringResource(Res.string.downloads_title),
                    description = stringResource(Res.string.downloads_empty),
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
                    if (queue.tasks.isNotEmpty()) {
                        item(key = "downloads-queue-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().animateItem(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(Res.string.downloads_queue_title), style = MaterialTheme.typography.titleMedium)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                ) {
                                    AnimatedVisibility(
                                        visible = queue.activeCount > 1,
                                        enter = fadeIn(EviloMotion.componentSpec()),
                                        exit = fadeOut(EviloMotion.exitSpec()),
                                    ) {
                                        TextButton(enabled = enabled, onClick = { manager.cancelAll() }) {
                                            Text(stringResource(Res.string.downloads_cancel_all))
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = queue.tasks.any { !it.isActive },
                                        enter = fadeIn(EviloMotion.componentSpec()),
                                        exit = fadeOut(EviloMotion.exitSpec()),
                                    ) {
                                        TextButton(enabled = enabled, onClick = { manager.clearFinished() }) {
                                            Text(stringResource(Res.string.downloads_clear_finished))
                                        }
                                    }
                                }
                            }
                        }
                        items(queue.tasks, key = { "task:${it.taskId}" }) { task ->
                            DownloadTaskCard(
                                task = task,
                                enabled = enabled,
                                modifier = Modifier.animateItem(),
                                onCancel = { manager.cancel(task.workKey, task.chapterId) },
                                onRetry = {
                                    if (!manager.retry(task.workKey, task.chapterId)) {
                                        toasts.show(retrySessionClosedMessage, error = true)
                                    }
                                },
                            )
                        }
                    }

                    if (works.isNotEmpty()) {
                        item(key = "downloads-saved-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().animateItem(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                ) {
                                    Text(stringResource(Res.string.downloads_saved_title), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = stringResource(Res.string.downloads_storage_summary, works.size, formatDownloadBytes(totalBytes)),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                TextButton(enabled = enabled && !busy, onClick = { confirmClearAll = true }) {
                                    Text(stringResource(Res.string.downloads_clear_all))
                                }
                            }
                        }
                        if (works.size >= DOWNLOADS_FILTER_THRESHOLD || filterQuery.isNotBlank()) {
                            item(key = "downloads-saved-filter") {
                                EviloSearchField(
                                    value = filterQuery,
                                    onValueChange = { filterQuery = it },
                                    hint = stringResource(Res.string.downloads_search_hint),
                                    modifier = Modifier.fillMaxWidth().animateItem(),
                                    enabled = enabled && !busy,
                                    showHistory = false,
                                )
                            }
                        }
                        if (filteredWorks.isEmpty()) {
                            item(key = "downloads-saved-no-match") {
                                EviloEmptyState(
                                    icon = EviloIcons.Search,
                                    title = stringResource(Res.string.downloads_no_matches_title),
                                    description = stringResource(Res.string.downloads_no_matches_description, filterQuery.trim()),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = EviloSpacing.Large).animateItem(),
                                ) {
                                    OutlinedButton(enabled = enabled, onClick = { filterQuery = "" }) {
                                        Text(stringResource(Res.string.home_clear_filters))
                                    }
                                }
                            }
                        } else {
                            items(filteredWorks, key = { downloadedWorkItemKey(it.workKey) }) { work ->
                                DownloadedWorkCard(
                                    work = work,
                                    enabled = enabled && !busy,
                                    modifier = Modifier.animateItem(),
                                    onOpenOffline = {
                                        dispatch(PluginHomeIntent.OpenOfflineWork(work.workKey))
                                    },
                                    onDelete = {
                                        pendingDeleteWork = work
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val workToDelete = pendingDeleteWork
    if (workToDelete != null) {
        val deletedToast = stringResource(Res.string.downloads_work_deleted, workToDelete.title)
        AlertDialog(
            onDismissRequest = { if (!busy) pendingDeleteWork = null },
            properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
            title = { Text(stringResource(Res.string.downloads_delete_work)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    Text(stringResource(Res.string.downloads_delete_work_confirm, workToDelete.title))
                    AnimatedVisibility(
                        visible = busy,
                        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                manager.store.deleteWork(workToDelete.workKey)
                                pendingDeleteWork = null
                                toasts.show(deletedToast)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toasts.show(deleteFailedMessage, error = true)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.downloads_delete_work))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingDeleteWork = null }) {
                    Text(stringResource(Res.string.my_cancel))
                }
            },
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmClearAll = false },
            properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
            title = { Text(stringResource(Res.string.downloads_clear_all)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    Text(stringResource(Res.string.downloads_clear_confirm))
                    AnimatedVisibility(
                        visible = busy,
                        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                manager.store.clearAll()
                                filterQuery = ""
                                confirmClearAll = false
                                toasts.show(clearedAllMessage)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toasts.show(deleteFailedMessage, error = true)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.downloads_clear_all))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { confirmClearAll = false }) {
                    Text(stringResource(Res.string.my_cancel))
                }
            },
        )
    }
}

@Composable
private fun DownloadTaskCard(
    task: OfflineDownloadTask,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val active = task.isActive
    val retryable = !active && task.canRetry &&
        (task.status == OfflineDownloadStatus.FAILED || task.status == OfflineDownloadStatus.CANCELLED)
    Surface(
        modifier = modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(task.workTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(task.chapterTitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AnimatedVisibility(
                    visible = active,
                    enter = fadeIn(EviloMotion.componentSpec()),
                    exit = fadeOut(EviloMotion.exitSpec()),
                ) {
                    TextButton(enabled = enabled, onClick = onCancel) {
                        Text(stringResource(Res.string.downloads_cancel))
                    }
                }
                AnimatedVisibility(
                    visible = retryable,
                    enter = fadeIn(EviloMotion.componentSpec()),
                    exit = fadeOut(EviloMotion.exitSpec()),
                ) {
                    TextButton(enabled = enabled, onClick = onRetry) {
                        Text(stringResource(Res.string.source_retry))
                    }
                }
            }
            val statusLabel = when (task.status) {
                OfflineDownloadStatus.QUEUED -> stringResource(Res.string.downloads_queued)
                OfflineDownloadStatus.DOWNLOADING -> if (task.totalPages > 0) {
                    stringResource(Res.string.downloads_downloading_pages, task.completedPages, task.totalPages)
                } else {
                    stringResource(Res.string.downloads_downloading_text)
                }
                OfflineDownloadStatus.COMPLETED -> stringResource(Res.string.downloads_downloaded_chapter)
                OfflineDownloadStatus.FAILED -> task.error ?: stringResource(Res.string.downloads_failed)
                OfflineDownloadStatus.CANCELLED -> stringResource(Res.string.downloads_cancelled)
            }
            if (task.status == OfflineDownloadStatus.DOWNLOADING) {
                EviloChangingText(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == OfflineDownloadStatus.FAILED) colors.error else colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = task.status == OfflineDownloadStatus.DOWNLOADING,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                if (task.totalPages > 0) {
                    val animatedProgress by animateFloatAsState(
                        targetValue = (task.completedPages.toFloat() / task.totalPages.toFloat()).coerceIn(0f, 1f),
                        animationSpec = EviloMotion.componentSpec(),
                        label = "download-task-progress",
                    )
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun DownloadedWorkCard(
    work: OfflineDownloadedWork,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onOpenOffline: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onOpenOffline)
                .padding(EviloSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        ) {
            Icon(EviloIcons.kind(work.kind), null, tint = colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                Text(
                    text = "${mediaKindLabel(work.kind)} · ${work.pluginName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.downloads_chapter_count, work.chapterCount, formatDownloadBytes(work.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            OutlinedButton(enabled = enabled, onClick = onOpenOffline) {
                Text(stringResource(Res.string.downloads_open_offline))
            }
            IconButton(enabled = enabled, onClick = onDelete) {
                Icon(EviloIcons.Delete, stringResource(Res.string.downloads_delete_work))
            }
        }
    }
}

internal fun downloadedWorkItemKey(workKey: MediaLibraryWorkKey): String =
    "work:" + listOf(
        workKey.sourceId,
        workKey.publisherId,
        workKey.mediaId.pluginId,
        workKey.mediaId.kind.name,
        workKey.mediaId.value,
    ).joinToString("") { "${it.length}:$it" }

internal fun formatDownloadBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val gib = 1024L * 1024L * 1024L
    val mib = 1024L * 1024L
    return when {
        safe >= gib -> {
            val tenths = ((safe.toDouble() / gib) * 10.0).toLong()
            "${tenths / 10}.${tenths % 10} GB"
        }
        safe >= mib -> {
            val tenths = ((safe.toDouble() / mib) * 10.0).toLong()
            "${tenths / 10}.${tenths % 10} MB"
        }
        safe >= 1024L -> "${safe / 1024L} KB"
        else -> "$safe B"
    }
}
