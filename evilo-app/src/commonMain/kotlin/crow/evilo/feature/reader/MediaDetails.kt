package crow.evilo.feature.reader

import androidx.compose.ui.text.style.TextAlign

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
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.progressSemantics
import crow.evilo.ui.EviloPlaceholder
import crow.evilo.ui.rememberEviloShimmer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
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
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIconButton
import crow.evilo.ui.EviloIconButtonStyle
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSoftHeading
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
private fun RowScope.DetailChapterPrimaryContent(
    ordered: OrderedDetailChapter,
    title: String,
    identity: Any,
    enabled: Boolean,
    showChevron: Boolean,
    isRead: Boolean,
    video: Boolean,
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
                stringResource(if (video) Res.string.episode_watched_state_watched else Res.string.chapter_read_state_read),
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

private data class DetailPosition(val loaded: Boolean, val position: MediaLibraryPosition? = null)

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
    downloadManager: crow.evilo.feature.downloads.OfflineDownloadManager? = null,
    scrollMode: DetailScrollMode = DetailScrollMode.PAGE, bodyPadding: Dp = pagePadding,
    sourceLanguage: String? = null) {
    val item = state.selectedItem ?: return
    val active = LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val metadata = remember(item) { mediaDetailMetadata(item) }
    val chapterProjection = remember(state.chapters) { chapterGroups(state.chapters) }
    val facts = remember(metadata, chapterProjection, state.chapterListComplete) {
        val visible = metadata.filter { it.field != MediaDetailField.CATEGORY }
        // Providers do not promise chronological order. Never guess from a list position,
        // a partial response or incomparable edition numbers.
        val latest = if (state.chapterListComplete && visible.none { it.field == MediaDetailField.LATEST_CHAPTER })
            chapterProjection.latestNumberedTitle() else null
        if (latest == null) visible else visible + MediaDetailMetadata(MediaDetailField.LATEST_CHAPTER, latest)
    }
    val latestIndex = remember(facts, chapterProjection, state.chapterListComplete) {
        if (!state.chapterListComplete) null else facts.firstOrNull { it.field == MediaDetailField.LATEST_CHAPTER }
            ?.let { chapterProjection.latestChapterIndex(it.value) }
    }
    val categoryLabel = mediaDetailFieldLabel(MediaDetailField.CATEGORY)
    val genreTags = item.tags.map(String::trim).filter(String::isNotEmpty).distinct()
    val tags = genreTags + metadata.filter { it.field == MediaDetailField.CATEGORY &&
        genreTags.none { tag -> tag.equals(it.value, ignoreCase = true) } }.map { "$categoryLabel: ${it.value}" }
    val video = state.kind in setOf(MediaKind.ANIME, MediaKind.FILM)
    // A pending lookup is not the same as an empty history: never flash Start before Resume.
    val position by key(library, work?.key) {
        produceState(DetailPosition(loaded = work == null)) {
            val workKey = work?.key ?: return@produceState
            try { library.position(workKey).collect { value = DetailPosition(loaded = true, position = it) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = DetailPosition(loaded = true) }
        }
    }
    val resume = position.position
    val detailScope = rememberCoroutineScope()
    var savingFavorite by remember(work?.key) { mutableStateOf(false) }
    var favoriteRetry by remember(work?.key) { mutableStateOf(0) }
    var favoriteReadFailed by remember(work?.key) { mutableStateOf(false) }
    var categoriesDialogOpen by remember(work?.key) { mutableStateOf(false) }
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
    var groupNamespace by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var groupValue by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var chaptersReversed by rememberSaveable(item.id) { mutableStateOf(false) }
    // A full reversal can move a row thousands of positions. Fade only the visible rows,
    // switch order at zero opacity and leave the header, search and scroll owner mounted.
    var shownReversed by remember(item.id) { mutableStateOf(chaptersReversed) }
    val orderFade = remember(item.id) { androidx.compose.animation.core.Animatable(1f) }
    val swappingOrder = shownReversed != chaptersReversed
    LaunchedEffect(item.id, chaptersReversed) {
        if (shownReversed != chaptersReversed) {
            orderFade.animateTo(0f, EviloMotion.exitSpec())
            shownReversed = chaptersReversed
        }
        if (orderFade.value < 1f) orderFade.animateTo(1f, EviloMotion.componentSpec())
    }
    var chapterQuery by rememberSaveable(item.id) { mutableStateOf("") }
    var readFilterName by rememberSaveable(item.id) { mutableStateOf(ChapterReadFilter.ALL.name) }
    val readFilter = ChapterReadFilter.entries.firstOrNull { it.name == readFilterName } ?: ChapterReadFilter.ALL
    val selectedGroup = groupValue?.let { ChapterGroupId(groupNamespace.orEmpty(), it) }
    val effectiveGroup = effectiveChapterGroup(chapterProjection.groups, selectedGroup)
    val chapters = remember(chapterProjection, effectiveGroup) { chapterProjection.entriesFor(effectiveGroup) }
    val effectiveReadFilter = if (readFilterAvailable) readFilter else ChapterReadFilter.ALL
    val showReadFilter = readFilterAvailable && chapters.isNotEmpty()
    val showChapterFilter = chapters.size > DETAIL_CHAPTER_FILTER_THRESHOLD || chapterQuery.isNotEmpty()
    val chapterFiltersActive = chapterQuery.isNotBlank() || effectiveReadFilter != ChapterReadFilter.ALL
    val animatingOrder = swappingOrder || orderFade.isRunning
    val displayedChapters = remember(
        chapters, chapterQuery, shownReversed, effectiveGroup, effectiveReadFilter, readChapterIds,
    ) {
        filterAndOrderDetailChapters(
            entries = chapters,
            rawQuery = chapterQuery,
            reversed = shownReversed,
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
    val showStart = position.loaded && !showResume && state.detailsLoaded && firstChapter != null && !needsAccess &&
        state.resumePositionFailure == null && !state.savedChapterMissing && !state.savedChapterListIncomplete
    val chapterHeaderTitle = stringResource(if (video) Res.string.anime_tab_episodes else Res.string.plan_chapter_picker)
    val showChapterControls = chapters.isNotEmpty() && (
        chapterProjection.groups.size > 1 || showReadFilter || showChapterFilter || selectingDownloads
    )
    val toolsEnabled = active && !state.busy && !selectingDownloads
    val enqueuedToast = stringResource(Res.string.downloads_enqueued_toast, 0)
    fun enqueue(entries: List<ChapterEntry>) {
        if (!active || state.busy || needsAccess || work == null || downloadManager == null || downloadSession == null) return
        val count = downloadManager.enqueue(work.key, sourceName, item,
            entries.map { it.sourceIndex to it.chapter }, downloadSession, retainSession = retainDownloadSession)
        if (count > 0) toasts.show(enqueuedToast.replaceFirst("0", count.toString()))
    }
    // Compact controls live in the fixed AppBar; the cover and its controls stay here.
    val effectiveHeaderMode = if (item.coverUrl.isNullOrBlank()) DetailHeaderMode.COMPACT else headerMode
    val headerTransition = updateTransition(effectiveHeaderMode, label = "detail-header-layout")
    val headerRetained = headerTransition.currentState != headerTransition.targetState || headerTransition.isRunning
    val favoriteSelected = pendingFavorite ?: favorited
    val favorite = if (work == null || favoriteReadFailed) null else DetailFavoriteAction(
        selected = favoriteSelected == true,
        enabled = favoriteSelected != null && !savingFavorite,
        onToggle = {
            if (toolsEnabled && favoriteSelected != null && !savingFavorite) {
                val next = !favoriteSelected
                pendingFavorite = next
                savingFavorite = true
                detailScope.launch {
                    try { library.setFavorite(work, next) }
                    catch (cancelled: CancellationException) { pendingFavorite = null; throw cancelled }
                    catch (_: Exception) { pendingFavorite = null; toasts.show(favoriteFailure, error = true) }
                    finally { savingFavorite = false }
                }
            }
        },
        onCategories = { if (toolsEnabled && favoriteSelected == true && !savingFavorite) categoriesDialogOpen = true },
    )
    val readLabel = if (showStart || showResume) stringResource(when {
        showStart && video -> Res.string.reader_start_watch_action
        showStart -> Res.string.reader_start_action
        !video -> Res.string.reader_resume_action
        resume?.videoCompleted == true -> Res.string.video_replay
        else -> Res.string.video_resume
    }) else null
    val description = item.description?.takeIf(String::isNotBlank)
    val descriptionExpanded = rememberSaveable(item.id) { mutableStateOf(false) }
    val authors = remember(item.authors) { item.authors.map(String::trim).filter(String::isNotEmpty).distinct().joinToString(", ") }
    val density = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.getTop(density)
    val titleHeight = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    val toolbarHeight = if (effectiveHeaderMode == DetailHeaderMode.FULL_WIDTH)
        with(density) { topInset.toDp() } + EviloLayout.MinimumTouchTarget else 0.dp
    val separateLabels = scrollMode != DetailScrollMode.PAGE
    val pendingChapters = state.chapters.isEmpty() && !needsAccess &&
        !state.savedChapterMissing && !state.savedChapterListIncomplete
    // Counts are for the whole work, never just the current search result or group.
    val progress = remember(state.chapters, state.chapterListComplete, readFilterAvailable, readChapterIds) {
        if (state.chapterListComplete && readFilterAvailable && state.chapters.isNotEmpty()) {
            val read = state.chapters.count { it.id in readChapterIds }
            "$read / ${state.chapters.size}"
        } else null
    }
    val lastChapter = remember(state.chapters, resume?.chapterId, showResume) {
        if (showResume) state.chapters.firstOrNull { it.id == resume.chapterId }?.title else null
    }
    Box(Modifier.fillMaxSize()) {
        MediaDetailLayout(
            mode = scrollMode, list = listState, pagePadding = pagePadding,
            headerMinimum = toolbarHeight + titleHeight + pagePadding * 2,
            readLabel = readLabel, reserveReadAction = !needsAccess && (state.busy || chapters.isNotEmpty() || showResume),
            video = video, enabled = toolsEnabled,
            favorite = favorite, suppressActions = selectingDownloads,
            jumpIdentity = listOf(item.id, effectiveGroup, shownReversed, chapterQuery, effectiveReadFilter, scrollMode),
            longList = displayedChapters.size >= 10,
            onRead = {
                if (showResume) onResume(work.key)
                else if (showStart) onChapter(firstChapter)
            },
            header = { limit ->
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
                            Column(contentWidth.fillMaxWidth()) {
                                MediaDetailHeader(item, images, coverTransitions, shareCovers, onPluginDetails,
                                    mode, headerKey, authors, sourceName, sourceLanguage, pagePadding, bodyPadding, limit,
                                    separateLabels = separateLabels, list = listState, onCover = { if (showHeader) onCover(it) })
                            }
                        }
                    }
                }
            },
            metadata = {
                Column(Modifier.fillMaxWidth().padding(horizontal = bodyPadding).animateContentSize(EviloMotion.spatialSpec()),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    if (separateLabels && effectiveHeaderMode == DetailHeaderMode.FULL_WIDTH) {
                        DetailAuthorSourceLabels(item, authors, sourceName, sourceLanguage)
                    }
                    MediaDetailFacts(facts, state.kind, progress, lastChapter,
                        latestEnabled = toolsEnabled && !needsAccess && state.detailsLoaded,
                        onLatest = latestIndex?.let { index -> { onChapter(index) } })
                    if (tags.isNotEmpty()) FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        tags.forEach { tag ->
                            Surface(shape = MaterialTheme.shapes.extraSmall, color = colors.primaryContainer,
                                border = BorderStroke(EviloLayout.BorderWidth, colors.primary.copy(alpha = .32f)),
                                contentColor = colors.onPrimaryContainer) {
                                EviloEllipsisText(text = tag, copyText = tag,
                                    modifier = Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer,
                                    maxLines = 1, identity = item.id to tag, enabled = active)
                            }
                        }
                    }
                }
            },
            description = if (description == null) null else ({
                Box(Modifier.padding(horizontal = bodyPadding)) {
                    ExpandableMediaDescription(description, item.id.toString(), descriptionExpanded)
                }
            }),
        ) {
            if (needsAccess) item(key = "access") {
                Box(Modifier.padding(horizontal = bodyPadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    PluginAccessNotice(state, configuration, onAccess, onInteraction = onAccessInteraction)
                }
            }
            if (state.savedChapterMissing || state.savedChapterListIncomplete) item(key = "saved-chapter-status") {
                Column(Modifier.padding(horizontal = bodyPadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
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
                Column(Modifier.padding(horizontal = bodyPadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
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
            if (favoriteReadFailed || pluginEntries.isNotEmpty()) item(key = "work-actions") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = bodyPadding).animateItem(
                        fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    // Recovery needs the full sentence, not a disabled icon in the bottom row.
                    if (favoriteReadFailed) MediaDetailActionButton(
                        label = stringResource(Res.string.library_storage_failed),
                        icon = EviloIcons.Refresh, enabled = active, maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { favoriteReadFailed = false; favoriteRetry++ },
                    )
                    if (pluginEntries.isNotEmpty()) FlowRow(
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
                ChapterToolbar(
                    chapterHeaderTitle, displayedChapters.size.toString(), if (video) EviloIcons.Episodes else EviloIcons.kind(state.kind),
                    showActions = canBatchDownload && !selectingDownloads, enabled = toolsEnabled,
                    onDownload = { enqueue(chapters.filterNot { it.chapter.id in downloadedIds }) },
                    onSelect = { selectedDownloadIds = emptySet(); selectingDownloads = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = bodyPadding)
                        .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                            fadeOutSpec = EviloMotion.exitSpec()).animateContentSize(EviloMotion.componentSpec()),
                )
            }
            if (showChapterControls) item(key = "chapter-controls") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = bodyPadding).animateItem(
                        fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()).animateContentSize(EviloMotion.componentSpec()),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    if (chapterProjection.groups.size > 1) {
                        ChapterGroupSelector(chapterProjection.groups, effectiveGroup, {
                            groupNamespace = it.namespace
                            groupValue = it.value
                        }, enabled = toolsEnabled, horizontalPadding = 0.dp)
                    }
                    if (showReadFilter) {
                        ChapterReadFilterSelector(
                            selected = effectiveReadFilter,
                            onSelect = { readFilterName = it.name },
                            enabled = toolsEnabled, horizontalPadding = 0.dp,
                            episode = video,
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
                                enabled = toolsEnabled, showHistory = false, filled = true,
                            )
                            EviloIconButton(
                                icon = EviloIcons.Down, iconRotationDegrees = if (chaptersReversed) 180f else 0f,
                                contentDescription = stringResource(if (chaptersReversed) Res.string.reader_chapter_order_desc
                                    else Res.string.reader_chapter_order_asc),
                                onClick = { chaptersReversed = !chaptersReversed }, enabled = toolsEnabled,
                                style = EviloIconButtonStyle.FILLED,
                            )
                        }
                    }
                    AnimatedVisibility(selectingDownloads,
                        modifier = Modifier.eviloTransitionInput(selectingDownloads),
                        enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
                        FlowRow(Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            if (canBatchDownload) {
                                MediaDetailActionButton(
                                    label = stringResource(Res.string.downloads_download_selected, selectedDownloadIds.size),
                                    icon = EviloIcons.Download,
                                    enabled = active && !state.busy && selectedDownloadIds.isNotEmpty(),
                                    tone = EviloButtonTone.PRIMARY,
                                    onClick = {
                                        enqueue(chapters.filter { it.chapter.id in selectedDownloadIds })
                                        selectingDownloads = false
                                        selectedDownloadIds = emptySet()
                                    },
                                )
                                MediaDetailActionButton(
                                    label = stringResource(if (allVisibleSelected) Res.string.downloads_selection_all_selected
                                        else Res.string.downloads_select_all),
                                    icon = if (allVisibleSelected) EviloIcons.CheckCircle else EviloIcons.Check,
                                    enabled = active && !state.busy && visibleSelectableChapterIds.isNotEmpty() && !allVisibleSelected,
                                    onClick = { selectedDownloadIds = selectedDownloadIds + visibleSelectableChapterIds },
                                )
                                MediaDetailActionButton(
                                    label = stringResource(Res.string.downloads_clear_selection),
                                    icon = EviloIcons.Close,
                                    enabled = active && !state.busy && selectedDownloadIds.isNotEmpty(),
                                    onClick = { selectedDownloadIds = emptySet() },
                                )
                            }
                            MediaDetailActionButton(
                                label = stringResource(Res.string.downloads_select_done),
                                icon = null, enabled = active, tone = EviloButtonTone.ACCENT,
                                onClick = { selectingDownloads = false; selectedDownloadIds = emptySet() },
                            )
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
                    modifier = Modifier.padding(horizontal = bodyPadding),
                    compact = true,
                ) {
                    MediaDetailActionButton(
                        label = stringResource(Res.string.reader_chapter_clear_filters),
                        icon = null,
                        enabled = active,
                        onClick = {
                            chapterQuery = ""
                            readFilterName = ChapterReadFilter.ALL.name
                        },
                    )
                }
            }
            if (pendingChapters && state.busy) item(key = "chapter-placeholders") {
                ChapterPlaceholders(Modifier.fillMaxWidth().padding(horizontal = bodyPadding)
                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = null, fadeOutSpec = EviloMotion.exitSpec()))
            }
            if (pendingChapters && !state.busy) item(key = "chapter-status") {
                EviloContentTransition(state, contentKey = { mediaLoadPhase(it.busy, it.error, false) },
                    label = "chapter-load-state", inlineContent = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = bodyPadding)
                        .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = null,
                            fadeOutSpec = EviloMotion.exitSpec())) { displayed ->
                    if (displayed.error != null) MediaLoadFailure(displayed, onRetry,
                        // A failed details request leaves the chapter area empty too; name the
                        // request that actually failed instead of blaming the chapter list.
                        title = if (displayed.detailsLoaded) stringResource(Res.string.source_chapter_list_failed)
                        else mediaFailureTitle(displayed.page))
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
                val rowColor by animateColorAsState(when {
                    selectingDownloads && isSelectedForDownload -> colors.primaryContainer
                    !selectingDownloads && chapter.id == resume?.chapterId -> colors.primaryContainer.copy(alpha = .48f)
                    else -> Color.Transparent
                }, EviloMotion.componentSpec(), label = "chapter-highlight")
                Box(Modifier.padding(horizontal = bodyPadding)
                    .animateItem(fadeInSpec = if (animatingOrder) null else EviloMotion.componentSpec(),
                        placementSpec = if (animatingOrder) null else EviloMotion.spatialSpec(),
                        fadeOutSpec = if (animatingOrder) null else EviloMotion.exitSpec())
                    .graphicsLayer { alpha = orderFade.value }
                    .eviloTransitionInput(!animatingOrder)
                    .clip(MaterialTheme.shapes.small).background(rowColor)) {
                    Row(Modifier.fillMaxWidth().padding(end = EviloSpacing.ExtraSmall),
                        verticalAlignment = Alignment.CenterVertically) {
                        val showChevron = bookmark == null && !canDownloadChapter
                        if (selectingDownloads && canDownloadChapter) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(MaterialTheme.shapes.small)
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
                                    DetailChapterPrimaryContent(ordered, rowTitle, item.id to chapter.id, rowEnabled, showChevron, isRead, video)
                                }
                            }
                        } else {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .clip(MaterialTheme.shapes.small)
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
                                DetailChapterPrimaryContent(ordered, rowTitle, item.id to chapter.id, rowEnabled, showChevron, isRead, video)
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
                                chapterTitle = rowTitle, episode = video,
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
            onDismiss = { categoriesDialogOpen = false },
        )
    }
}

/** Only the missing section is busy. Keep the title, artwork and any existing facts readable. */
@Composable
private fun ChapterPlaceholders(modifier: Modifier) {
    val loading = stringResource(Res.string.source_loading_content)
    val phase = rememberEviloShimmer()
    Column(modifier.progressSemantics().semantics {
        contentDescription = loading
        liveRegion = LiveRegionMode.Polite
    }, verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Row(Modifier.fillMaxWidth().height(EviloLayout.CompactActionHeight),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            EviloPlaceholder(phase, Modifier.fillMaxWidth(.25f).height(EviloSpacing.Large))
            EviloPlaceholder(phase, Modifier.fillMaxWidth(.4f).height(EviloSpacing.ExtraLarge))
        }
        for (width in listOf(.52f, .72f, .4f)) {
            Row(Modifier.fillMaxWidth().height(EviloLayout.MinimumTouchTarget).padding(horizontal = EviloSpacing.Small),
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically) {
                EviloPlaceholder(phase, Modifier.size(EviloSpacing.ExtraLarge))
                Box(Modifier.weight(1f)) { EviloPlaceholder(phase, Modifier.fillMaxWidth(width).height(EviloSpacing.Medium)) }
                EviloPlaceholder(phase, Modifier.size(EviloLayout.InlineIconSize))
            }
        }
    }
}

@Composable
private fun MediaDetailHeader(item: MediaItem, images: SessionImages, coverTransitions: SharedTransitionScope,
    shareCovers: Boolean, onPluginDetails: (() -> Unit)?, mode: DetailHeaderMode, headerKey: Any,
    authors: String, sourceName: String, sourceLanguage: String?, pagePadding: Dp, bodyPadding: Dp, heightLimit: Dp, separateLabels: Boolean,
    list: LazyListState, onCover: (MediaCoverPreviewTarget) -> Unit) {
    val header = LocalMediaCoverHeader.current
    val active = LocalEviloPageActive.current && header?.retained != true
    val title = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.TITLE, header?.visibility)
    val authorLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.AUTHORS, header?.visibility)
    val sourceLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.SOURCE, header?.visibility)
    if (item.coverUrl.isNullOrBlank()) {
        Column(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = pagePadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            EviloEllipsisText(text = item.title, copyText = item.title, modifier = title.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall,
                maxLines = 3, identity = item.id, enabled = active, textAlign = TextAlign.Center)
            DetailAuthorSourceLabels(item, authors, sourceName, sourceLanguage, authorModifier = authorLabel,
                sourceModifier = sourceLabel, compact = true)
        }
    } else if (mode == DetailHeaderMode.FULL_WIDTH) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            // Bound a portrait cover's height on tablets without subcomposing the artwork
            // inside another BoxWithConstraints during the shared lookahead pass.
            Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
                val height = (constraints.maxWidth * 0.75f).toInt().coerceIn(224.dp.roundToPx(), 360.dp.roundToPx())
                    .coerceAtMost(heightLimit.roundToPx().coerceAtLeast(1))
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }) {
                val density = LocalDensity.current
                val top = WindowInsets.safeDrawing.getTop(density)
                val toolbar = with(density) { top.toDp() } + EviloLayout.MinimumTouchTarget + EviloSpacing.Small
                MediaCover(item, images, coverTransitions, shareCovers, Modifier.fillMaxSize(), onPluginDetails,
                    shape = RectangleShape, onPreview = onCover, toolbarHeight = toolbar, titleWithCover = false) { height ->
                    // The scrim travels inside the cover, not on an independent overlay over the destination list.
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
                    val line = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
                    val space = height - toolbar
                    val tight = space < line * 2 + pagePadding
                    val inset = if (tight) EviloSpacing.ExtraSmall else pagePadding
                    // The cover travels with the page; the toolbar is fixed. Ease the title between
                    // the two controls before either its first or second line can reach them.
                    val safe = WindowInsets.safeDrawing
                    val direction = LocalLayoutDirection.current
                    val cutout = maxOf(safe.getLeft(density, direction), safe.getRight(density, direction))
                    val lines = if (tight) 1 else 2
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = inset).layout { text, constraints ->
                        val scrolled = when {
                            separateLabels -> 0
                            list.firstVisibleItemIndex != 0 -> height.roundToPx()
                            else -> list.firstVisibleItemScrollOffset
                        }
                        val clearance = (space - inset - line * lines).toPx() - scrolled
                        val progress = (1f - clearance / EviloSpacing.Section.toPx()).coerceIn(0f, 1f)
                        val edge = maxOf(bodyPadding.roundToPx(), cutout)
                        val controlInset = cutout + (EviloLayout.MinimumTouchTarget + EviloSpacing.Large).roundToPx()
                        val side = (edge + (controlInset - edge).coerceAtLeast(0) * progress).toInt()
                            .coerceAtMost(constraints.maxWidth / 2)
                        val placeable = text.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth - side * 2))
                        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(side, 0) }
                    }) {
                        EviloEllipsisText(text = item.title, copyText = item.title, modifier = title,
                            color = Color.White, style = if (tight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            maxLines = lines, identity = item.id, enabled = active)
                    }
                }
            }
            if (!separateLabels) DetailAuthorSourceLabels(item, authors, sourceName, sourceLanguage, Modifier.padding(horizontal = bodyPadding), authorLabel, sourceLabel)
        }
    } else {
        val topPadding = if (heightLimit < 128.dp) EviloSpacing.ExtraSmall else pagePadding
        val available = heightLimit - topPadding
        val coverWidth = (available * (2f / 3f)).coerceIn(EviloLayout.MinimumTouchTarget, EviloLayout.DetailCoverWidth)
        val titleHeight = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
        Row(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = topPadding),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically) {
            MediaCover(item, images, coverTransitions, shareCovers,
                Modifier.width(coverWidth).aspectRatio(2f / 3f), onPluginDetails, onPreview = onCover)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                EviloEllipsisText(text = item.title, modifier = title.fillMaxWidth(), style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center, maxLines = if (available >= titleHeight * 2) 2 else 1,
                    identity = item.id, enabled = active, copyText = item.title)
                DetailAuthorSourceLabels(item, authors, sourceName, sourceLanguage, authorModifier = authorLabel,
                    sourceModifier = sourceLabel, compact = true)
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

/** Keep both labels rather than wrapping the action group just to accommodate its decorative icons. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChapterToolbar(title: String, count: String, icon: ImageVector, showActions: Boolean, enabled: Boolean,
    onDownload: () -> Unit, onSelect: () -> Unit, modifier: Modifier) {
    val download = stringResource(Res.string.downloads_download_all)
    val select = stringResource(Res.string.downloads_select_mode_compact)
    val typography = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val iconSlot = EviloLayout.InlineIconSize + EviloSpacing.ExtraSmall
        val textWidth = with(density) {
            val heading = measurer.measure(title, typography.titleMedium, softWrap = false).size.width
            val other = listOf(count, download, select).sumOf {
                measurer.measure(it, typography.labelMedium, softWrap = false).size.width
            }
            (heading + other).toDp()
        }
        val headingSpace = EviloSpacing.Medium + iconSlot + EviloSpacing.ExtraSmall + EviloSpacing.Small * 3
        val compactWidth = textWidth + headingSpace + EviloSpacing.Small * 5 + EviloSpacing.ExtraSmall
        val showIcons = maxWidth >= compactWidth + iconSlot * 2 || maxWidth < compactWidth
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), itemVerticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).padding(end = EviloSpacing.ExtraSmall),
                contentAlignment = Alignment.CenterStart) {
                EviloSoftHeading(icon, title, count = count, maxLines = 1)
            }
            AnimatedVisibility(showActions, modifier = Modifier.eviloTransitionInput(showActions),
                enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), itemVerticalAlignment = Alignment.CenterVertically) {
                    MediaDetailActionButton(download, if (showIcons) EviloIcons.Download else null, enabled,
                        onDownload, tone = EviloButtonTone.FILLED, size = EviloButtonSize.TOOLBAR)
                    MediaDetailActionButton(select, if (showIcons) EviloIcons.CheckCircle else null, enabled,
                        onSelect, tone = EviloButtonTone.FILLED, size = EviloButtonSize.TOOLBAR, contentDescription = stringResource(Res.string.downloads_select_mode))
                }
            }
        }
    }
}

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
