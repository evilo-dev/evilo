package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import crow.evilo.app.resources.*
import crow.evilo.app.SessionImages
import crow.evilo.feature.library.libraryBookmarkFor
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonSize
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIconButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloOrderToggle
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSectionHeader
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.eviloVerticalEdgeFade
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
private fun RowScope.DetailChapterPrimaryContent(
    ordered: OrderedDetailChapter,
    title: String,
    identity: Any,
    enabled: Boolean,
    showChevron: Boolean,
    isRead: Boolean,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            ordered.ordinal.toString().padStart(2, '0'),
            Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            style = MaterialTheme.typography.labelMedium,
        )
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        EviloEllipsisText(
            title,
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            identity = identity,
            enabled = enabled,
        )
        if (isRead) {
            Text(
                stringResource(Res.string.chapter_read_state_read),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    if (showChevron) {
        Icon(EviloIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal data class OrderedDetailChapter(
    val entry: ChapterEntry,
    val ordinal: Int,
)

internal const val DETAIL_CHAPTER_FILTER_THRESHOLD = 1

internal fun orderDetailChapters(
    entries: List<ChapterEntry>,
    reversed: Boolean,
): List<OrderedDetailChapter> = if (!reversed) {
    entries.mapIndexed { index, entry -> OrderedDetailChapter(entry, index + 1) }
} else {
    entries.indices.reversed().map { index -> OrderedDetailChapter(entries[index], index + 1) }
}

internal fun filterAndOrderDetailChapters(
    entries: List<ChapterEntry>,
    rawQuery: String,
    reversed: Boolean,
    useDisplayTitle: Boolean = false,
    readFilter: ChapterReadFilter = ChapterReadFilter.ALL,
    readChapterIds: Set<String> = emptySet(),
): List<OrderedDetailChapter> {
    val ordered = orderDetailChapters(entries, reversed)
    val needle = rawQuery.trim()
    if (needle.isEmpty() && readFilter == ChapterReadFilter.ALL) return ordered
    return ordered.filter { item ->
        readFilter.matches(item.entry.chapter.id, readChapterIds) && (
            needle.isEmpty() ||
                (if (useDisplayTitle) item.entry.displayTitle else item.entry.chapter.title)
                    .contains(needle, ignoreCase = true) ||
                item.ordinal.toString().contains(needle) ||
                item.ordinal.toString().padStart(2, '0').contains(needle)
            )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun MediaDetails(state: MediaBrowserState, images: SessionImages, onChapter: (Int) -> Unit, pagePadding: Dp,
    onPluginDetails: (() -> Unit)?, onRetry: () -> Unit, coverTransitions: SharedTransitionScope, shareCovers: Boolean,
    configuration: PluginConfiguration, onAccess: () -> Unit, onAccessInteraction: (String, String) -> Unit,
    onInteraction: (String) -> Unit, onResume: (MediaLibraryWorkKey) -> Unit,
    library: MediaLibraryStore, work: MediaLibraryWorkSnapshot?, headerMode: DetailHeaderMode = DetailHeaderMode.FULL_WIDTH,
    sourceName: String = "", onBack: () -> Unit = {}, onSettings: () -> Unit = {},
    onCover: (MediaCoverPreviewTarget) -> Unit = {},
    downloadSession: MediaSourceSession? = null,
    retainDownloadSession: (() -> MediaSourceSession)? = null,
    downloadManager: crow.evilo.feature.downloads.OfflineDownloadManager? = null) {
    val item = state.selectedItem ?: return
    val active = LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val metadata = mediaDetailMetadata(item)
    val capsules = metadata.filter { it.field != MediaDetailField.CATEGORY }
    val categoryLabel = mediaDetailFieldLabel(MediaDetailField.CATEGORY)
    val genreTags = item.tags.map(String::trim).filter(String::isNotEmpty).distinct()
    val tags = genreTags + metadata.filter { it.field == MediaDetailField.CATEGORY &&
        genreTags.none { tag -> tag.equals(it.value, ignoreCase = true) } }.map { "$categoryLabel: ${it.value}" }
    val video = state.kind in setOf(MediaKind.ANIME, MediaKind.FILM)
    val resume by key(work?.key) {
        produceState<MediaLibraryPosition?>(null, library, work?.key) {
            val workKey = work?.key ?: return@produceState
            try { library.position(workKey).collect { value = it } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = null }
        }
    }
    val detailScope = rememberCoroutineScope()
    var savingFavorite by remember(work?.key) { mutableStateOf(false) }
    var favoriteRetry by remember(work?.key) { mutableStateOf(0) }
    var favoriteReadFailed by remember(work?.key) { mutableStateOf(false) }
    var categoriesDialogOpen by remember(work?.key) { mutableStateOf(false) }
    var manageCategoriesOpen by remember(work?.key) { mutableStateOf(false) }
    var selectingDownloads by remember(work?.key) { mutableStateOf(false) }
    var selectedDownloadIds by remember(work?.key) { mutableStateOf(emptySet<String>()) }
    var pendingDeleteChapter by remember(work?.key) { mutableStateOf<crow.evilo.model.MediaChapter?>(null) }
    var deletingChapter by remember(work?.key) { mutableStateOf(false) }
    val downloadedIds by remember(downloadManager, work?.key) {
        if (downloadManager != null && work != null && !video) downloadManager.store.downloadedChapterIds(work.key)
        else kotlinx.coroutines.flow.flowOf(emptySet())
    }.collectAsState(emptySet())
    // Per-page progress should not invalidate every chapter row.
    val activeDownloads by remember(downloadManager, work?.key, video) {
        if (downloadManager == null || work == null || video) kotlinx.coroutines.flow.flowOf(emptySet<String>())
        else downloadManager.queueState.map { queue ->
            queue.tasks.asSequence().filter { it.workKey == work.key && it.isActive }.map { it.chapterId }.toSet()
        }.distinctUntilChanged()
    }.collectAsState(emptySet())
    var pendingFavorite by remember(work?.key) { mutableStateOf<Boolean?>(null) }
    val favorited by key(work?.key) {
        produceState<Boolean?>(null, library, work?.key, favoriteRetry) {
            val workKey = work?.key ?: return@produceState
            try { library.favorite(workKey).collect { value = it != null } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = null; favoriteReadFailed = true }
        }
    }
    LaunchedEffect(favorited) { if (favorited == pendingFavorite) pendingFavorite = null }
    val toasts = LocalEviloToastState.current
    val favoriteFailure = stringResource(Res.string.library_favorite_save_failed)
    val readFailure = stringResource(Res.string.chapter_read_change_error)
    val readState = rememberChapterReadState(
        library = library,
        work = work?.key,
        scope = detailScope,
        onFailure = { toasts.show(readFailure, error = true) },
    )
    val readChapterIds = readState?.readIds.orEmpty()
    val readFilterAvailable = readState?.isAvailable == true
    val listState = rememberLazyListState()
    val chapterProjection = remember(state.chapters) { chapterGroups(state.chapters) }
    var selectedGroup by remember(item.id) { mutableStateOf<ChapterGroupId?>(null) }
    var chaptersReversed by remember(item.id) { mutableStateOf(false) }
    var chapterQuery by remember(item.id) { mutableStateOf("") }
    var readFilter by remember(item.id) { mutableStateOf(ChapterReadFilter.ALL) }
    val effectiveGroup = effectiveChapterGroup(chapterProjection.groups, selectedGroup)
    val chapters = remember(chapterProjection, effectiveGroup) { chapterProjection.entriesFor(effectiveGroup) }
    val effectiveReadFilter = if (readFilterAvailable) readFilter else ChapterReadFilter.ALL
    val showReadFilter = readFilterAvailable && chapters.isNotEmpty()
    val showChapterFilter = chapters.size > DETAIL_CHAPTER_FILTER_THRESHOLD || chapterQuery.isNotEmpty()
    val chapterFiltersActive = chapterQuery.isNotBlank() || effectiveReadFilter != ChapterReadFilter.ALL
    val displayedChapters = remember(
        chapters, chapterQuery, chaptersReversed, effectiveGroup, effectiveReadFilter, readChapterIds,
    ) {
        filterAndOrderDetailChapters(
            entries = chapters,
            rawQuery = chapterQuery,
            reversed = chaptersReversed,
            useDisplayTitle = effectiveGroup != null,
            readFilter = effectiveReadFilter,
            readChapterIds = readChapterIds,
        )
    }
    val headerKey = Triple(item.id, state.listOrigin, LocalMediaCoverTransitionContext.current?.sourceKey)
    val needsAccess = state.access.any { it.status != PluginAccessStatus.READY }
    val pluginEntries = configuration.entries.filter { PluginInteractionLocation.WORK_DETAILS in it.locations }
    val canBatchDownload = !video && work != null && downloadSession != null && downloadManager != null && !needsAccess
    val visibleSelectableChapterIds = remember(displayedChapters, canBatchDownload) {
        if (canBatchDownload) displayedChapters.mapTo(linkedSetOf()) { it.entry.chapter.id } else emptySet()
    }
    val allVisibleSelected = visibleSelectableChapterIds.isNotEmpty() &&
        visibleSelectableChapterIds.all { it in selectedDownloadIds }
    val showResume = work != null && resume != null && state.detailsLoaded && !needsAccess &&
        state.resumePositionFailure == null && !state.savedChapterMissing && !state.savedChapterListIncomplete
    val firstChapter = chapters.firstOrNull()?.sourceIndex
    val showStart = !showResume && state.detailsLoaded && firstChapter != null && !needsAccess &&
        state.resumePositionFailure == null && !state.savedChapterMissing && !state.savedChapterListIncomplete
    val chapterHeaderTitle = stringResource(if (video) Res.string.anime_tab_episodes else Res.string.plan_chapter_picker)
    val showChapterControls = chapters.isNotEmpty() && (
        chapterProjection.groups.size > 1 || showReadFilter || showChapterFilter || canBatchDownload ||
            chapters.size > 1 || selectingDownloads
        )
    // Compact controls live in the fixed AppBar; the cover and its controls stay here.
    val effectiveHeaderMode = if (item.coverUrl.isNullOrBlank()) DetailHeaderMode.COMPACT else headerMode
    val headerTransition = updateTransition(effectiveHeaderMode, label = "detail-header-layout")
    val headerRetained = headerTransition.currentState != headerTransition.targetState || headerTransition.isRunning
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().eviloVerticalEdgeFade(top = listState.canScrollBackward,
            bottom = listState.canScrollForward), state = listState,
            contentPadding = PaddingValues(bottom = pagePadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            item(key = "work-header") {
                headerTransition.AnimatedContent(transitionSpec = {
                    (fadeIn(EviloMotion.spatialSpec()) togetherWith
                        (fadeOut(EviloMotion.spatialSpec()) + ExitTransition.KeepUntilTransitionsFinished))
                        .using(SizeTransform(clip = false) { _, _ -> EviloMotion.spatialSpec() })
                }) { mode ->
                    val showHeader = active && mode == headerTransition.targetState && !headerRetained
                    // Keep the route's own visibility scope for catalogue transitions.
                    CompositionLocalProvider(LocalMediaCoverHeader provides MediaCoverHeaderContext(
                        mode, headerRetained, this), LocalEviloPageActive provides showHeader) {
                        val contentWidth = if (mode == DetailHeaderMode.COMPACT)
                            Modifier.widthIn(max = EviloLayout.ContentMaxWidth) else Modifier
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(contentWidth.fillMaxWidth()) {
                                MediaDetailHeader(item, images, coverTransitions, shareCovers, onPluginDetails,
                                    mode, headerKey, sourceName, pagePadding, onCover = { if (showHeader) onCover(it) })
                            }
                        }
                    }
                }
            }
            // Metadata that arrives with the details response fades in and moves its neighbors,
            // instead of replacing the layout in one frame.
            if (capsules.isNotEmpty()) item(key = "work-metadata") {
                MediaDetailMetadataCapsules(capsules, chapterCount = null, Modifier.padding(horizontal = pagePadding)
                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()))
            }
            if (tags.isNotEmpty()) item(key = "tags") {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = pagePadding)
                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    tags.forEach { tag ->
                        Surface(shape = MaterialTheme.shapes.small, color = colors.surfaceContainerHigh,
                            contentColor = colors.onSurfaceVariant) {
                            EviloEllipsisText(text = tag,
                                modifier = Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                style = MaterialTheme.typography.labelMedium, maxLines = 1, identity = item.id to tag, enabled = active)
                        }
                    }
                }
            }
            item.description?.takeIf(String::isNotBlank)?.let { description -> item(key = "description") {
                Box(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    ExpandableMediaDescription(description, item.id.toString())
                }
            } }
            if (needsAccess) item(key = "access") {
                Box(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    PluginAccessNotice(state, configuration, onAccess, onInteraction = onAccessInteraction)
                }
            }
            if (state.savedChapterMissing || state.savedChapterListIncomplete) item(key = "saved-chapter-status") {
                Column(Modifier.padding(horizontal = pagePadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Text(stringResource(if (state.savedChapterMissing) Res.string.library_saved_chapter_missing
                        else Res.string.library_incomplete_chapters), style = MaterialTheme.typography.bodyMedium)
                    if (state.savedChapterListIncomplete) MediaDetailActionButton(
                        label = stringResource(Res.string.source_retry),
                        icon = EviloIcons.Refresh,
                        enabled = active && !state.busy,
                        onClick = onRetry,
                    )
                }
            }
            if (state.resumePositionFailure != null && !needsAccess) item(key = "resume-failure") {
                Column(Modifier.padding(horizontal = pagePadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Text(stringResource(Res.string.library_resume_load_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    MediaDetailActionButton(
                        label = stringResource(Res.string.source_retry),
                        icon = EviloIcons.Refresh,
                        enabled = active && !state.busy,
                        onClick = onRetry,
                    )
                }
            }
            if (work != null || pluginEntries.isNotEmpty() || showResume || showStart) item(key = "work-actions") {
                val selected = pendingFavorite ?: favorited
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = pagePadding).animateItem(
                        fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    if (showResume || showStart) {
                        MediaDetailActionButton(
                            label = stringResource(when {
                                showStart && video -> Res.string.reader_start_watch_action
                                showStart -> Res.string.reader_start_action
                                !video -> Res.string.reader_resume_action
                                resume?.videoCompleted == true -> Res.string.video_replay
                                else -> Res.string.video_resume
                            }),
                            icon = if (video) EviloIcons.Play else EviloIcons.Book,
                            enabled = active && !state.busy,
                            onClick = {
                                if (showResume && work != null) onResume(work.key)
                                else firstChapter?.let(onChapter)
                            },
                            primary = true,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (work != null) {
                        if (favoriteReadFailed) MediaDetailActionButton(
                            label = stringResource(Res.string.library_storage_failed),
                            icon = EviloIcons.Refresh, enabled = active, maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { favoriteReadFailed = false; favoriteRetry++ },
                        ) else Row(Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalAlignment = Alignment.CenterVertically) {
                            MediaDetailActionButton(
                                label = stringResource(if (selected == true) Res.string.library_favorited_label else Res.string.library_favorite_label),
                                contentDescription = stringResource(if (selected == true) Res.string.library_favorite_remove else Res.string.library_favorite_add),
                                icon = if (selected == true) EviloIcons.Check else EviloIcons.Favorite,
                                enabled = active && selected != null && !savingFavorite,
                                tone = if (selected == true) EviloButtonTone.TONAL else EviloButtonTone.OUTLINED,
                                size = EviloButtonSize.STANDARD,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (selected != null && active && !savingFavorite) {
                                        pendingFavorite = !selected
                                        savingFavorite = true
                                        detailScope.launch {
                                            try { library.setFavorite(work, !selected) }
                                            catch (cancelled: CancellationException) { pendingFavorite = null; throw cancelled }
                                            catch (_: Exception) { pendingFavorite = null; toasts.show(favoriteFailure, error = true) }
                                            finally { savingFavorite = false }
                                        }
                                    }
                                },
                            )
                            AnimatedVisibility(selected == true,
                                modifier = Modifier.weight(1f),
                                enter = fadeIn(EviloMotion.componentSpec()) + expandHorizontally(EviloMotion.componentSpec()),
                                exit = fadeOut(EviloMotion.exitSpec()) + shrinkHorizontally(EviloMotion.exitSpec())) {
                                MediaDetailActionButton(
                                    label = stringResource(Res.string.category_assign_action), icon = EviloIcons.Folder,
                                    enabled = active && selected == true, size = EviloButtonSize.STANDARD,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { categoriesDialogOpen = true },
                                )
                            }
                        }
                    }
                    if (pluginEntries.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        pluginEntries.forEach { entry ->
                            MediaDetailActionButton(entry.label.text(), null, active && !state.busy,
                                onClick = { onInteraction(entry.id) })
                        }
                    }
                }
            }
            if (chapters.isNotEmpty()) item(key = "chapter-header") {
                EviloSectionHeader(
                    title = chapterHeaderTitle,
                    count = displayedChapters.size.toString(),
                    modifier = Modifier.padding(horizontal = pagePadding).animateItem(
                        fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    titleMaxLines = 1,
                )
            }
            if (showChapterControls) item(key = "chapter-controls") {
                val enqueuedToast = stringResource(Res.string.downloads_enqueued_toast, 0)
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = pagePadding).animateItem(
                        fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    shape = MaterialTheme.shapes.medium,
                    color = colors.surfaceContainerLow.copy(alpha = 0.75f),
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.55f)),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        if (chapterProjection.groups.size > 1) {
                            ChapterGroupSelector(chapterProjection.groups, effectiveGroup, { selectedGroup = it },
                                enabled = active && !state.busy && !selectingDownloads, horizontalPadding = 0.dp)
                        }
                        if (showReadFilter) {
                            ChapterReadFilterSelector(
                                selected = effectiveReadFilter,
                                onSelect = { readFilter = it },
                                enabled = active && !state.busy && !selectingDownloads,
                                horizontalPadding = 0.dp,
                            )
                        }
                        if (showChapterFilter) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                EviloSearchField(
                                    value = chapterQuery,
                                    onValueChange = { chapterQuery = it },
                                    hint = stringResource(Res.string.reader_chapter_filter_hint),
                                    modifier = Modifier.weight(1f),
                                    enabled = active && !state.busy && !selectingDownloads,
                                    showHistory = false,
                                )
                                EviloIconButton(
                                    icon = if (chaptersReversed) EviloIcons.Up else EviloIcons.Down,
                                    contentDescription = stringResource(if (chaptersReversed) Res.string.reader_chapter_order_desc else Res.string.reader_chapter_order_asc),
                                    onClick = { chaptersReversed = !chaptersReversed },
                                    enabled = active && !state.busy && !selectingDownloads,
                                )
                            }
                        }
                        if (selectingDownloads) {
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            ) {
                                if (canBatchDownload) {
                                    MediaDetailActionButton(
                                        label = stringResource(Res.string.downloads_download_selected, selectedDownloadIds.size),
                                        icon = EviloIcons.Download,
                                        enabled = active && !state.busy && selectedDownloadIds.isNotEmpty(),
                                        tone = EviloButtonTone.PRIMARY,
                                        size = EviloButtonSize.COMPACT,
                                        onClick = {
                                            val chosen = chapters
                                                .filter { it.chapter.id in selectedDownloadIds }
                                                .map { it.sourceIndex to it.chapter }
                                            val count = downloadManager.enqueue(
                                                work.key, sourceName, item, chosen, downloadSession,
                                                retainSession = retainDownloadSession,
                                            )
                                            if (count > 0) toasts.show(enqueuedToast.replaceFirst("0", count.toString()))
                                            selectingDownloads = false
                                            selectedDownloadIds = emptySet()
                                        },
                                    )
                                    MediaDetailActionButton(
                                        label = stringResource(if (allVisibleSelected) Res.string.downloads_selection_all_selected
                                        else Res.string.downloads_select_all),
                                        icon = if (allVisibleSelected) EviloIcons.CheckCircle else EviloIcons.Check,
                                        enabled = active && !state.busy && visibleSelectableChapterIds.isNotEmpty() && !allVisibleSelected,
                                        size = EviloButtonSize.COMPACT,
                                        onClick = { selectedDownloadIds = selectedDownloadIds + visibleSelectableChapterIds },
                                    )
                                    MediaDetailActionButton(
                                        label = stringResource(Res.string.downloads_clear_selection),
                                        icon = EviloIcons.Close,
                                        enabled = active && !state.busy && selectedDownloadIds.isNotEmpty(),
                                        size = EviloButtonSize.COMPACT,
                                        onClick = { selectedDownloadIds = emptySet() },
                                    )
                                }
                                MediaDetailActionButton(
                                    label = stringResource(Res.string.downloads_select_done),
                                    icon = EviloIcons.Close,
                                    enabled = active,
                                    onClick = {
                                        selectingDownloads = false
                                        selectedDownloadIds = emptySet()
                                    },
                                )
                            }
                        } else if (chapters.size > 1 || canBatchDownload) {
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            ) {
                                if (chapters.size > 1 && !showChapterFilter) {
                                    EviloOrderToggle(
                                        reversed = chaptersReversed,
                                        enabled = active && !state.busy,
                                        onToggle = { chaptersReversed = !chaptersReversed },
                                    )
                                }
                                if (canBatchDownload) {
                                    MediaDetailActionButton(
                                        label = stringResource(Res.string.downloads_download_all),
                                        icon = EviloIcons.Download,
                                        enabled = active && !state.busy,
                                        tone = EviloButtonTone.TONAL,
                                        onClick = {
                                            val missing = chapters
                                                .filter { it.chapter.id !in downloadedIds }
                                                .map { it.sourceIndex to it.chapter }
                                            val count = downloadManager.enqueue(
                                                work.key, sourceName, item, missing, downloadSession,
                                                retainSession = retainDownloadSession,
                                            )
                                            if (count > 0) toasts.show(enqueuedToast.replaceFirst("0", count.toString()))
                                        },
                                    )
                                    MediaDetailActionButton(
                                        label = stringResource(Res.string.downloads_select_mode_compact),
                                        contentDescription = stringResource(Res.string.downloads_select_mode),
                                        icon = EviloIcons.Check,
                                        enabled = active && !state.busy,
                                        onClick = {
                                            selectingDownloads = true
                                            selectedDownloadIds = emptySet()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (chapters.isNotEmpty() && displayedChapters.isEmpty() && chapterFiltersActive) item(key = "chapter-filter-empty") {
                val emptyDescription = when {
                    chapterQuery.isNotBlank() && effectiveReadFilter != ChapterReadFilter.ALL ->
                        stringResource(Res.string.reader_chapter_filter_empty_combined)
                    chapterQuery.isNotBlank() ->
                        stringResource(Res.string.reader_chapter_filter_empty_hint, chapterQuery.trim())
                    effectiveReadFilter == ChapterReadFilter.UNREAD ->
                        stringResource(Res.string.reader_chapter_filter_empty_unread)
                    else -> stringResource(Res.string.reader_chapter_filter_empty_read)
                }
                EviloEmptyState(
                    icon = EviloIcons.Search,
                    title = stringResource(Res.string.reader_chapter_filter_empty),
                    description = emptyDescription,
                    modifier = Modifier.padding(horizontal = pagePadding),
                    compact = true,
                ) {
                    MediaDetailActionButton(
                        label = stringResource(Res.string.reader_chapter_clear_filters),
                        icon = null,
                        enabled = active,
                        onClick = {
                            chapterQuery = ""
                            readFilter = ChapterReadFilter.ALL
                        },
                    )
                }
            }
            if (state.chapters.isEmpty() && !needsAccess && !state.savedChapterMissing && !state.savedChapterListIncomplete) item(key = "chapter-status") {
                MediaLoadStateTransition(state, hasContent = false, label = "chapter-load-state",
                    modifier = Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                        placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) { displayed ->
                    if (displayed.error != null) MediaLoadFailure(displayed, onRetry,
                        // A failed details request leaves the chapter area empty too; name the
                        // request that actually failed instead of blaming the chapter list.
                        title = if (displayed.detailsLoaded) stringResource(Res.string.source_chapter_list_failed)
                        else mediaFailureTitle(displayed.page), compactAction = true)
                    else EviloEmptyState(EviloIcons.Book, stringResource(Res.string.source_no_chapters),
                        stringResource(Res.string.source_load_failed_hint)) {
                        MediaDetailActionButton(
                            label = stringResource(Res.string.source_reload),
                            icon = EviloIcons.Refresh,
                            enabled = active,
                            onClick = onRetry,
                        )
                    }
                }
            }
            items(displayedChapters, contentType = { "chapter" }, key = { "${it.entry.sourceIndex}:${it.entry.chapter.id}" }) { ordered ->
                val entry = ordered.entry
                val chapter = entry.chapter
                val rowTitle = if (effectiveGroup == null) chapter.title else entry.displayTitle
                val bookmark = work?.let { chapter.libraryBookmarkFor(it.key) }
                val bookmarkFailure = stringResource(Res.string.my_chapter_bookmark_change_error)
                val bookmarkState = rememberChapterBookmarkState(
                    library = library,
                    work = work,
                    chapter = bookmark,
                    chapterTitle = rowTitle,
                    scope = detailScope,
                    onFailure = { toasts.show(bookmarkFailure, error = true) },
                )
                val isRead = readState != null && chapter.id in readChapterIds
                val rowEnabled = active && !state.busy
                val isDownloaded = chapter.id in downloadedIds
                val activeDownload = chapter.id in activeDownloads
                val isSelectedForDownload = chapter.id in selectedDownloadIds
                val canDownloadChapter = !video && work != null && downloadSession != null && downloadManager != null && !needsAccess
                Surface(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                    shape = MaterialTheme.shapes.small, color = colors.surface.copy(alpha = 0.65f),
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.35f))) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val showChevron = bookmark == null && !canDownloadChapter
                        if (selectingDownloads && canDownloadChapter) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = rowTitle }
                                    .toggleable(
                                        value = isSelectedForDownload,
                                        enabled = rowEnabled,
                                        role = Role.Checkbox,
                                    ) { checked ->
                                        selectedDownloadIds = if (checked) {
                                            selectedDownloadIds + chapter.id
                                        } else {
                                            selectedDownloadIds - chapter.id
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isSelectedForDownload,
                                    enabled = rowEnabled,
                                    onCheckedChange = null,
                                    modifier = Modifier.padding(start = EviloSpacing.ExtraSmall),
                                )
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .heightIn(min = EviloLayout.MinimumTouchTarget)
                                        .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.Small),
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DetailChapterPrimaryContent(ordered, rowTitle, item.id to chapter.id, rowEnabled, showChevron, isRead)
                                }
                            }
                        } else {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = rowTitle }
                                    .clickable(
                                        enabled = rowEnabled,
                                        role = Role.Button,
                                        onClickLabel = stringResource(Res.string.chapter_open_action),
                                    ) { onChapter(entry.sourceIndex) }
                                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                                    .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DetailChapterPrimaryContent(ordered, rowTitle, item.id to chapter.id, rowEnabled, showChevron, isRead)
                            }
                        }
                        if (canDownloadChapter && !selectingDownloads) {
                            val enqueuedOne = stringResource(Res.string.downloads_enqueued_toast, 1)
                            when {
                                activeDownload -> {
                                    IconButton(
                                        enabled = rowEnabled,
                                        onClick = { detailScope.launch { downloadManager.cancel(work.key, chapter.id) } },
                                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    }
                                }
                                isDownloaded -> {
                                    IconButton(
                                        enabled = rowEnabled && !deletingChapter,
                                        onClick = { pendingDeleteChapter = chapter },
                                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Check, stringResource(Res.string.downloads_delete_chapter), tint = colors.primary)
                                    }
                                }
                                else -> {
                                    IconButton(
                                        enabled = rowEnabled,
                                        onClick = {
                                            val added = downloadManager.enqueue(
                                                work.key, sourceName, item, listOf(entry.sourceIndex to chapter), downloadSession,
                                                retainSession = retainDownloadSession,
                                            )
                                            if (added > 0) toasts.show(enqueuedOne)
                                        },
                                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Download, stringResource(Res.string.downloads_download_chapter), tint = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (bookmarkState != null && !selectingDownloads) {
                            ChapterBookmarkButton(bookmarkState, enabled = rowEnabled)
                        }
                        if (readState != null && !selectingDownloads) {
                            ChapterReadToggle(
                                read = isRead,
                                pending = readState.isPending(chapter.id),
                                enabled = rowEnabled,
                                chapterTitle = rowTitle,
                                onToggle = { readState.toggle(chapter.id) },
                            )
                        }
                    }
                }
            }
        }
        headerTransition.AnimatedVisibility(visible = { it == DetailHeaderMode.FULL_WIDTH },
            modifier = Modifier.align(Alignment.TopCenter), enter = EnterTransition.None, exit = ExitTransition.None) {
            val toolbarActive = active && effectiveHeaderMode == DetailHeaderMode.FULL_WIDTH
            DetailCoverToolbar(onBack, onSettings, toolbarActive,
                modifier = Modifier.eviloTransitionInput(toolbarActive),
                scrimModifier = mediaCoverChrome(coverTransitions, this),
                backModifier = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.BACK, this)
                    .then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)),
                settingsModifier = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.SETTINGS, this)
                    .then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)))
        }
    }
    val chapterToDelete = pendingDeleteChapter
    if (chapterToDelete != null && work != null && downloadManager != null && active) {
        val deleteFailed = stringResource(Res.string.downloads_delete_failed)
        val chapterDeleted = stringResource(Res.string.downloads_chapter_deleted)
        crow.evilo.ui.EviloDialog(
            onDismissRequest = { pendingDeleteChapter = null },
            title = stringResource(Res.string.downloads_delete_chapter),
            icon = EviloIcons.Delete,
            tone = crow.evilo.ui.EviloDialogTone.DANGER,
            dismissEnabled = !deletingChapter,
            actions = {
                crow.evilo.ui.EviloDialogButton(stringResource(Res.string.my_cancel),
                    onClick = { pendingDeleteChapter = null }, enabled = !deletingChapter, primary = false)
                crow.evilo.ui.EviloDialogButton(
                    text = stringResource(Res.string.downloads_delete_chapter),
                    enabled = !deletingChapter,
                    danger = true,
                    onClick = {
                        deletingChapter = true
                        detailScope.launch {
                            try {
                                downloadManager.store.deleteChapter(work.key, chapterToDelete.id)
                                pendingDeleteChapter = null
                                toasts.show(chapterDeleted)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toasts.show(deleteFailed, error = true)
                            } finally {
                                deletingChapter = false
                            }
                        }
                    },
                )
            },
        ) {
            Text(stringResource(Res.string.downloads_delete_chapter_confirm, chapterToDelete.title))
        }
    }
    if (categoriesDialogOpen && work != null && active) {
        crow.evilo.feature.library.WorkCategoriesDialog(
            library = library,
            work = work,
            onManageCategories = {
                categoriesDialogOpen = false
                manageCategoriesOpen = true
            },
            onDismiss = { categoriesDialogOpen = false },
        )
    }
    if (manageCategoriesOpen && active) {
        crow.evilo.feature.library.CategoryManagementDialog(
            library = library,
            onDismiss = { manageCategoriesOpen = false },
        )
    }
}

@Composable
private fun MediaDetailHeader(item: MediaItem, images: SessionImages, coverTransitions: SharedTransitionScope,
    shareCovers: Boolean, onPluginDetails: (() -> Unit)?, mode: DetailHeaderMode, headerKey: Any,
    sourceName: String, pagePadding: Dp, onCover: (MediaCoverPreviewTarget) -> Unit) {
    val header = LocalMediaCoverHeader.current
    val active = LocalEviloPageActive.current && header?.retained != true
    val authors = item.authors.map(String::trim).filter(String::isNotEmpty).distinct().joinToString(", ")
    val title = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.TITLE, header?.visibility)
    val authorLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.AUTHORS, header?.visibility)
    val sourceLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.SOURCE, header?.visibility)
    if (item.coverUrl.isNullOrBlank()) {
        Column(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = pagePadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            EviloEllipsisText(text = item.title, modifier = title, style = MaterialTheme.typography.headlineSmall,
                maxLines = 3, identity = item.id, enabled = active)
            DetailAuthorSourceLabels(item, authors, sourceName, authorModifier = authorLabel, sourceModifier = sourceLabel)
        }
    } else if (mode == DetailHeaderMode.FULL_WIDTH) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            // Bound a portrait cover's height on tablets without subcomposing the artwork
            // inside another BoxWithConstraints during the shared lookahead pass.
            Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
                val height = (constraints.maxWidth * 0.75f).toInt().coerceIn(224.dp.roundToPx(), 360.dp.roundToPx())
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }) {
                MediaCover(item, images, coverTransitions, shareCovers, Modifier.fillMaxSize(), onPluginDetails,
                    shape = RectangleShape, onPreview = onCover)
                Box(Modifier.matchParentSize().then(mediaCoverChrome(coverTransitions)).background(Brush.verticalGradient(
                    0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(pagePadding)) {
                    EviloEllipsisText(text = item.title,
                        modifier = title.then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)),
                        color = Color.White, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, identity = item.id, enabled = active)
                }
            }
            DetailAuthorSourceLabels(item, authors, sourceName, Modifier.padding(horizontal = pagePadding), authorLabel, sourceLabel)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = pagePadding),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalAlignment = Alignment.CenterVertically) {
            MediaCover(item, images, coverTransitions, shareCovers,
                Modifier.width(EviloLayout.DetailCoverWidth).aspectRatio(2f / 3f), onPluginDetails, onPreview = onCover)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloEllipsisText(text = item.title, modifier = title, style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, identity = item.id, enabled = active)
                DetailAuthorSourceLabels(item, authors, sourceName, authorModifier = authorLabel, sourceModifier = sourceLabel)
            }
        }
    }
}

/**
 * Scrims, titles and controls painted over a shared cover. During a page transition the cover
 * is drawn in the shared overlay above its page, so this chrome joins the overlay and fades
 * with the page instead of appearing in one frame when the cover returns to the page.
 */
@Composable
private fun mediaCoverChrome(transitions: SharedTransitionScope,
    headerVisibility: AnimatedVisibilityScope? = LocalMediaCoverHeader.current?.visibility,
    fadeWithHeader: Boolean = true): Modifier {
    val page = LocalMediaCoverTransitionContext.current?.visibility
    val header = headerVisibility?.transition
    val preview = LocalMediaCoverPreview.current
    val overlay = with(transitions) {
        // During preview, detail chrome stays above the detail cover but below the Fit image.
        Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = if (preview?.retained == true) 2.5f else 1.5f,
            renderInOverlay = {
                isTransitionActive && (preview?.retained == true ||
                    page?.transition?.let { it.currentState != it.targetState } == true ||
                    fadeWithHeader && header?.let { it.currentState != it.targetState } == true)
            })
    }
    val enter = fadeIn(EviloMotion.spatialSpec())
    val exit = fadeOut(EviloMotion.spatialSpec())
    val pageFade = if (page != null) with(page) { Modifier.animateEnterExit(enter, exit) } else Modifier
    val headerFade = if (fadeWithHeader && headerVisibility != null) with(headerVisibility) {
        Modifier.animateEnterExit(enter, exit)
    } else Modifier
    return overlay.then(pageFade).then(headerFade)
}

private data class DetailHeaderKey(val work: Any, val part: DetailHeaderPart)

@Composable
private fun detailHeaderSharedBounds(transitions: SharedTransitionScope, work: Any, part: DetailHeaderPart,
    visibility: AnimatedVisibilityScope?): Modifier = if (visibility != null) with(transitions) {
    Modifier.sharedBounds(rememberSharedContentState(DetailHeaderKey(work, part)), visibility,
        enter = fadeIn(EviloMotion.spatialSpec()), exit = fadeOut(EviloMotion.spatialSpec()),
        boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
        resizeMode = if (part == DetailHeaderPart.TITLE) SharedTransitionScope.ResizeMode.RemeasureToBounds
            else SharedTransitionScope.ResizeMode.scaleToBounds(), zIndexInOverlay = 2f)
} else Modifier

/** Compact pill actions keep details-page secondary actions visually matched to the order toggle. */
@Composable
internal fun MediaDetailActionButton(
    label: String,
    icon: ImageVector?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    tone: EviloButtonTone? = null,
    size: EviloButtonSize? = null,
    maxLines: Int = 1,
    contentDescription: String? = null,
) {
    EviloButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        tone = tone ?: if (primary) EviloButtonTone.PRIMARY else EviloButtonTone.OUTLINED,
        size = size ?: if (primary) EviloButtonSize.STANDARD else EviloButtonSize.COMPACT,
        maxLines = maxLines,
        contentDescription = contentDescription,
    )
}
