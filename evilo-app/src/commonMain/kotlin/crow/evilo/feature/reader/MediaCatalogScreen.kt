package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import crow.evilo.ui.EviloJumpActions
import crow.evilo.ui.ListJump
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import crow.evilo.app.resources.*
import crow.evilo.app.SessionImages
import crow.evilo.model.MediaItem
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.resolvePluginFilters
import crow.evilo.search.SearchHistoryScope
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloPageFooter
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.eviloVerticalEdgeFade
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.pageFooterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import crow.evilo.ui.eviloStringResource as stringResource

@Stable
internal class CatalogJumpState {
    var jumping by mutableStateOf(false)
        private set

    fun begin(active: Boolean, hasVisibleItems: Boolean): Boolean {
        if (!active || !hasVisibleItems || jumping) return false
        jumping = true
        return true
    }

    fun finish() {
        jumping = false
    }
}

private data class CatalogProjection(val source: List<MediaItem>, val visible: List<MediaItem>)

/** Keep the departing grid's rows and geometry until its fade finishes. */
private class CatalogContent(
    val state: MediaBrowserState,
    val rows: List<MediaItem>,
    val coverless: Boolean,
    val columns: Int,
    val projecting: Boolean,
    val loading: CatalogLoadingPlacement,
) {
    val phase = mediaLoadPhase(state.busy, state.error, state.items.isNotEmpty())
}

/** These controls transform loaded models only; no plugin/filter contract is invented. */
internal suspend fun LazyGridState.catalogScrollTo(index: Int, offset: Int = 0) {
    if (EviloMotion.durationScale <= 0f || kotlin.math.abs(firstVisibleItemIndex - index) > 40) scrollToItem(index, offset)
    else animateScrollToItem(index, offset)
}

internal fun mediaCatalogProjection(items: List<MediaItem>, sort: MediaCatalogSort, author: String, keyword: String): List<MediaItem> {
    val authorTerm = author.trim()
    val keywordTerm = keyword.trim()
    val filtered = if (authorTerm.isEmpty() && keywordTerm.isEmpty()) items else items.filter { item ->
        (authorTerm.isEmpty() || item.authors.any { it.contains(authorTerm, ignoreCase = true) }) &&
            (keywordTerm.isEmpty() || item.title.contains(keywordTerm, ignoreCase = true) ||
                item.description.orEmpty().contains(keywordTerm, ignoreCase = true))
    }
    if (sort == MediaCatalogSort.SOURCE || filtered.size < 2) return filtered
    // Fold each title once, retaining provider order for ties in either direction.
    val keyed = filtered.mapTo(ArrayList(filtered.size)) { it.title.lowercase() to it }
    if (sort == MediaCatalogSort.TITLE_ASCENDING) keyed.sortBy { it.first }
    else keyed.sortByDescending { it.first }
    return keyed.map { it.second }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MediaCatalog(state: MediaBrowserState, images: SessionImages, historyScope: SearchHistoryScope?,
    displaySettings: CatalogDisplaySettings,
    searchOpen: Boolean, searchFocus: FocusRequester, onSearchOpen: () -> Unit, onSearchClose: () -> Unit,
    onSearch: (String) -> Unit, onMore: () -> Unit, onItem: (MediaItem) -> Unit, pagePadding: Dp,
    onPluginDetails: (() -> Unit)?, onRetry: () -> Unit, coverTransitions: SharedTransitionScope, shareCovers: Boolean,
    onQuery: (String) -> Unit = {}, onRefresh: () -> Unit = { onSearch(state.query) },
    configuration: PluginConfiguration = PluginConfiguration(),
    descriptorExtensions: Map<String, String> = emptyMap(),
    onFilters: (Map<String, PluginFilterValue>) -> Unit = {},
    onQueryFilterOptions: PluginFilterOptionLoader? = null,
    onAccess: () -> Unit = {}, onAccessInteraction: (String, String) -> Unit = { _, _ -> }) {
    val active = LocalEviloPageActive.current
    var sortName by rememberSaveable { mutableStateOf(MediaCatalogSort.SOURCE.name) }
    var author by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    val sort = MediaCatalogSort.valueOf(sortName)
    val localValues = remember(configuration, state.filters) { resolvePluginFilters(configuration, state.filters, PluginFilterScope.LOCAL) }
    val workFilters = remember(configuration, onQueryFilterOptions != null) {
        configuration.workFilterGroups(onQueryFilterOptions != null)
    }
    var filterOpen by remember(workFilters, state.page, state.accountGeneration) { mutableStateOf(false) }
    var optionsUnavailable by remember(workFilters, state.page, state.itemsIdentity, state.accountGeneration) { mutableStateOf(false) }
    val providerFiltered = remember(configuration, state.filters) {
        resolvePluginFilters(configuration, state.filters, PluginFilterScope.PROVIDER) !=
            resolvePluginFilters(configuration, emptyMap(), PluginFilterScope.PROVIDER)
    }
    val hasChoices = remember(configuration, workFilters, state.filters, state.emptyFilterFields) {
        val activeDraft = pluginFilterActiveDraft(configuration, pluginFilterDraftValues(configuration, state.filters))
        workFilters.any { group -> group.fields.any { field ->
            field.id !in state.emptyFilterFields && crow.evilo.plugin.api.isPluginFilterEnabled(field, activeDraft)
        } }
    }
    val canFilter = workFilters.isNotEmpty() && (providerFiltered || filterOpen || hasChoices && !optionsUnavailable) &&
        state.error == null && (!searchOpen || state.searchSubmitted)
    val sourceOrder = sort == MediaCatalogSort.SOURCE && author.isBlank() && keyword.isBlank() && localValues.isEmpty()
    // Keep the previous grid during append, but never share it across accounts or queries.
    var projected by remember(state.accountGeneration, state.page, state.itemsIdentity, configuration,
        sort, author, keyword, localValues) { mutableStateOf<CatalogProjection?>(null) }
    val direct = sourceOrder || state.items.isEmpty()
    if (!direct) LaunchedEffect(state.items, state.itemsIdentity, state.accountGeneration, state.page,
        configuration, localValues, sort, author, keyword) {
        val rows = withContext(Dispatchers.Default) {
            mediaCatalogProjection(pluginLocalProjection(state.items, configuration, localValues), sort, author, keyword)
        }
        projected = CatalogProjection(state.items, rows)
    }
    val projecting = !direct && projected?.source != state.items
    val visibleItems = if (direct) state.items else projected?.visible.orEmpty()
    val gridState = rememberLazyGridState()
    val showHistory = if (searchOpen) crow.evilo.ui.rememberHistoryVisibility(gridState, state.searchDraft) {
        gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
    } else false
    val coverless = remember(descriptorExtensions, state.items) { isCoverlessCatalog(descriptorExtensions, state.items) }
    val listLayout = displaySettings.layout == CatalogLayout.LIST
    val columns = if (coverless || listLayout) 1 else displaySettings.columns
    MediaCatalogCoverPreload(images, visibleItems, gridState, if (coverless) 0 else displaySettings.preloadCovers, active)
    var returning by remember { mutableStateOf(false) }
    MediaCatalogAppend(state, gridState, visibleItems.size, columns,
        enabled = active && !returning && !projecting && (!searchOpen || state.searchSubmitted) && author.isBlank() && keyword.isBlank() && localValues.isEmpty(), onMore = onMore)
    val scope = rememberCoroutineScope()
    var fullText by remember(images, active, state.accountGeneration, state.page, state.itemsIdentity) { mutableStateOf<String?>(null) }
    var fullTextAuthor by remember { mutableStateOf(false) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var savedIndex by rememberSaveable { mutableStateOf(-1) }
    var savedOffset by rememberSaveable { mutableStateOf(0) }
    var savedWork by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPage by rememberSaveable { mutableStateOf(0) }
    var positionOpen by remember { mutableStateOf(false) }
    fun clearPosition() {
        savedIndex = -1; savedOffset = 0; savedWork = null; savedPage = 0; returning = false
    }
    val jumpState = remember { CatalogJumpState() }
    var jumpJob by remember { mutableStateOf<Job?>(null) }
    val density = LocalDensity.current
    var controlsHeight by remember { mutableStateOf(EviloLayout.MinimumTouchTarget + EviloSpacing.Small) }
    val controlsBottomInset = EviloSpacing.Medium
    val controlsBottomSpace = controlsHeight + controlsBottomInset
    LaunchedEffect(active) {
        if (!active) { jumpJob?.cancel(); returning = false; positionOpen = false }
    }
    val colors = MaterialTheme.colorScheme
    val resetFilters: () -> Unit = { if (active) {
        sortName = MediaCatalogSort.SOURCE.name; author = ""; keyword = ""
        if (localValues.isNotEmpty()) onFilters(state.filters - localValues.keys)
    } }
    val clearWorkFilters: () -> Unit = {
        if (active && !state.busy) onFilters(pluginProviderFilterReset(configuration, state.filters))
    }
    val filterRecovery: @Composable () -> Unit = {
        if (providerFiltered) EviloButton(stringResource(Res.string.source_clear_filters_short), clearWorkFilters,
            icon = EviloIcons.Close, enabled = active && LocalEviloPageActive.current)
    }
    val pullState = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(active, state.busy, state.error) {
        if (active && !state.busy) refreshing = false
        if (active && state.busy && state.listRequest?.page == 1) optionsUnavailable = false
    }
    val loading = catalogLoadingPlacement(state.busy, state.items.isNotEmpty(), refreshing, state.error)
    // Provider page numbers remain request state; the overlay reports the current projected work.
    val currentPosition by remember(gridState, visibleItems.size) {
        derivedStateOf { mediaCatalogItemPosition(gridState, visibleItems.size) }
    }
    val threshold = with(LocalDensity.current) { EviloSpacing.Small.roundToPx() }
    // Observe actual position changes, not touch/drag start and stop. A stationary
    // list therefore cannot alternate the floating controls' visibility.
    LaunchedEffect(gridState, active, threshold) {
        if (!active) return@LaunchedEffect
        var previousIndex = gridState.firstVisibleItemIndex
        var previousOffset = gridState.firstVisibleItemScrollOffset
        var accumulated = 0
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .distinctUntilChanged().collect { (index, offset) ->
                if (index == 0 && offset == 0 || jumpState.jumping) {
                    controlsVisible = true; accumulated = 0
                } else if (index != previousIndex) {
                    controlsVisible = index < previousIndex; accumulated = 0
                } else {
                    val delta = offset - previousOffset
                    if (delta != 0) {
                        if ((delta > 0 && accumulated < 0) || (delta < 0 && accumulated > 0)) accumulated = 0
                        accumulated += delta
                        if (accumulated >= threshold) { controlsVisible = false; accumulated = 0 }
                        if (accumulated <= -threshold) { controlsVisible = true; accumulated = 0 }
                    }
                }
                previousIndex = index; previousOffset = offset
            }
    }
    val projectionKey = listOf(sortName, author, keyword, localValues, state.accountGeneration, state.page)
    var previousProjection by remember { mutableStateOf(projectionKey) }
    var previousIdentity by remember { mutableStateOf(state.itemsIdentity) }
    LaunchedEffect(active, projectionKey, state.itemsIdentity, state.searchPage) {
        if (!active) return@LaunchedEffect
        val projection = projectionKey
        if (projection != previousProjection || state.itemsIdentity != previousIdentity || state.searchPage == 0) {
            previousProjection = projection; previousIdentity = state.itemsIdentity
            jumpJob?.cancel(); clearPosition(); positionOpen = false; controlsVisible = true
            gridState.scrollToItem(0)
        }
    }
    fun moveTo(index: Int, offset: Int = 0, restore: Boolean = false) {
        if (!jumpState.begin(active, visibleItems.isNotEmpty())) return
        if (!restore && savedIndex < 0) {
            savedIndex = gridState.firstVisibleItemIndex.coerceAtMost(visibleItems.lastIndex)
            savedOffset = gridState.firstVisibleItemScrollOffset
            savedWork = visibleItems[savedIndex].id.value
            savedPage = state.searchPage
        }
        jumpJob = scope.launch {
            controlsVisible = true
            try {
                gridState.catalogScrollTo(index, offset)
                if (restore) clearPosition()
            } finally { jumpState.finish() }
        }
    }
    // A refresh replaces page one. Only a requested return may reload pages, never beyond the
    // previously viewed range. Match by work ID before falling back to the former ordinal.
    LaunchedEffect(returning, active, state.busy, state.searchPage, state.error, projecting, visibleItems) {
        if (!returning || !active || state.busy || projecting) return@LaunchedEffect
        if (state.error != null || visibleItems.isEmpty() || savedIndex < 0) {
            returning = false
            return@LaunchedEffect
        }
        val match = visibleItems.indexOfFirst { it.id.value == savedWork }
        if (match < 0 && state.searchPage < savedPage && mediaCatalogCanLoadMore(state, active)) {
            onMore()
        } else {
            returning = false
            moveTo(if (match < 0) savedIndex.coerceAtMost(visibleItems.lastIndex) else match, savedOffset, restore = true)
        }
    }
    val jump: (ListJump) -> Unit = { action ->
        if (active && !jumpState.jumping && !returning && visibleItems.isNotEmpty()) when (action) {
            ListJump.TOP -> moveTo(0)
            ListJump.BOTTOM -> moveTo(gridState.layoutInfo.totalItemsCount.minus(1).coerceAtLeast(0))
            ListJump.RETURN -> returning = true
        }
    }
    if (positionOpen && active && visibleItems.isNotEmpty()) ReaderPageJumpDialog(currentPosition, visibleItems.size,
        onDismiss = { positionOpen = false }, listPosition = true,
        onConfirm = { number -> positionOpen = false; moveTo(number - 1) })
    LaunchedEffect(canFilter) { if (!canFilter) filterOpen = false }
    if (filterOpen && active && canFilter) PluginFilterSheet(configuration, state.filters, sort, author, keyword,
        onApply = { newSort, newAuthor, newKeyword, values ->
            if (active) {
                sortName = newSort.name; author = newAuthor; keyword = newKeyword
                onFilters(values)
            }
        }, onDismiss = { filterOpen = false }, providerOnly = true,
        onQueryOptions = onQueryFilterOptions,
        onNoChoices = { if (!providerFiltered) optionsUnavailable = true })
    if (fullText != null && active) MediaCatalogFullText(fullText.orEmpty(), fullTextAuthor) { fullText = null }
    PullToRefreshBox(isRefreshing = loading == CatalogLoadingPlacement.PULL,
        onRefresh = { if (active && !state.busy && (!searchOpen || state.searchSubmitted)) { refreshing = true; onRefresh() } },
        state = pullState, modifier = Modifier.fillMaxSize(), enabled = !state.busy && active,
        indicator = {
            if (loading == CatalogLoadingPlacement.PULL ||
                (!state.busy && !refreshing && !pullState.isAnimating && pullState.distanceFraction > 0.01f)) {
                PullToRefreshDefaults.LoadingIndicator(pullState, loading == CatalogLoadingPlacement.PULL, Modifier.align(Alignment.TopCenter))
            }
        }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val searchLimit = maxHeight * .55f
        Column(Modifier.fillMaxSize()) {
            PluginAccessNotice(state, configuration, onAccess = onAccess,
                modifier = Modifier.padding(horizontal = pagePadding, vertical = EviloSpacing.Small),
                onInteraction = onAccessInteraction)
            EviloBarTransition(visible = state.items.isNotEmpty() && state.itemsIdentity != state.listRequest?.identity,
                modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(Res.string.plan_retained_results), Modifier.padding(horizontal = pagePadding, vertical = EviloSpacing.Small),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            AnimatedVisibility(searchOpen, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec()),
                modifier = Modifier.eviloTransitionInput(searchOpen && active)) {
                Box(Modifier.heightIn(max = searchLimit).verticalScroll(rememberScrollState()).padding(horizontal = pagePadding)) {
                    CompositionLocalProvider(LocalEviloPageActive provides (active && searchOpen)) {
                        MediaCatalogSearch(state.searchDraft, onQuery, { term -> if (active) onSearch(term) },
                            onSearchClose, searchFocus, historyScope, focusOnOpen = !state.searchSubmitted, historyVisible = showHistory)
                    }
                }
            }
            val target = remember(state, visibleItems, coverless, columns, projecting, loading) {
                CatalogContent(state, visibleItems, coverless, columns, projecting, loading)
            }
            EviloContentTransition(target, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentKey = { it.phase }, label = "catalog-content", inlineContent = true) { content ->
                val displayed = content.state
                if (content.phase != MediaLoadPhase.CONTENT) {
                    // Each layer owns the full viewport. A tall outgoing skeleton must not size
                    // the incoming empty/error message or pass its scroll offset to Retry.
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = pagePadding, vertical = if (displayed.busy) pagePadding else EviloSpacing.Large),
                        contentAlignment = if (displayed.busy) Alignment.TopCenter else Alignment.Center) {
                        when {
                            displayed.busy && content.loading == CatalogLoadingPlacement.PULL -> Unit
                            displayed.busy -> CatalogPlaceholders(displaySettings, displayed.kind, content.coverless)
                            displayed.error != null -> MediaLoadFailure(displayed, onRetry) {
                                filterRecovery()
                                if (!searchOpen) EviloButton(stringResource(Res.string.source_search), onSearchOpen,
                                    icon = EviloIcons.Search, enabled = active && LocalEviloPageActive.current, maxLines = 2)
                            }
                            searchOpen && !displayed.searchSubmitted -> EviloEmptyState(EviloIcons.Search,
                                stringResource(Res.string.plan_search_title), stringResource(Res.string.plan_search_start)) { }
                            else -> {
                                val canLoadNextPage = mediaCatalogEmptyPageCanLoadMore(displayed, active)
                                EviloEmptyState(EviloIcons.kind(displayed.kind), stringResource(Res.string.source_no_results),
                                    stringResource(if (canLoadNextPage) Res.string.source_no_results_more_description
                                        else Res.string.source_no_results_description)) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                        val interactive = active && LocalEviloPageActive.current
                                        if (canLoadNextPage) EviloButton(stringResource(Res.string.source_load_next_page),
                                            onMore, enabled = interactive, tone = EviloButtonTone.PRIMARY, maxLines = 2)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.CenterHorizontally),
                                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                            EviloButton(stringResource(Res.string.source_reload), onRefresh,
                                                icon = EviloIcons.Refresh, enabled = interactive, maxLines = 2,
                                                tone = if (canLoadNextPage) EviloButtonTone.OUTLINED else EviloButtonTone.PRIMARY)
                                            if (!searchOpen) EviloButton(stringResource(Res.string.source_search), onSearchOpen,
                                                icon = EviloIcons.Search, enabled = interactive, maxLines = 2)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(columns = GridCells.Fixed(content.columns),
                            state = gridState, modifier = Modifier.fillMaxSize().eviloVerticalEdgeFade(),
                            contentPadding = PaddingValues(start = pagePadding, end = pagePadding, top = pagePadding,
                                bottom = controlsBottomSpace + EviloSpacing.Large),
                            horizontalArrangement = Arrangement.spacedBy(EviloLayout.CatalogGridGap),
                            verticalArrangement = Arrangement.spacedBy(if (listLayout || content.coverless) EviloSpacing.Medium else EviloLayout.CatalogGridGap)) {
                            // With retained but filtered-out rows, the error footer owns recovery on its own.
                            if (content.rows.isEmpty() && displayed.error == null) item(
                                key = if (content.projecting) "projecting" else "local-no-matches", span = { GridItemSpan(maxLineSpan) },
                            ) {
                                if (content.projecting) EviloLoadingState(stringResource(Res.string.source_loading_content))
                                else EviloEmptyState(EviloIcons.Tune, stringResource(Res.string.media_catalog_no_local_matches),
                                    stringResource(Res.string.media_catalog_no_local_matches_description)) {
                                    EviloButton(stringResource(Res.string.media_catalog_reset), resetFilters, icon = EviloIcons.Tune,
                                        enabled = active && LocalEviloPageActive.current,
                                        tone = EviloButtonTone.PRIMARY, maxLines = 2)
                                }
                            }
                            items(content.rows, key = { "${it.id.pluginId}:${it.id.kind}:${it.id.value}" }) { item ->
                                val itemModifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                )
                                if (content.coverless) {
                                    CoverlessMediaCatalogRow(
                                        item = item,
                                        onItem = { if (active) onItem(item) },
                                        onTitle = { fullTextAuthor = false; fullText = item.title },
                                        onAuthors = { fullTextAuthor = true; fullText = item.authors.joinToString(", ") },
                                        modifier = itemModifier,
                                        hideAuthors = displaySettings.cardTitleLayout == CatalogCardTitleLayout.OVERLAY,
                                    )
                                } else {
                                    MediaCatalogCard(item, images, coverTransitions, shareCovers, listLayout,
                                        onItem = { if (active) onItem(item) },
                                        onTitle = { fullTextAuthor = false; fullText = item.title },
                                        onAuthors = { fullTextAuthor = true; fullText = item.authors.joinToString(", ") },
                                        onPluginDetails = onPluginDetails,
                                        modifier = itemModifier,
                                        cardTitleLayout = displaySettings.cardTitleLayout,
                                        coverRadiusDp = displaySettings.coverRadiusDp,
                                        titleWithCover = displaySettings.titleWithCover,
                                        coverPlaceholder = displaySettings.coverArt)
                                }
                            }
                            item(key = "catalog-footer", span = { GridItemSpan(maxLineSpan) }) {
                                val footerPhase = pageFooterState(
                                    loading = content.loading == CatalogLoadingPlacement.FOOTER,
                                    failed = displayed.error != null,
                                    hasMore = displayed.hasNextPage,
                                    refreshing = content.loading == CatalogLoadingPlacement.PULL,
                                    showEnd = true,
                                )
                                EviloContentTransition(footerPhase to displayed, modifier = Modifier.fillMaxWidth(),
                                    contentKey = { it.first }, label = "catalog-footer", inlineContent = true) { (phase, footer) ->
                                    EviloPageFooter(phase, mediaCatalogCanLoadMore(state, active && LocalEviloPageActive.current) &&
                                        footer.itemsIdentity == state.itemsIdentity && footer.searchPage == state.searchPage,
                                        stringResource(Res.string.source_load_more), onMore,
                                        modifier = Modifier.animateContentSize(EviloMotion.componentSpec()),
                                        endLabel = stringResource(Res.string.source_results_end)) {
                                        MediaLoadFailure(footer, onRetry, secondaryAction = filterRecovery)
                                    }
                                }
                            }
                        }
                        MediaCatalogScrollbar(gridState, content.rows.size, content.columns,
                            contentIdentity = listOf(displayed.itemsIdentity, sortName, author, keyword, localValues, displaySettings, content.coverless),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                .padding(top = EviloSpacing.Small, bottom = controlsBottomSpace)
                                .width(24.dp))
                    }
                }
            }
            // Reserve space below the scrollable empty state, even with the IME up.
            val showEmptyFilters = state.items.isEmpty() && !state.busy && canFilter
            EviloBarTransition(visible = showEmptyFilters, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = pagePadding, vertical = controlsBottomInset),
                    contentAlignment = Alignment.Center) {
                    MediaCatalogProviderFiltersAction(active && showEmptyFilters, onOpen = { filterOpen = true })
                }
            }
        }
        // Keep the strip discoverable as soon as the user stops, including at the last row.
        val showControls = visibleItems.isNotEmpty() && (controlsVisible || !gridState.isScrollInProgress)
        AnimatedVisibility(showControls, Modifier.align(Alignment.BottomCenter)
            .padding(start = pagePadding, end = pagePadding, bottom = controlsBottomInset)
            .eviloTransitionInput(active && showControls),
            enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
            BoxWithConstraints {
                val compact = maxWidth < 248.dp || maxWidth < 300.dp && canFilter && !searchOpen
                MediaCatalogFloatingControls(currentPosition, visibleItems.size, providerFiltered, savedIndex >= 0,
                    onJump = { jump(if (savedIndex >= 0) ListJump.RETURN else ListJump.TOP) },
                    onFilter = { if (active) filterOpen = true }, onSearch = onSearchOpen, showSearch = !searchOpen,
                    showProviderFilters = canFilter,
                    onPosition = { if (active && !returning) positionOpen = true },
                    modifier = Modifier.onSizeChanged { controlsHeight = with(density) { it.height.toDp() } },
                    jumpTools = {
                        EviloJumpActions(gridState, savedIndex >= 0, jump, limited = state.hasNextPage,
                            single = compact, enabled = active && !returning && !projecting)
                    })
            }
        }
        }
    }
}

@Composable
internal fun MediaCatalogProviderFiltersAction(enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    EviloButton(stringResource(Res.string.media_detail_provider_filters), onOpen, modifier,
        icon = EviloIcons.Tune, enabled = enabled, maxLines = 2)
}
