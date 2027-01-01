package crow.evilo.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.HomeCapsuleClearance
import crow.evilo.feature.browse.homeNavigation
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.feature.browse.observeHomeCapsuleScroll
import crow.evilo.feature.reader.formatVideoTime
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloCountBadge
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloInlineRetry
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSectionLabel
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloPageFooter
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.pageFooterState
import crow.evilo.ui.PageFooterState
import crow.evilo.ui.rememberMatchWindowQuery
import crow.evilo.ui.rememberWindowPaging
import crow.evilo.ui.WindowPage
import crow.evilo.ui.WindowQuery
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** [completed] and [total] describe the running check. Nullable counts describe the last completed check. */
internal data class MyUpdatesPresentation(
    val running: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val failures: List<MyUpdateFailure> = emptyList(),
    val newChapterCount: Int? = null,
    val failureCount: Int? = null,
    val storageError: String? = null,
    val otherCheckRunning: Boolean = false,
    val otherCheckKind: String? = null,
)

/** Display-ready text and an optional action supplied by the refresh owner. */
internal data class MyUpdateFailure(
    val label: String,
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/** The caller owns the AppBar and saves this page under its own destination and type. */
@Composable
internal fun MyLibraryScreen(
    section: MyLibrarySection,
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    refresh: MyUpdatesPresentation = MyUpdatesPresentation(),
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val active = enabled && LocalEviloPageActive.current
    key(section, kind) {
        when (section) {
            MyLibrarySection.HISTORY -> MyHistory(kind, library, onOpen, active, modifier)
            MyLibrarySection.FAVORITES -> MyFavorites(kind, library, onOpen, active, modifier)
            MyLibrarySection.UPDATES -> MyUpdates(kind, library, onOpen, refresh, onRefresh, active, modifier)
        }
    }
}

private val ReadingKinds = setOf(MediaKind.MANGA, MediaKind.NOVEL)

/** User-facing playback progress only; opaque source chapter IDs stay out of the history caption. */
internal fun historyVideoCaption(position: MediaLibraryPosition, completedLabel: String): String? {
    val positionMs = position.videoPositionMs ?: return null
    if (position.videoCompleted) return completedLabel
    val duration = position.videoDurationMs?.let { " / " + formatVideoTime(it) }.orEmpty()
    return formatVideoTime(positionMs) + duration
}

internal fun matchesLibraryFilter(work: MediaLibraryWorkSnapshot, rawQuery: String): Boolean =
    libraryWorkMatchesFilter(work, rawQuery)

internal fun matchesBookmarkFilter(entry: MediaLibraryBookmark, rawQuery: String): Boolean =
    libraryBookmarkMatchesFilter(entry, rawQuery)

internal fun matchesUpdateFilter(entry: MediaLibraryUpdate, rawQuery: String): Boolean =
    libraryUpdateMatchesFilter(entry, rawQuery)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyHistory(
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    enabled: Boolean,
    modifier: Modifier,
) {
    var filterQuery by rememberSaveable(kind) { mutableStateOf("") }
    var sort by rememberSaveable(kind) { mutableStateOf(LibrarySort.RECENT) }
    val needle = filterQuery.trim()
    val paging = rememberWindowPaging()
    val query = rememberMatchWindowQuery(library, Triple(kind, needle, sort), paging) { limit ->
        library.sortedHistoryWindow(kind, needle, sort, limit)
    }
    ScrollToTopOnSortChange(paging.list, sort, query.loading)
    val rows = query.page?.rows.orEmpty()
    val showFilters = query.loading || rows.isNotEmpty() || filterQuery.isNotEmpty() || sort != LibrarySort.RECENT
    val count = query.sortableListCount(needle)
    val zone = TimeZone.currentSystemDefault()
    val groups = remember(rows, zone, sort) {
        rows.groupBy { if (sort == LibrarySort.TITLE) null else it.readAtEpochMillis.libraryDay(zone) }
    }
    val removal = remember(library) { MyRemovalState() }
    MyLibraryList(modifier, paging.list, query.initialLoad, enabled, removal) {
        if (showFilters) item("history-filter") {
            LibrarySortControl(
                description = stringResource(Res.string.library_sort_history),
                current = sort,
                onSelect = { sort = it },
                query = filterQuery,
                onQueryChange = { filterQuery = it },
                enabled = enabled,
            )
        }
        if (rows.isNotEmpty()) item("history-controls") {
            val colors = MaterialTheme.colorScheme
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                // Keep the count with the heading. At large font scales wrap the action as a unit.
                Box(Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).padding(end = EviloSpacing.Small),
                    contentAlignment = Alignment.CenterStart) {
                    EviloSectionLabel(stringResource(Res.string.my_history_section_title), count)
                }
                TextButton(
                    onClick = { removal.request = MyRemoval.ClearHistory(kind) },
                    enabled = enabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                    contentPadding = PaddingValues(horizontal = EviloSpacing.Small),
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Delete, null, Modifier.size(EviloLayout.InlineIconSize))
                    Text(stringResource(Res.string.my_history_clear), Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.labelMedium, maxLines = 2)
                }
            }
        }
        if (rows.isEmpty() && !query.loading && !query.failed) item("history-empty") {
            if (filterQuery.isNotBlank()) {
                EviloEmptyState(
                    icon = EviloIcons.Search,
                    title = stringResource(Res.string.library_filter_empty_title),
                    description = stringResource(Res.string.library_filter_empty_description, filterQuery.trim()),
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
            } else {
                EviloEmptyState(EviloIcons.History,
                    stringResource(if (kind in ReadingKinds) Res.string.my_history_empty else Res.string.my_video_history_empty),
                    stringResource(if (kind in ReadingKinds) Res.string.my_history_empty_description else Res.string.my_video_history_description))
            }
        }
        groups.forEach { (day, entries) ->
            if (day != null) item("history-day:$day") { LibraryDayHeader(day) }
            items(entries, key = { "history:${it.work.key.savedKey()}" }) { entry ->
                val time = entry.readAtEpochMillis.libraryTime(zone)
                val timestamp = if (day != null) time else {
                    val date = libraryDayLabel(entry.readAtEpochMillis.libraryDay(zone), zone)
                    stringResource(Res.string.library_history_date_time, date, time)
                }
                MyWorkCard(entry.work, onClick = { onOpen(entry.work, MediaLibraryOpenTarget.Details) },
                    actionLabel = stringResource(Res.string.my_open_details), enabled = enabled,
                    modifier = Modifier.animateItem(),
                    timestamp = timestamp,
                    caption = entry.position.videoPositionMs?.let {
                        historyVideoCaption(entry.position, stringResource(Res.string.video_completed))
                    },
                    completed = entry.position.videoCompleted,
                    onResume = { onOpen(entry.work, MediaLibraryOpenTarget.Resume) },
                    onRemove = { removal.request = MyRemoval.History(entry.work) },
                    removeDescription = stringResource(Res.string.my_history_remove_work, entry.work.displayTitle()))
            }
        }
        myQueryStatus("history", query, enabled, paging::loadMore)
    }
    MyRemovalDialog(removal, library, enabled)
}

@Composable
private fun MyFavorites(
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    enabled: Boolean,
    modifier: Modifier,
) {
    if (!kind.homeNavigation.chapterBookmarks) {
        MyFavoriteWorks(kind, library, onOpen, shelf = false, enabled = enabled, modifier = modifier)
        return
    }
    var chapters by rememberSaveable { mutableStateOf(false) }
    val savedLists = rememberSaveableStateHolder()
    Column(modifier.fillMaxSize()) {
        MyFavoritesTabs(chapters, enabled) { chapters = it }
        EviloContentTransition(
            targetState = chapters,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "favorites-section",
            direction = { from, to -> if (to == from) 0 else if (to) 1 else -1 },
        ) { showingChapters ->
            savedLists.SaveableStateProvider(if (showingChapters) "chapters" else "bookshelf") {
                if (showingChapters) MyChapterBookmarks(kind, library, onOpen, enabled, Modifier.fillMaxSize())
                else MyFavoriteWorks(kind, library, onOpen, shelf = true, enabled = enabled, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun MyFavoritesTabs(chapters: Boolean, enabled: Boolean, onSelect: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = EviloSpacing.Medium), contentAlignment = Alignment.TopCenter) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        EviloSingleChoice(
            title = stringResource(Res.string.library_favorites_tabs),
            current = chapters,
            choices = listOf(
                false to stringResource(Res.string.my_shelf),
                true to stringResource(Res.string.my_chapter_bookmarks),
            ),
            enabled = enabled,
            onSelect = onSelect,
            modifier = Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxWidth().padding(horizontal = padding),
        )
    }
}

@Composable
private fun MyFavoriteWorks(
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    shelf: Boolean,
    enabled: Boolean,
    modifier: Modifier,
) {
    val categories by remember(library) { library.categories() }.collectAsState(emptyList())
    var selectedCategoryId by rememberSaveable(kind) { mutableStateOf<Long?>(null) }
    var filterQuery by rememberSaveable(kind) { mutableStateOf("") }
    var sort by rememberSaveable(kind) { mutableStateOf(LibrarySort.RECENT) }
    val selectedCategory = categories.firstOrNull { it.id == selectedCategoryId }
    val effectiveCategoryId = selectedCategory?.id
    LaunchedEffect(effectiveCategoryId, selectedCategoryId) {
        if (selectedCategoryId != null && effectiveCategoryId == null) selectedCategoryId = null
    }
    var manageCategoriesOpen by remember { mutableStateOf(false) }
    var assignCategoriesWork by remember { mutableStateOf<MediaLibraryWorkSnapshot?>(null) }

    val paging = rememberWindowPaging()
    val needle = filterQuery.trim()
    val query = rememberMatchWindowQuery(library, Triple(kind, effectiveCategoryId, needle) to sort, paging) { limit ->
        library.sortedFavoritesWindow(kind, effectiveCategoryId, needle, sort, limit)
    }
    ScrollToTopOnSortChange(paging.list, sort, query.loading)
    val rows = query.page?.rows.orEmpty()
    val showFilters = query.loading || rows.isNotEmpty() || filterQuery.isNotEmpty() || sort != LibrarySort.RECENT
    val count = query.sortableListCount(needle)
    val removal = remember(library) { MyRemovalState() }
    Column(modifier.fillMaxSize()) {
        MyCategoryChips(
            categories = categories,
            selectedCategoryId = effectiveCategoryId,
            enabled = enabled,
            onSelect = { selectedCategoryId = it },
            onManage = { manageCategoriesOpen = true },
            modifier = if (shelf) Modifier else Modifier.padding(top = EviloSpacing.Medium),
        )
        MyLibraryList(Modifier.weight(1f), paging.list, query.initialLoad, enabled, removal) {
            if (showFilters) item("favorites-filter") {
                LibrarySortControl(
                    description = stringResource(Res.string.library_sort_favorites),
                    current = sort,
                    onSelect = { sort = it },
                    query = filterQuery,
                    onQueryChange = { filterQuery = it },
                    enabled = enabled,
                    count = count,
                )
            }
            if (rows.isEmpty() && !query.loading && !query.failed) item("favorites-empty") {
                if (filterQuery.isNotBlank()) {
                    EviloEmptyState(
                        icon = EviloIcons.Search,
                        title = stringResource(Res.string.library_filter_empty_title),
                        description = stringResource(Res.string.library_filter_empty_description, filterQuery.trim()),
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
                } else if (selectedCategory != null) {
                    EviloEmptyState(
                        icon = EviloIcons.Folder,
                        title = stringResource(Res.string.category_empty_title, selectedCategory.name),
                        description = stringResource(Res.string.category_empty_description),
                    ) {
                        OutlinedButton(
                            enabled = enabled,
                            onClick = { selectedCategoryId = null },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Folder, null, Modifier.size(18.dp))
                            Text(stringResource(Res.string.category_show_all), Modifier.padding(start = 6.dp))
                        }
                    }
                } else {
                    EviloEmptyState(if (shelf) EviloIcons.Book else EviloIcons.Favorite,
                        stringResource(if (shelf) Res.string.my_shelf_empty else Res.string.my_favorites_empty),
                        stringResource(Res.string.my_favorites_empty_description))
                }
            }
            items(rows, key = { "favorite:${it.work.key.savedKey()}" }) { entry ->
                MyFavoriteRow(
                    library = library,
                    work = entry.work,
                    onOpen = onOpen,
                    enabled = enabled,
                    modifier = Modifier.animateItem(),
                    onCategories = { assignCategoriesWork = entry.work },
                    onRemove = { removal.request = MyRemoval.Favorite(entry.work) },
                )
            }
            myQueryStatus("favorites", query, enabled, paging::loadMore)
        }
    }
    MyRemovalDialog(removal, library, enabled)
    if (manageCategoriesOpen && enabled) {
        CategoryManagementDialog(library = library, onDismiss = { manageCategoriesOpen = false })
    }
    val assigning = assignCategoriesWork
    if (assigning != null && enabled) {
        WorkCategoriesDialog(
            library = library,
            work = assigning,
            onManageCategories = {
                assignCategoriesWork = null
                manageCategoriesOpen = true
            },
            onDismiss = { assignCategoriesWork = null },
        )
    }
}

/** Keep user-authored category names on one compact filter pill. */
private val CategoryFilterMaxWidth = 280.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyCategoryChips(
    categories: List<MediaLibraryCategory>,
    selectedCategoryId: Long?,
    enabled: Boolean,
    onSelect: (Long?) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val colors = MaterialTheme.colorScheme
        val categoryColors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface, labelColor = colors.onSurface, iconColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary,
            selectedLeadingIconColor = colors.onPrimary,
            disabledSelectedContainerColor = colors.primaryContainer,
        )
        FlowRow(
            Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxWidth().padding(horizontal = padding),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            FilterChip(
                selected = selectedCategoryId == null, colors = categoryColors,
                leadingIcon = { Icon(EviloIcons.Episodes, null, Modifier.size(EviloLayout.InlineIconSize)) },
                onClick = { onSelect(null) },
                enabled = enabled,
                label = { Text(stringResource(Res.string.category_all)) },
            )
            categories.forEach { category ->
                FilterChip(
                    selected = selectedCategoryId == category.id, colors = categoryColors,
                    onClick = { onSelect(if (selectedCategoryId == category.id) null else category.id) },
                    enabled = enabled,
                    modifier = Modifier.widthIn(max = CategoryFilterMaxWidth),
                    label = {
                        Text(category.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingIcon = { Icon(EviloIcons.Folder, null) },
                )
            }
            FilterChip(
                selected = false, colors = categoryColors,
                onClick = onManage,
                enabled = enabled,
                label = { Text(stringResource(Res.string.category_manage)) },
                leadingIcon = { Icon(EviloIcons.Add, null) },
            )
        }
    }
}

@Composable
internal fun MyChapterBookmarks(
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    enabled: Boolean,
    modifier: Modifier,
) {
    var filterQuery by rememberSaveable(kind) { mutableStateOf("") }
    val needle = filterQuery.trim()
    val paging = rememberWindowPaging()
    val query = rememberMatchWindowQuery(library, kind to needle, paging) { limit ->
        if (needle.isEmpty()) library.bookmarksWindow(kind, limit).map { LibraryMatchWindow(it) }
        else library.bookmarksWindowMatching(kind, needle, limit)
    }
    val rows = query.page?.rows.orEmpty()
    val removal = remember(library) { MyRemovalState() }
    MyLibraryList(modifier, paging.list, query.initialLoad, enabled, removal) {
        if (rows.isNotEmpty() || filterQuery.isNotEmpty()) item("bookmarks-filter") {
            EviloSearchField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                hint = stringResource(Res.string.library_filter_hint),
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                showHistory = false,
            )
        }
        myCount("bookmarks", query.page, query.total)
        if (rows.isEmpty() && !query.loading && !query.failed) item("bookmarks-empty") {
            if (filterQuery.isNotBlank()) {
                EviloEmptyState(
                    icon = EviloIcons.Search,
                    title = stringResource(Res.string.library_filter_empty_title),
                    description = stringResource(Res.string.library_filter_empty_description, filterQuery.trim()),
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
            } else {
                EviloEmptyState(EviloIcons.Bookmark, stringResource(Res.string.my_chapter_bookmarks_empty),
                    stringResource(Res.string.my_chapter_bookmarks_hint))
            }
        }
        items(rows, key = { "bookmark:${it.work.key.savedKey()}:${it.chapter.id}" }) { entry ->
            val chapterTitle = entry.displayChapterTitle()
            MyWorkCard(entry.work, onClick = { onOpen(entry.work, MediaLibraryOpenTarget.Chapter(entry.chapter.id)) },
                actionLabel = stringResource(Res.string.my_chapter_bookmark_open), enabled = enabled,
                modifier = Modifier.animateItem(), subtitle = chapterTitle,
                timestamp = libraryDayLabel(entry.addedAtEpochMillis.libraryDay()),
                onRemove = { removal.request = MyRemoval.Bookmark(entry) },
                removeDescription = stringResource(Res.string.my_chapter_bookmark_remove_named, chapterTitle))
        }
        myQueryStatus("bookmarks", query, enabled, paging::loadMore)
    }
    MyRemovalDialog(removal, library, enabled)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MyUpdates(
    kind: MediaKind,
    library: MediaLibraryStore,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    refresh: MyUpdatesPresentation,
    onRefresh: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier,
) {
    var filterQuery by rememberSaveable(kind) { mutableStateOf("") }
    val needle = filterQuery.trim()
    val paging = rememberWindowPaging()
    val query = rememberMatchWindowQuery(library, kind to needle, paging) { limit ->
        if (needle.isEmpty()) library.updatesWindow(kind, limit).map { LibraryMatchWindow(it) }
        else library.updatesWindowMatching(kind, needle, limit)
    }
    val rows = query.page?.rows.orEmpty()
    val zone = TimeZone.currentSystemDefault()
    val groups = remember(rows, zone) { rows.groupBy { it.discoveredAtEpochMillis.libraryDay(zone) } }
    var showFailures by rememberSaveable { mutableStateOf(false) }
    val hasStatusBanner = refresh.running || refresh.otherCheckRunning ||
        refresh.newChapterCount != null || refresh.failureCount != null ||
        !refresh.storageError.isNullOrBlank() || refresh.failures.isNotEmpty()
    val pullState = rememberPullToRefreshState()
    val listContent: @Composable (Modifier) -> Unit = { listModifier ->
        MyLibraryList(listModifier, paging.list, query.initialLoad, enabled) {
            item("updates-status") {
                AnimatedVisibility(
                    visible = hasStatusBanner,
                    enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                    exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                ) {
                    MyUpdatesStatusBanner(
                        refresh = refresh,
                        showFailures = showFailures,
                        enabled = enabled,
                        onToggleFailures = { showFailures = !showFailures },
                    )
                }
            }
            if (rows.isNotEmpty() || filterQuery.isNotEmpty()) item("updates-filter") {
                EviloSearchField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    hint = stringResource(Res.string.library_filter_hint),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    showHistory = false,
                )
            }
            myCount("updates", query.page, query.total)
            if (rows.isEmpty() && !query.loading && !query.failed && !refresh.running) item("updates-empty") {
                if (filterQuery.isNotBlank()) {
                    EviloEmptyState(
                        icon = EviloIcons.Search,
                        title = stringResource(Res.string.library_filter_empty_title),
                        description = stringResource(Res.string.library_filter_empty_description, filterQuery.trim()),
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
                } else {
                    EviloEmptyState(
                        icon = EviloIcons.Updates,
                        title = stringResource(Res.string.my_updates_empty),
                        description = stringResource(Res.string.my_updates_empty_description),
                        action = {
                            if (onRefresh != null) {
                                EviloButton(
                                    label = stringResource(Res.string.my_updates_refresh),
                                    icon = EviloIcons.Refresh,
                                    onClick = onRefresh,
                                    enabled = enabled && !refresh.otherCheckRunning,
                                    tone = EviloButtonTone.ACCENT,
                                    maxLines = 2,
                                )
                            }
                        },
                    )
                }
            }
            groups.forEach { (day, entries) ->
                item("updates-day:$day") { LibraryDayHeader(day, Modifier.animateItem()) }
                items(entries, key = { "update:${it.work.key.savedKey()}:${it.chapter.id}" }) { entry ->
                    val reading = kind in ReadingKinds
                    val chapter = entry.chapter.title
                    val label = if (chapter.isBlank()) {
                        stringResource(if (reading) Res.string.my_updates_new_chapter else Res.string.my_updates_new_episode)
                    } else stringResource(if (reading) Res.string.my_updates_chapter_title else Res.string.my_updates_episode_title, chapter)
                    MyWorkCard(
                        entry.work,
                        onClick = { onOpen(entry.work, MediaLibraryOpenTarget.Chapter(entry.chapter.id)) },
                        actionLabel = stringResource(Res.string.my_open_update),
                        enabled = enabled,
                        modifier = Modifier.animateItem(),
                        timestamp = entry.discoveredAtEpochMillis.libraryTime(zone),
                        subtitle = label,
                    )
                }
            }
            myQueryStatus("updates", query, enabled, paging::loadMore)
        }
    }
    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = refresh.running,
            onRefresh = { if (enabled && !refresh.running && !refresh.otherCheckRunning) onRefresh() },
            modifier = modifier.fillMaxSize(),
            state = pullState,
            indicator = {
                if (refresh.running || pullState.distanceFraction > 0f) {
                    PullToRefreshDefaults.LoadingIndicator(pullState, refresh.running, Modifier.align(Alignment.TopCenter))
                }
            },
        ) {
            listContent(Modifier.fillMaxSize())
        }
    } else {
        listContent(modifier)
    }
}

@Composable
private fun MyUpdatesStatusBanner(
    refresh: MyUpdatesPresentation,
    showFailures: Boolean,
    enabled: Boolean,
    onToggleFailures: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            when {
                refresh.running -> MyUpdateProgress(refresh)
                refresh.otherCheckRunning -> MyCaption(
                    refresh.otherCheckKind?.let { stringResource(Res.string.my_updates_checking_other_kind, it) }
                        ?: stringResource(Res.string.my_updates_checking),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                else -> MyUpdateSummary(refresh)
            }
            refresh.storageError?.takeIf { it.isNotBlank() }?.let { error ->
                Text(
                    error,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
            if (refresh.failures.isNotEmpty()) {
                val primaryFailures = refresh.failures.take(2)
                val extraFailures = refresh.failures.drop(2)
                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    primaryFailures.forEach { failure -> MyUpdateFailureRow(failure, enabled && !refresh.running) }
                    if (extraFailures.isNotEmpty()) {
                        AnimatedVisibility(
                            visible = showFailures,
                            enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                            exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                extraFailures.forEach { failure -> MyUpdateFailureRow(failure, enabled && !refresh.running) }
                            }
                        }
                        TextButton(
                            onClick = onToggleFailures,
                            enabled = enabled,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            EviloAnimatedText(
                                stringResource(if (showFailures) Res.string.my_updates_hide_failures else Res.string.my_updates_show_failures),
                                label = "updates-failures-toggle",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MyUpdateSummary(refresh: MyUpdatesPresentation) {
    val newChapters = refresh.newChapterCount?.coerceAtLeast(0)
    val failures = refresh.failureCount?.coerceAtLeast(0) ?: refresh.failures.size.takeIf { it > 0 }
    val label = when {
        newChapters != null -> stringResource(Res.string.my_updates_last_check, newChapters, failures ?: 0)
        failures != null -> stringResource(Res.string.my_updates_last_check_failures, failures)
        else -> return
    }
    EviloAnimatedText(
        label,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        label = "updates-summary",
    )
}

@Composable
private fun MyUpdateProgress(refresh: MyUpdatesPresentation) {
    val total = refresh.total.coerceAtLeast(0)
    val completed = refresh.completed.coerceIn(0, total)
    val label = if (total > 0) stringResource(Res.string.my_updates_progress, completed, total)
        else stringResource(Res.string.my_updates_checking)
    if (total > 0) {
        val animatedProgress by animateFloatAsState(
            targetValue = (completed.toFloat() / total).coerceIn(0f, 1f),
            animationSpec = EviloMotion.componentSpec(),
            label = "updates-progress",
        )
        LinearProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    EviloChangingText(
        label,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun MyUpdateFailureRow(failure: MyUpdateFailure, enabled: Boolean) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            val color = MaterialTheme.colorScheme.onErrorContainer
            Text(failure.label, style = MaterialTheme.typography.titleSmall, color = color)
            Text(failure.message, style = MaterialTheme.typography.bodyMedium, color = color)
            val action = failure.onAction
            val actionLabel = failure.actionLabel
            if (action != null && !actionLabel.isNullOrBlank()) OutlinedButton(
                onClick = action,
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Refresh, null, Modifier.size(EviloLayout.InlineIconSize))
                Text(actionLabel, Modifier.padding(start = EviloSpacing.Small))
            }
        }
    }
}

@Composable
private fun MyLibraryList(
    modifier: Modifier,
    state: LazyListState,
    loading: Boolean,
    enabled: Boolean,
    removal: MyRemovalState? = null,
    content: LazyListScope.() -> Unit,
) {
    var mounted by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // A list first measured with no rows would clamp the saved index when returning from a work.
        val showInitialLoading = !mounted && loading
        if (showInitialLoading) {
            // Fast local queries should not build a second animated scene for a single frame.
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(150)
                visible = true
            }
            if (visible) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EviloLoadingState(stringResource(Res.string.my_loading))
                }
            }
        } else {
            SideEffect { mounted = true }
            val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            val focusModifier = if (removal == null) Modifier else Modifier.focusRequester(removal.listFocus).focusable(enabled)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize().then(focusModifier)
                    .observeHomeCapsuleScroll(enabled) { !state.canScrollBackward },
                    state = state, userScrollEnabled = enabled,
                    contentPadding = PaddingValues(start = padding, end = padding, top = padding, bottom = padding + HomeCapsuleClearance),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium), content = content)
            }
            if (removal != null) LaunchedEffect(removal, removal.restoreListFocus, enabled) {
                if (removal.restoreListFocus && enabled) {
                    withFrameNanos { }
                    removal.listFocus.requestFocus()
                    removal.restoreListFocus = false
                }
            }
        }
    }
}

private fun LazyListScope.myCount(id: String, page: WindowPage<*>?, total: Int? = null) {
    if (page != null && page.rows.isNotEmpty()) item("$id-count") {
        EviloCountBadge((total ?: page.rows.size).toString())
    }
}

private fun LazyListScope.myQueryStatus(id: String, query: WindowQuery<*>, enabled: Boolean, loadMore: () -> Unit) {
    val phase = pageFooterState(query.loading, query.failed, query.page?.hasMore == true)
    if (phase != PageFooterState.Hidden) item("$id-footer") {
        EviloPageFooter(phase, enabled, stringResource(Res.string.my_load_more), loadMore) {
            EviloInlineRetry(stringResource(Res.string.my_load_error), stringResource(Res.string.my_retry),
                enabled, query::retry)
        }
    }
}

@Composable
private fun MyCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun LibraryDayHeader(day: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = EviloSpacing.ExtraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        Text(
            libraryDayLabel(day),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

internal sealed interface LibraryDayLabel {
    data object Today : LibraryDayLabel
    data object Yesterday : LibraryDayLabel
    data class Date(val year: Int, val month: Int, val dayOfMonth: Int) : LibraryDayLabel
}

internal fun libraryDayLabelKind(day: String, today: LocalDate): LibraryDayLabel? {
    val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return null
    return when {
        date == today -> LibraryDayLabel.Today
        date == today.minus(1, DateTimeUnit.DAY) -> LibraryDayLabel.Yesterday
        else -> LibraryDayLabel.Date(date.year, date.month.ordinal + 1, date.day)
    }
}

@Composable
private fun libraryDayLabel(day: String, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val today = Clock.System.now().toLocalDateTime(zone).date
    return when (val label = libraryDayLabelKind(day, today)) {
        null -> day
        LibraryDayLabel.Today -> stringResource(Res.string.my_history_today)
        LibraryDayLabel.Yesterday -> stringResource(Res.string.my_history_yesterday)
        is LibraryDayLabel.Date -> {
            val months = stringResource(Res.string.my_history_months).split('|')
            val month = months.getOrNull(label.month - 1) ?: label.month.toString()
            if (label.year == today.year) {
                stringResource(Res.string.my_history_date_same_year, month, label.dayOfMonth)
            } else {
                stringResource(Res.string.my_history_date_other_year, label.year, month, label.dayOfMonth)
            }
        }
    }
}

@Composable
private fun MyFavoriteRow(
    library: MediaLibraryStore,
    work: MediaLibraryWorkSnapshot,
    onOpen: (MediaLibraryWorkSnapshot, MediaLibraryOpenTarget) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onCategories: () -> Unit,
    onRemove: () -> Unit,
) {
    val flow = remember(library, work.key) { library.position(work.key).catch { emit(null) } }
    val position = flow.collectAsState(initial = null).value
    MyWorkCard(work, onClick = { onOpen(work, MediaLibraryOpenTarget.Details) },
        actionLabel = stringResource(Res.string.my_open_details), enabled = enabled,
        modifier = modifier,
        completed = position?.videoCompleted == true,
        onResume = if (position != null) ({ onOpen(work, MediaLibraryOpenTarget.Resume) }) else null,
        onCategories = onCategories,
        onRemove = onRemove, removeDescription = stringResource(Res.string.my_favorites_remove_work, work.displayTitle()))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyWorkCard(
    work: MediaLibraryWorkSnapshot,
    onClick: () -> Unit,
    actionLabel: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    timestamp: String? = null,
    subtitle: String? = null,
    caption: String? = null,
    completed: Boolean = false,
    onResume: (() -> Unit)? = null,
    onCategories: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeDescription: String? = null,
) {
    val kind = work.key.mediaId.kind
    val title = work.displayTitle()
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = actionLabel, role = Role.Button, onClick = onClick)
                .padding(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                Surface(Modifier.size(EviloLayout.AvatarSize), shape = MaterialTheme.shapes.small,
                    color = colors.surfaceContainerHighest, contentColor = colors.primary) {
                    Box(contentAlignment = Alignment.Center) { Icon(EviloIcons.kind(kind), null) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    val kindLabel = mediaKindLabel(kind)
                    MyCaption(if (timestamp == null) kindLabel else stringResource(Res.string.my_kind_and_time, kindLabel, timestamp))
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val detail = subtitle ?: work.authors.joinToString().takeIf { it.isNotBlank() }
                    if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (caption != null) MyCaption(caption)
                }
                Icon(EviloIcons.ChevronRight, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.onSurfaceVariant)
            }
            if (onResume != null || onCategories != null || onRemove != null) {
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Small), horizontalArrangement = Arrangement.End) {
                    if (onResume != null) {
                        val description = stringResource(when {
                            kind in ReadingKinds -> Res.string.my_continue_work
                            completed -> Res.string.video_replay_title
                            else -> Res.string.video_resume_title
                        }, title)
                        TextButton(
                            onClick = onResume,
                            enabled = enabled,
                            modifier = Modifier
                                .semantics { contentDescription = description }
                                .heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Text(stringResource(when {
                                kind in ReadingKinds -> Res.string.my_continue_reading
                                completed -> Res.string.video_replay
                                else -> Res.string.video_resume
                            }))
                        }
                    }
                    if (onCategories != null) {
                        IconButton(
                            onClick = onCategories,
                            enabled = enabled,
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Folder, stringResource(Res.string.category_assign_action))
                        }
                    }
                    if (onRemove != null) IconButton(
                        onClick = onRemove,
                        enabled = enabled,
                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                    ) { Icon(EviloIcons.Delete, removeDescription) }
                }
            }
        }
    }
}

private sealed interface MyRemoval {
    data class ClearHistory(val kind: MediaKind) : MyRemoval
    data class History(val work: MediaLibraryWorkSnapshot) : MyRemoval
    data class Favorite(val work: MediaLibraryWorkSnapshot) : MyRemoval
    data class Bookmark(val entry: MediaLibraryBookmark) : MyRemoval
}

private class MyRemovalState {
    val listFocus = FocusRequester()
    var request by mutableStateOf<MyRemoval?>(null)
    var restoreListFocus by mutableStateOf(false)
}

@Composable
private fun MyRemovalDialog(state: MyRemovalState, library: MediaLibraryStore, enabled: Boolean) {
    val scope = rememberCoroutineScope()
    val request = state.request
    var busy by remember(request) { mutableStateOf(false) }
    var failed by remember(request) { mutableStateOf(false) }
    if (request == null || !enabled) return
    val colors = MaterialTheme.colorScheme
    val onDismiss = { state.request = null }
    val title = when (request) {
        is MyRemoval.ClearHistory -> stringResource(Res.string.my_history_clear_title, mediaKindLabel(request.kind))
        is MyRemoval.History -> stringResource(Res.string.my_history_remove_title)
        is MyRemoval.Favorite -> stringResource(Res.string.my_favorites_remove_title)
        is MyRemoval.Bookmark -> stringResource(Res.string.my_chapter_bookmark_remove)
    }
    val description = when (request) {
        is MyRemoval.ClearHistory -> stringResource(Res.string.my_history_clear_description, mediaKindLabel(request.kind))
        is MyRemoval.History -> stringResource(Res.string.my_history_remove_description, request.work.displayTitle())
        is MyRemoval.Favorite -> stringResource(Res.string.my_favorites_remove_description, request.work.displayTitle())
        is MyRemoval.Bookmark -> stringResource(Res.string.my_chapter_bookmark_remove_confirm, request.entry.displayChapterTitle())
    }
    val confirm: () -> Unit = {
        if (!busy) {
            busy = true
            failed = false
            scope.launch {
                try {
                    when (request) {
                        is MyRemoval.ClearHistory -> library.clearHistory(request.kind)
                        is MyRemoval.History -> library.removeHistory(request.work.key)
                        is MyRemoval.Favorite -> library.removeFavorite(request.work.key)
                        is MyRemoval.Bookmark -> library.removeBookmark(request.entry.work.key, request.entry.chapter.id)
                    }
                    onDismiss()
                    state.restoreListFocus = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    EviloDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = EviloIcons.Delete,
        tone = EviloDialogTone.DANGER,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.my_cancel), onClick = onDismiss, enabled = !busy, primary = false)
            EviloDialogButton(
                text = stringResource(when (request) {
                    is MyRemoval.ClearHistory -> Res.string.my_history_clear
                    is MyRemoval.History -> Res.string.my_history_remove
                    is MyRemoval.Favorite -> Res.string.my_favorites_remove
                    is MyRemoval.Bookmark -> Res.string.my_chapter_bookmark_remove
                }),
                onClick = confirm,
                enabled = !busy,
                danger = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            Text(description)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (failed) Text(stringResource(when (request) {
                is MyRemoval.Favorite -> Res.string.my_favorites_change_error
                is MyRemoval.Bookmark -> Res.string.my_chapter_bookmark_change_error
                else -> Res.string.my_history_change_error
            }), color = colors.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun MediaLibraryWorkSnapshot.displayTitle(): String = title.ifBlank { stringResource(Res.string.my_untitled_work) }

@Composable
private fun MediaLibraryBookmark.displayChapterTitle(): String = chapter.title.ifBlank { stringResource(Res.string.my_untitled_chapter) }

// A String key can be saved on Android. Length prefixes keep arbitrary provider IDs unambiguous.
private fun MediaLibraryWorkKey.savedKey(): String = buildString {
    listOf(sourceId, publisherId, mediaId.pluginId, mediaId.kind.name, mediaId.value).forEach { value ->
        append(value.length).append(':').append(value)
    }
}

internal fun Long.libraryDay(zone: TimeZone = TimeZone.currentSystemDefault()): String =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(zone).date.toString()

internal fun Long.libraryTime(zone: TimeZone): String {
    val local = Instant.fromEpochMilliseconds(this).toLocalDateTime(zone)
    return local.hour.toString().padStart(2, '0') + ":" + local.minute.toString().padStart(2, '0')
}
