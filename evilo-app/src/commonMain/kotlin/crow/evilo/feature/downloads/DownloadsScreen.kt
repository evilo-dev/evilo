package crow.evilo.feature.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSectionHeader
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloSortMenu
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
    val resumeUnavailableMessage = stringResource(Res.string.downloads_resume_unavailable)
    val retryUnavailableMessage = stringResource(Res.string.downloads_retry_unavailable)
    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingDeleteWork by remember { mutableStateOf<OfflineDownloadedWork?>(null) }
    var managedWork by remember { mutableStateOf<OfflineDownloadedWork?>(null) }
    var chapterToDelete by remember { mutableStateOf<OfflineDownloadedChapter?>(null) }
    var chapterBusy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var workSort by rememberSaveable { mutableStateOf(DownloadedWorkSort.UPDATED) }
    var queueFilterName by rememberSaveable { mutableStateOf(DownloadQueueFilter.ALL.name) }
    val queueFilter = DownloadQueueFilter.entries.firstOrNull { it.name == queueFilterName } ?: DownloadQueueFilter.ALL
    val queueFilterCounts = remember(queue.tasks) { downloadQueueFilterCounts(queue.tasks) }
    val visibleQueueTasks = remember(queue.tasks, queueFilter) { filterDownloadQueueTasks(queue.tasks, queueFilter) }
    LaunchedEffect(queue.tasks.isEmpty()) {
        if (queue.tasks.isEmpty()) queueFilterName = DownloadQueueFilter.ALL.name
    }
    val managedChapters by remember(managedWork?.workKey, manager.store) {
        managedWork?.let { manager.store.chapters(it.workKey) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList<OfflineDownloadedChapter>())
    val totalBytes = remember(works) { works.sumOf { it.totalBytes.coerceAtLeast(0L) } }
    val filteredWorks = remember(works, filterQuery, workSort) {
        val matches = if (filterQuery.isBlank()) works else works.filter { matchesDownloadedWork(it, filterQuery) }
        sortDownloadedWorks(matches, workSort)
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
                            val unfinishedCount = queue.activeCount + queue.pausedCount
                            val hasFinishedTasks = queue.tasks.any { !it.isActive && !it.isPaused }
                            val canPauseAll = queue.activeCount > 0
                            val canResumeAll = queue.pausedCount > 0
                            val retryableCount = queue.tasks.count {
                                it.canRetry && !it.isActive && !it.isPaused &&
                                    (it.status == OfflineDownloadStatus.FAILED || it.status == OfflineDownloadStatus.CANCELLED)
                            }
                            val canRetryAll = retryableCount > 0
                            val hasQueueActions = canPauseAll || canResumeAll || canRetryAll || unfinishedCount > 1 || hasFinishedTasks
                            Column(
                                modifier = Modifier.fillMaxWidth().animateItem(),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            ) {
                            DownloadSectionHeader(
                                title = stringResource(Res.string.downloads_queue_title),
                                count = visibleQueueTasks.size.toString(),
                                subtitle = when {
                                    queueFilter != DownloadQueueFilter.ALL ->
                                        stringResource(Res.string.downloads_filter_showing_count,
                                            visibleQueueTasks.size, queue.tasks.size)
                                    queue.activeCount > 0 && queue.pausedCount > 0 ->
                                        stringResource(Res.string.downloads_active_paused_count, queue.activeCount, queue.pausedCount)
                                    queue.activeCount > 0 -> stringResource(Res.string.downloads_active_count, queue.activeCount)
                                    queue.pausedCount > 0 -> stringResource(Res.string.downloads_paused_count, queue.pausedCount)
                                    else -> null
                                },
                                actions = if (!hasQueueActions) null else {
                                    {
                                        AnimatedVisibility(
                                            visible = canPauseAll,
                                            enter = fadeIn(EviloMotion.componentSpec()),
                                            exit = fadeOut(EviloMotion.exitSpec()),
                                        ) {
                                            OutlinedButton(
                                                onClick = { scope.launch { manager.pauseAll() } },
                                                enabled = enabled,
                                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Pause, null, Modifier.size(16.dp))
                                                Text(stringResource(Res.string.downloads_pause_all),
                                                    Modifier.padding(start = 6.dp),
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = canRetryAll,
                                            enter = fadeIn(EviloMotion.componentSpec()),
                                            exit = fadeOut(EviloMotion.exitSpec()),
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val retried = manager.retryAll()
                                                    if (retried < retryableCount) {
                                                        toasts.show(retryUnavailableMessage, error = true)
                                                    }
                                                },
                                                enabled = enabled,
                                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Refresh, null, Modifier.size(16.dp))
                                                Text(stringResource(Res.string.downloads_retry_all),
                                                    Modifier.padding(start = 6.dp),
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = canResumeAll,
                                            enter = fadeIn(EviloMotion.componentSpec()),
                                            exit = fadeOut(EviloMotion.exitSpec()),
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    scope.launch {
                                                        val pausedBefore = manager.queueState.value.pausedCount
                                                        val resumed = manager.resumeAll()
                                                        if (resumed < pausedBefore) {
                                                            toasts.show(resumeUnavailableMessage, error = true)
                                                        }
                                                    }
                                                },
                                                enabled = enabled,
                                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Play, null, Modifier.size(16.dp))
                                                Text(stringResource(Res.string.downloads_resume_all),
                                                    Modifier.padding(start = 6.dp),
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = unfinishedCount > 1,
                                            enter = fadeIn(EviloMotion.componentSpec()),
                                            exit = fadeOut(EviloMotion.exitSpec()),
                                        ) {
                                            FilledTonalButton(
                                                onClick = { scope.launch { manager.cancelAll() } },
                                                enabled = enabled,
                                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Close, null, Modifier.size(16.dp))
                                                Text(stringResource(Res.string.downloads_cancel_all),
                                                    Modifier.padding(start = 6.dp),
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = hasFinishedTasks,
                                            enter = fadeIn(EviloMotion.componentSpec()),
                                            exit = fadeOut(EviloMotion.exitSpec()),
                                        ) {
                                            OutlinedButton(
                                                onClick = { manager.clearFinished() },
                                                enabled = enabled,
                                                contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Delete, null, Modifier.size(16.dp))
                                                Text(stringResource(Res.string.downloads_clear_finished),
                                                    Modifier.padding(start = 6.dp),
                                                    style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                },
                            )
                            DownloadQueueFilterChips(
                                selected = queueFilter,
                                counts = queueFilterCounts,
                                enabled = enabled,
                                onSelect = { queueFilterName = it.name },
                            )
                            }
                        }
                        if (visibleQueueTasks.isEmpty()) {
                            item(key = "downloads-queue-filter-empty") {
                                EviloEmptyState(
                                    icon = EviloIcons.Tune,
                                    title = stringResource(Res.string.downloads_filter_empty_title),
                                    description = stringResource(Res.string.downloads_filter_empty_description),
                                    compact = true,
                                    modifier = Modifier.fillMaxWidth().animateItem(),
                                ) {
                                    OutlinedButton(
                                        enabled = enabled,
                                        onClick = { queueFilterName = DownloadQueueFilter.ALL.name },
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.downloads_clear_filter), Modifier.padding(start = 6.dp))
                                    }
                                }
                            }
                        } else {
                            items(visibleQueueTasks, key = { "task:${it.taskId}" }) { task ->
                                DownloadTaskCard(
                                    task = task,
                                    enabled = enabled,
                                    modifier = Modifier.animateItem(),
                                    onCancel = { scope.launch { manager.cancel(task.workKey, task.chapterId) } },
                                    onRetry = {
                                        if (!manager.retry(task.workKey, task.chapterId)) {
                                            toasts.show(retrySessionClosedMessage, error = true)
                                        }
                                    },
                                    onPause = { scope.launch { manager.pause(task.workKey, task.chapterId) } },
                                    onResume = {
                                        scope.launch {
                                            if (!manager.resume(task.workKey, task.chapterId)) {
                                                toasts.show(retrySessionClosedMessage, error = true)
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (works.isNotEmpty()) {
                        item(key = "downloads-saved-header") {
                            DownloadSectionHeader(
                                title = stringResource(Res.string.downloads_saved_title),
                                count = filteredWorks.size.toString(),
                                subtitle = stringResource(Res.string.downloads_storage_size, formatDownloadBytes(totalBytes)),
                                modifier = Modifier.animateItem(),
                                actions = {
                                    EviloSortMenu(
                                        description = stringResource(Res.string.downloads_sort_title),
                                        current = workSort,
                                        choices = listOf(
                                            DownloadedWorkSort.UPDATED to stringResource(Res.string.downloads_sort_updated),
                                            DownloadedWorkSort.TITLE to stringResource(Res.string.downloads_sort_name),
                                            DownloadedWorkSort.SIZE to stringResource(Res.string.downloads_sort_size),
                                            DownloadedWorkSort.CHAPTERS to stringResource(Res.string.downloads_sort_chapters),
                                        ),
                                        enabled = enabled && !busy,
                                        onSelect = { workSort = it },
                                    )
                                    FilledTonalButton(
                                        onClick = { confirmClearAll = true },
                                        enabled = enabled && !busy,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = colors.errorContainer,
                                            contentColor = colors.onErrorContainer,
                                        ),
                                        contentPadding = PaddingValues(horizontal = EviloSpacing.Small),
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Delete, null, Modifier.size(16.dp))
                                        Text(stringResource(Res.string.downloads_clear_all),
                                            Modifier.padding(start = 6.dp),
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                },
                            )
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
                                    OutlinedButton(
                                        enabled = enabled,
                                        onClick = { filterQuery = "" },
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.home_clear_filters), Modifier.padding(start = 6.dp))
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
                                    onManageChapters = { managedWork = work },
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

    val managing = managedWork
    if (managing != null && chapterToDelete == null) {
        EviloDialog(
            onDismissRequest = { if (!chapterBusy) managedWork = null },
            title = stringResource(Res.string.downloads_manage_chapters_title),
            icon = EviloIcons.Book,
            dismissEnabled = !chapterBusy,
            actions = {
                EviloDialogButton(
                    text = stringResource(Res.string.downloads_select_done),
                    onClick = { managedWork = null },
                    enabled = !chapterBusy,
                )
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Text(
                    text = managing.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (managedChapters.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.downloads_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    managedChapters.forEachIndexed { index, chapter ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                            ) {
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val size = formatDownloadBytes(chapter.totalBytes)
                                Text(
                                    text = if (chapter.pageCount > 0)
                                        stringResource(Res.string.downloads_chapter_meta_pages, chapter.pageCount, size)
                                    else size,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                enabled = enabled && !chapterBusy,
                                onClick = {
                                    managedWork = null
                                    dispatch(PluginHomeIntent.OpenOfflineWork(managing.workKey, chapter.chapterId))
                                },
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Text(stringResource(Res.string.downloads_open_chapter))
                            }
                            IconButton(
                                enabled = enabled && !chapterBusy,
                                onClick = { chapterToDelete = chapter },
                                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Delete, stringResource(Res.string.downloads_delete_chapter))
                            }
                        }
                    }
                }
            }
        }
    }

    val deletingChapter = chapterToDelete
    if (deletingChapter != null && managing != null) {
        val deletedToast = stringResource(Res.string.downloads_chapter_deleted)
        EviloDialog(
            onDismissRequest = { if (!chapterBusy) chapterToDelete = null },
            title = stringResource(Res.string.downloads_delete_chapter),
            icon = EviloIcons.Delete,
            tone = EviloDialogTone.DANGER,
            dismissEnabled = !chapterBusy,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { chapterToDelete = null },
                    enabled = !chapterBusy, primary = false)
                EviloDialogButton(
                    text = stringResource(Res.string.downloads_delete_chapter),
                    enabled = !chapterBusy,
                    danger = true,
                    onClick = {
                        chapterBusy = true
                        scope.launch {
                            try {
                                manager.store.deleteChapter(managing.workKey, deletingChapter.chapterId)
                                chapterToDelete = null
                                toasts.show(deletedToast)
                                val remaining = runCatching { manager.store.chapterList(managing.workKey).size }.getOrDefault(1)
                                if (remaining == 0) managedWork = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toasts.show(deleteFailedMessage, error = true)
                            } finally {
                                chapterBusy = false
                            }
                        }
                    },
                )
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                Text(stringResource(Res.string.downloads_delete_chapter_confirm, deletingChapter.title))
                AnimatedVisibility(
                    visible = chapterBusy,
                    enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                    exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }

    val workToDelete = pendingDeleteWork
    if (workToDelete != null) {
        val deletedToast = stringResource(Res.string.downloads_work_deleted, workToDelete.title)
        EviloDialog(
            onDismissRequest = { pendingDeleteWork = null },
            title = stringResource(Res.string.downloads_delete_work),
            icon = EviloIcons.Delete,
            tone = EviloDialogTone.DANGER,
            dismissEnabled = !busy,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { pendingDeleteWork = null },
                    enabled = !busy, primary = false)
                EviloDialogButton(
                    text = stringResource(Res.string.downloads_delete_work),
                    enabled = !busy,
                    danger = true,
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
                )
            },
        ) {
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
        }
    }

    if (confirmClearAll) {
        EviloDialog(
            onDismissRequest = { confirmClearAll = false },
            title = stringResource(Res.string.downloads_clear_all),
            icon = EviloIcons.Delete,
            tone = EviloDialogTone.DANGER,
            dismissEnabled = !busy,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { confirmClearAll = false },
                    enabled = !busy, primary = false)
                EviloDialogButton(
                    text = stringResource(Res.string.downloads_clear_all),
                    enabled = !busy,
                    danger = true,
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
                )
            },
        ) {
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadQueueFilterChips(
    selected: DownloadQueueFilter,
    counts: Map<DownloadQueueFilter, Int>,
    onSelect: (DownloadQueueFilter) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val labels = listOf(
        DownloadQueueFilter.ALL to stringResource(Res.string.downloads_filter_all),
        DownloadQueueFilter.ACTIVE to stringResource(Res.string.downloads_filter_active),
        DownloadQueueFilter.PAUSED to stringResource(Res.string.downloads_filter_paused),
        DownloadQueueFilter.FAILED_OR_CANCELLED to stringResource(Res.string.downloads_filter_failed_cancelled),
        DownloadQueueFilter.COMPLETED to stringResource(Res.string.downloads_filter_completed),
    )
    FlowRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        labels.forEach { (filter, label) ->
            val isSelected = selected == filter
            val containerColor by animateColorAsState(
                if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                EviloMotion.componentSpec(),
                label = "download-filter-bg",
            )
            val borderColor by animateColorAsState(
                if (isSelected) colors.primary else colors.outlineVariant,
                EviloMotion.componentSpec(),
                label = "download-filter-border",
            )
            val labelColor by animateColorAsState(
                if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                EviloMotion.componentSpec(),
                label = "download-filter-fg",
            )
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                    .clip(CircleShape)
                    .background(containerColor)
                    .border(EviloLayout.BorderWidth, borderColor, CircleShape)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { if (!isSelected) onSelect(filter) },
                    )
                    .padding(horizontal = EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (isSelected) {
                    Icon(EviloIcons.Check, contentDescription = null, tint = labelColor, modifier = Modifier.size(16.dp))
                }
                Text(
                    stringResource(Res.string.downloads_filter_count, label, counts[filter] ?: 0),
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Section head that stacks its actions under the title when the row cannot fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadSectionHeader(
    title: String,
    count: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    if (actions == null) {
        EviloSectionHeader(title = title, subtitle = subtitle, count = count, modifier = modifier)
        return
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = maxWidth < 560.dp || LocalDensity.current.fontScale > 1.3f
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloSectionHeader(title = title, subtitle = subtitle, count = count)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                ) { actions() }
            }
        } else {
            EviloSectionHeader(
                title = title,
                subtitle = subtitle,
                count = count,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) { actions() }
                },
            )
        }
    }
}

@Composable
internal fun DownloadTaskCard(
    task: OfflineDownloadTask,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val active = task.isActive
    val paused = task.status == OfflineDownloadStatus.PAUSED
    val retryable = !active && !paused && task.canRetry &&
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
                    visible = retryable,
                    enter = fadeIn(EviloMotion.componentSpec()),
                    exit = fadeOut(EviloMotion.exitSpec()),
                ) {
                    TextButton(
                        enabled = enabled,
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Text(stringResource(Res.string.source_retry))
                    }
                }
            }
            AnimatedVisibility(
                visible = active || paused,
                enter = fadeIn(EviloMotion.componentSpec()),
                exit = fadeOut(EviloMotion.exitSpec()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = active,
                        enter = fadeIn(EviloMotion.componentSpec()),
                        exit = fadeOut(EviloMotion.exitSpec()),
                    ) {
                        TextButton(
                            enabled = enabled,
                            onClick = onPause,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Text(stringResource(Res.string.downloads_pause))
                        }
                    }
                    AnimatedVisibility(
                        visible = paused,
                        enter = fadeIn(EviloMotion.componentSpec()),
                        exit = fadeOut(EviloMotion.exitSpec()),
                    ) {
                        TextButton(
                            enabled = enabled,
                            onClick = onResume,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Text(stringResource(Res.string.downloads_resume))
                        }
                    }
                    AnimatedVisibility(
                        visible = active || paused,
                        enter = fadeIn(EviloMotion.componentSpec()),
                        exit = fadeOut(EviloMotion.exitSpec()),
                    ) {
                        TextButton(
                            enabled = enabled,
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Text(stringResource(Res.string.downloads_cancel))
                        }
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
                OfflineDownloadStatus.PAUSED -> if (task.totalPages > 0) {
                    stringResource(Res.string.downloads_paused_pages, task.completedPages, task.totalPages)
                } else {
                    stringResource(Res.string.downloads_paused)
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
                visible = task.status == OfflineDownloadStatus.DOWNLOADING || (paused && task.totalPages > 0),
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
    onManageChapters: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 480.dp || LocalDensity.current.fontScale > 1.3f
            val openLabel: @Composable () -> Unit = {
                OutlinedButton(
                    enabled = enabled,
                    onClick = onOpenOffline,
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                ) {
                    Text(stringResource(Res.string.downloads_open_offline))
                }
            }
            val manageButton: @Composable () -> Unit = {
                IconButton(
                    enabled = enabled,
                    onClick = onManageChapters,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Book, stringResource(Res.string.downloads_manage_chapters))
                }
            }
            val deleteButton: @Composable () -> Unit = {
                IconButton(
                    enabled = enabled,
                    onClick = onDelete,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Delete, stringResource(Res.string.downloads_delete_work))
                }
            }
            if (stacked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = enabled,
                                onClick = onOpenOffline,
                                onClickLabel = stringResource(Res.string.downloads_open_offline),
                                role = Role.Button,
                            ),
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
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        openLabel()
                        manageButton()
                        deleteButton()
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(
                                enabled = enabled,
                                onClick = onOpenOffline,
                                onClickLabel = stringResource(Res.string.downloads_open_offline),
                                role = Role.Button,
                            ),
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
                    }
                    openLabel()
                    manageButton()
                    deleteButton()
                }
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
