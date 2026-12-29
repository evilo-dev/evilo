package crow.evilo.feature.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import org.jetbrains.compose.resources.stringResource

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

/** These controls transform loaded models only; no plugin/filter contract is invented. */
internal suspend fun LazyGridState.catalogScrollTo(index: Int, offset: Int = 0) {
    if (EviloMotion.durationScale <= 0f) scrollToItem(index, offset) else animateScrollToItem(index, offset)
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val providerFields = remember(configuration) { configuration.groups.flatMap { it.fields }.filter {
        it.scope == PluginFilterScope.PROVIDER && it.control != crow.evilo.plugin.api.PluginFilterControl.UNKNOWN
    } }
    val providerFiltered = remember(configuration, state.filters) {
        resolvePluginFilters(configuration, state.filters, PluginFilterScope.PROVIDER) !=
            resolvePluginFilters(configuration, emptyMap(), PluginFilterScope.PROVIDER)
    }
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
    val coverless = remember(descriptorExtensions, state.items) { isCoverlessCatalog(descriptorExtensions, state.items) }
    val listLayout = displaySettings.layout == CatalogLayout.LIST
    val columns = if (coverless || listLayout) 1 else displaySettings.columns
    MediaCatalogCoverPreload(images, visibleItems, gridState, if (coverless) 0 else displaySettings.preloadCovers, active)
    MediaCatalogAppend(state, gridState, visibleItems.size, columns,
        enabled = active && !projecting && (!searchOpen || state.searchSubmitted) && author.isBlank() && keyword.isBlank() && localValues.isEmpty(), onMore = onMore)
    val scope = rememberCoroutineScope()
    var filterOpen by remember { mutableStateOf(false) }
    var fullText by remember { mutableStateOf<String?>(null) }
    var fullTextAuthor by remember { mutableStateOf(false) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var savedIndex by rememberSaveable { mutableStateOf(-1) }
    var savedOffset by rememberSaveable { mutableStateOf(0) }
    val jumpState = remember { CatalogJumpState() }
    val jumping = jumpState.jumping
    var jumpJob by remember { mutableStateOf<Job?>(null) }
    val density = LocalDensity.current
    var controlsHeight by remember { mutableStateOf(EviloLayout.MinimumTouchTarget + EviloSpacing.Small) }
    val controlsBottomInset = EviloSpacing.Medium
    val controlsBottomSpace = controlsHeight + controlsBottomInset
    LaunchedEffect(active) { if (!active) jumpJob?.cancel() }
    val colors = MaterialTheme.colorScheme
    val resetFilters: () -> Unit = { if (active) {
        sortName = MediaCatalogSort.SOURCE.name; author = ""; keyword = ""
        if (localValues.isNotEmpty()) filterOpen = true
    } }
    val pullState = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(active, state.busy, state.error) { if (active && !state.busy) refreshing = false }
    val loading = catalogLoadingPlacement(state.busy, state.items.isNotEmpty(), refreshing, state.error)
    val contentEntrance = mediaContentEntrance(state.items.isNotEmpty())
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
                if (index == 0 && offset == 0 || jumping) {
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
    var previousProjection by remember { mutableStateOf(Triple(sortName, author, keyword)) }
    var previousIdentity by remember { mutableStateOf(state.itemsIdentity) }
    LaunchedEffect(active, sortName, author, keyword, state.itemsIdentity, state.searchPage) {
        if (!active) return@LaunchedEffect
        val projection = Triple(sortName, author, keyword)
        if (projection != previousProjection || state.itemsIdentity != previousIdentity || state.searchPage == 0) {
            previousProjection = projection; previousIdentity = state.itemsIdentity
            savedIndex = -1; savedOffset = 0; controlsVisible = true
            gridState.scrollToItem(0)
        }
    }
    val jump: () -> Unit = {
        if (jumpState.begin(active, visibleItems.isNotEmpty())) jumpJob = scope.launch {
            controlsVisible = true
            try {
                if (savedIndex >= 0) {
                    val index = savedIndex.coerceAtMost(visibleItems.lastIndex)
                    val offset = savedOffset
                    savedIndex = -1; savedOffset = 0
                    gridState.catalogScrollTo(index, offset)
                } else {
                    savedIndex = gridState.firstVisibleItemIndex
                    savedOffset = gridState.firstVisibleItemScrollOffset
                    gridState.catalogScrollTo(0)
                }
            } finally { jumpState.finish() }
        }
    }
    if (filterOpen && active) PluginFilterSheet(configuration, state.filters, sort, author, keyword,
        onApply = { newSort, newAuthor, newKeyword, values ->
            if (active) {
                sortName = newSort.name; author = newAuthor; keyword = newKeyword
                onFilters(values)
            }
        }, onDismiss = { filterOpen = false }, providerOnly = true,
        onQueryOptions = onQueryFilterOptions)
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
        Box(Modifier.fillMaxSize()) {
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
            EviloBarTransition(visible = !state.busy && visibleItems.isEmpty() && providerFields.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()) {
                MediaCatalogProviderFiltersAction(
                    enabled = active,
                    onOpen = { filterOpen = true },
                    modifier = Modifier.padding(horizontal = pagePadding),
                )
            }
            AnimatedVisibility(searchOpen, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec()),
                modifier = Modifier.eviloTransitionInput(searchOpen && active)) {
                Box(Modifier.padding(horizontal = pagePadding)) {
                    CompositionLocalProvider(LocalEviloPageActive provides (active && searchOpen)) {
                        MediaCatalogSearch(state.searchDraft, onQuery, { term -> if (active) onSearch(term) },
                            onSearchClose, searchFocus, historyScope)
                    }
                }
            }
            EviloContentTransition(state.items.isNotEmpty(),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentKey = { it }, label = "catalog-content") { hasContent ->
                if (!hasContent) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = pagePadding, end = pagePadding, top = EviloSpacing.Large,
                            bottom = EviloSpacing.Large), contentAlignment = Alignment.Center) {
                        EviloContentTransition(state, contentKey = { mediaLoadPhase(it.busy, it.error, it.items.isNotEmpty()) },
                            label = "catalog-load-state") { displayed ->
                            when {
                                displayed.busy && loading == CatalogLoadingPlacement.PULL -> Unit
                                displayed.busy -> EviloLoadingState(stringResource(Res.string.source_loading_content))
                                displayed.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    MediaLoadFailure(displayed, onRetry)
                                    if (!searchOpen) OutlinedButton(
                                        onClick = onSearchOpen,
                                        enabled = active,
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Search, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.source_search), Modifier.padding(start = 6.dp))
                                    }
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
                                            if (canLoadNextPage) Button(
                                                onClick = { if (active) onMore() },
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Text(stringResource(Res.string.source_load_next_page))
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                                if (!searchOpen) OutlinedButton(
                                                    onClick = onSearchOpen,
                                                    enabled = active,
                                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                                ) {
                                                    Icon(EviloIcons.Search, null, Modifier.size(18.dp))
                                                    Text(stringResource(Res.string.source_search), Modifier.padding(start = 6.dp))
                                                }
                                                if (canLoadNextPage) {
                                                    OutlinedButton(
                                                        onClick = { if (active) onRefresh() },
                                                        enabled = active,
                                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                                    ) {
                                                        Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                                        Text(stringResource(Res.string.source_reload), Modifier.padding(start = 6.dp))
                                                    }
                                                } else {
                                                    Button(
                                                        onClick = { if (active) onRefresh() },
                                                        enabled = active,
                                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                                    ) {
                                                        Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                                        Text(stringResource(Res.string.source_reload), Modifier.padding(start = 6.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(columns = GridCells.Fixed(columns),
                            state = gridState, modifier = Modifier.fillMaxSize().then(contentEntrance).eviloVerticalEdgeFade(),
                            contentPadding = PaddingValues(start = pagePadding, end = pagePadding, top = pagePadding,
                                bottom = controlsBottomSpace + EviloSpacing.Large),
                            horizontalArrangement = Arrangement.spacedBy(EviloLayout.CatalogGridGap),
                            verticalArrangement = Arrangement.spacedBy(if (listLayout || coverless) EviloSpacing.Medium else EviloLayout.CatalogGridGap)) {
                            if (projecting && visibleItems.isEmpty()) item(key = "projecting", span = { GridItemSpan(maxLineSpan) }) {
                                EviloLoadingState(stringResource(Res.string.source_loading_content))
                            } else if (visibleItems.isEmpty()) item(key = "local-no-matches", span = { GridItemSpan(maxLineSpan) }) {
                                EviloEmptyState(EviloIcons.Tune, stringResource(Res.string.media_catalog_no_local_matches),
                                    stringResource(Res.string.media_catalog_no_local_matches_description)) {
                                    Button(
                                        onClick = resetFilters,
                                        enabled = active,
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) { Text(stringResource(
                                        if (localValues.isEmpty()) Res.string.media_catalog_reset else Res.string.media_catalog_filter)) }
                                }
                            }
                            items(visibleItems, key = { "${it.id.pluginId}:${it.id.kind}:${it.id.value}" }) { item ->
                                val itemModifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                )
                                if (coverless) {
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
                                        coverRadiusDp = displaySettings.coverRadiusDp)
                                }
                            }
                            item(key = "catalog-footer", span = { GridItemSpan(maxLineSpan) }) {
                                val footerPhase = pageFooterState(
                                    loading = loading == CatalogLoadingPlacement.FOOTER,
                                    failed = state.error != null,
                                    hasMore = state.hasNextPage,
                                    refreshing = loading == CatalogLoadingPlacement.PULL,
                                    showEnd = true,
                                )
                                EviloContentTransition(footerPhase to state, modifier = Modifier.fillMaxWidth(),
                                    contentKey = { it.first }, label = "catalog-footer") { (phase, displayed) ->
                                    EviloPageFooter(phase, mediaCatalogCanLoadMore(state, active) &&
                                        displayed.itemsIdentity == state.itemsIdentity && displayed.searchPage == state.searchPage,
                                        stringResource(Res.string.source_load_more), onMore,
                                        modifier = Modifier.animateContentSize(EviloMotion.componentSpec()),
                                        endLabel = stringResource(Res.string.source_results_end)) {
                                        MediaLoadFailure(displayed, onRetry)
                                    }
                                }
                            }
                        }
                        MediaCatalogScrollbar(gridState, visibleItems.size, columns,
                            contentIdentity = listOf(state.itemsIdentity, sortName, author, keyword, localValues, displaySettings, coverless),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                .padding(top = EviloSpacing.Small, bottom = controlsBottomSpace)
                                .width(24.dp))
                    }
                }
            }
        }
        val showControls = visibleItems.isNotEmpty() && controlsVisible
        AnimatedVisibility(showControls, Modifier.align(Alignment.BottomCenter)
            .padding(start = pagePadding, end = pagePadding, bottom = controlsBottomInset)
            .eviloTransitionInput(active && showControls),
            enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
            MediaCatalogFloatingControls(currentPosition, visibleItems.size, providerFiltered, savedIndex >= 0, jump,
                onFilter = { if (active) filterOpen = true }, onSearch = onSearchOpen, showSearch = !searchOpen,
                showProviderFilters = providerFields.isNotEmpty(),
                modifier = Modifier.onSizeChanged { controlsHeight = with(density) { it.height.toDp() } })
        }
        }
    }
}

@Composable
internal fun MediaCatalogProviderFiltersAction(enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onOpen,
        enabled = enabled,
        modifier = modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.Tune, null, Modifier.size(18.dp))
        Text(stringResource(Res.string.media_detail_provider_filters), Modifier.padding(start = 6.dp))
    }
}
