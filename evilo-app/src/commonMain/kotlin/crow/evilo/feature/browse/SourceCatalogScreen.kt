package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import crow.evilo.app.EviloImages
import crow.evilo.app.resources.*
import crow.evilo.plugin.catalog.CatalogSnapshot
import crow.evilo.plugin.catalog.SourceCheckState
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSearchHistoryChips
import crow.evilo.ui.EviloSectionHeader
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun SourceCatalogScreen(state: PluginHomeState, id: String, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit) {
    // Filtering keeps the search field, segmented control, and notices mounted; only
    // the catalog content and state items animate. A whole-screen content swap would
    // crossfade the controls the user just interacted with.
    SourceCatalogContent(state, id, images, dispatch)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SourceCatalogContent(state: PluginHomeState, id: String, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit) {
    val source = state.catalog.subscriptions.firstOrNull { it.id == id } ?: return
    val check = state.catalog.sourceChecks[id]
    val snapshot = state.catalog.snapshots.firstOrNull { it.subscription.id == id }
    val error = sourceCheckError(check, snapshot)
    val running = check?.running == true
    val pullState = rememberPullToRefreshState()
    var pullRefreshing by remember(id) { mutableStateOf(false) }
    var pullRequest by remember(id) { mutableStateOf(0) }
    val checking = rememberMinimumSourceCheck(running, id, requested = pullRequest + (check?.requestId ?: 0))
    LaunchedEffect(checking) {
        if (!checking) pullRefreshing = false
    }
    val showPullProgress = pullRefreshing && checking && error == null
    // Computed per input change, not per recomposition: the transition animates this screen.
    val projection = remember(state.entries, state.catalog, state.sourceFilters[id], state.sourceQueries[id], id) {
        projectSourceCatalog(state, id)
    }
    val query = state.sourceQueries[id].orEmpty()
    val queryActive = query.isNotBlank()
    val searchHistory = LocalEviloSearchHistory.current
    val historyEntries = searchHistory?.entries?.collectAsState()?.value
        ?.get(crow.evilo.search.SearchHistoryScope.SourceCatalog(id)).orEmpty()
    val presentation = sourceCatalogPresentation(projection.entries.isNotEmpty(), check, snapshot,
        source.enabled && state.catalog.refreshing)
    PullToRefreshBox(isRefreshing = showPullProgress, onRefresh = {
        if (source.enabled && !state.catalog.refreshing) {
            pullRefreshing = true
            pullRequest++
            dispatch(PluginHomeIntent.RefreshSource(id))
        }
    }, state = pullState, modifier = Modifier.fillMaxSize(),
        enabled = source.enabled && !state.catalog.refreshing && LocalEviloPageActive.current,
        indicator = {
            if (error == null && (showPullProgress || pullState.distanceFraction > 0f)) {
                PullToRefreshDefaults.LoadingIndicator(pullState, showPullProgress, Modifier.align(Alignment.TopCenter))
            }
        }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            val filtersInline = maxWidth >= EviloLayout.RailBreakpoint
            val activeFilter = hasActiveCatalogFilter(state.sourceQueries[id], state.sourceFilters[id])
            val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            val showHistory = crow.evilo.ui.rememberHistoryVisibility(grid, query) {
                grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
            }
            val pageActive = LocalEviloPageActive.current
            var resultCount by remember { mutableStateOf(projection.entries.size) }
            if (projection.entries.isNotEmpty()) resultCount = projection.entries.size
            val clearFilters: () -> Unit = {
                dispatch(PluginHomeIntent.SearchSource(id, ""))
                dispatch(PluginHomeIntent.FilterSource(id, CatalogFilter.ALL))
            }
            crow.evilo.ui.EviloSearchResults(Modifier.fillMaxSize(), header = {
                val currentFilter = state.sourceFilters[id] ?: CatalogFilter.ALL
                val filterLabels = CatalogFilter.entries.map { filter ->
                    filter to stringResource(if (filter == CatalogFilter.ALL) Res.string.home_filter_all
                    else Res.string.home_filter_installed)
                }
                val filterTitle = stringResource(Res.string.source_filter_scope)
                val filterControl: @Composable (Modifier) -> Unit = { modifier ->
                    EviloSingleChoice(filterTitle, currentFilter, filterLabels, pageActive,
                        { dispatch(PluginHomeIntent.FilterSource(id, it)) }, modifier)
                }
                crow.evilo.ui.EviloSearchTransferHost(Modifier.fillMaxWidth().padding(horizontal = padding).padding(top = padding)) {
                    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        if (filtersInline) {
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                verticalAlignment = Alignment.Top) {
                                EviloSearchField(query, { dispatch(PluginHomeIntent.SearchSource(id, it)) },
                                    stringResource(Res.string.browse_search_source), Modifier.weight(1f),
                                    historyScope = crow.evilo.search.SearchHistoryScope.SourceCatalog(id),
                                    showHistory = false, clearFocusOnClose = true)
                                filterControl(Modifier.width(248.dp))
                            }
                        } else {
                            EviloSearchField(query, { dispatch(PluginHomeIntent.SearchSource(id, it)) },
                                stringResource(Res.string.browse_search_source), Modifier.fillMaxWidth(),
                                historyScope = crow.evilo.search.SearchHistoryScope.SourceCatalog(id),
                                showHistory = false, clearFocusOnClose = true)
                            filterControl(Modifier.fillMaxWidth())
                        }
                        AnimatedVisibility(
                            visible = showHistory && historyEntries.isNotEmpty(),
                            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                        ) {
                            EviloSearchHistoryChips(
                                history = historyEntries,
                                onPick = { term ->
                                    if (pageActive) {
                                        dispatch(PluginHomeIntent.SearchSource(id, term))
                                        searchHistory?.record(crow.evilo.search.SearchHistoryScope.SourceCatalog(id), term)
                                    }
                                },
                                onRemove = { term -> if (pageActive) searchHistory?.remove(crow.evilo.search.SearchHistoryScope.SourceCatalog(id), term) },
                                onClear = { if (pageActive) searchHistory?.clear(crow.evilo.search.SearchHistoryScope.SourceCatalog(id)) },
                                enabled = pageActive && showHistory,
                            )
                        }
                    }
                }
            }) {
                LazyVerticalGrid(columns = GridCells.Adaptive(EviloLayout.PluginCardMinWidth), state = grid,
                    modifier = Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(padding),
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                            SourceCheckIndicator(checking && !showPullProgress && (projection.entries.isNotEmpty() || error != null))
                            SourceCheckStatus(state, id, showProgress = false)
                            if (error != null && projection.entries.isNotEmpty() && source.enabled) OutlinedButton(
                                onClick = { dispatch(PluginHomeIntent.RefreshSource(id)) },
                                enabled = !state.catalog.refreshing,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                Text(stringResource(Res.string.source_retry), Modifier.padding(start = 6.dp))
                            }
                            if (!source.enabled) {
                                Text(stringResource(Res.string.source_disabled_catalog), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(
                                    onClick = { dispatch(PluginHomeIntent.EnableSource(id, true)) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                                    enabled = state.canMutate,
                                ) {
                                    Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize))
                                    Text(stringResource(Res.string.source_enable), Modifier.padding(start = EviloSpacing.Small))
                                }
                            }
                            AnimatedHiddenPluginsNotice(
                                count = projection.hiddenNsfw,
                                enabled = pageActive,
                                onAdjust = { dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)) },
                            )
                            EviloBarTransition(visible = activeFilter && projection.entries.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()) {
                                EviloSectionHeader(
                                    title = stringResource(if (queryActive) Res.string.source_search_results
                                        else Res.string.source_filtered_results),
                                    count = resultCount.toString(),
                                    trailing = { SourceClearFiltersButton(clearFilters, pageActive) },
                                )
                            }
                        }
                    }
                    val visiblePresentation = if (checking && projection.entries.isEmpty() && error == null)
                        SourceCatalogPresentation.LOADING else presentation
                    when (visiblePresentation) {
                        SourceCatalogPresentation.LOADING -> if (!showPullProgress) item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                                placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())
                                .fillMaxWidth().padding(EviloSpacing.ExtraLarge), contentAlignment = Alignment.Center) {
                                SourceCheckIndicator(true)
                            }
                        }
                        SourceCatalogPresentation.FAILURE -> item(key = "failure", span = { GridItemSpan(maxLineSpan) }) {
                            val motion = Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                                placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())
                            if (source.enabled) EviloRetryState(
                                stringResource(Res.string.source_check_failed), stringResource(Res.string.source_check_retry_hint),
                                onRetry = { dispatch(PluginHomeIntent.RefreshSource(id)) }, modifier = motion)
                            else EviloEmptyState(EviloIcons.Link, stringResource(Res.string.source_check_failed),
                                stringResource(Res.string.source_check_retry_hint), Modifier.fillMaxWidth().then(motion)) {}
                        }
                        SourceCatalogPresentation.EMPTY -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            EviloEmptyState(EviloIcons.Link, stringResource(Res.string.source_catalog_empty), stringResource(Res.string.source_catalog_empty_hint),
                                Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())
                                    .fillMaxWidth()) {
                                if (activeFilter) {
                                    SourceClearFiltersButton({
                                        dispatch(PluginHomeIntent.SearchSource(id, ""))
                                        dispatch(PluginHomeIntent.FilterSource(id, CatalogFilter.ALL))
                                    }, LocalEviloPageActive.current)
                                } else if (source.enabled) {
                                    OutlinedButton(
                                        onClick = { dispatch(PluginHomeIntent.RefreshSource(id)) },
                                        enabled = !state.catalog.refreshing,
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.home_refresh), Modifier.padding(start = 6.dp))
                                    }
                                }
                            }
                        }
                        SourceCatalogPresentation.CONTENT -> Unit
                    }
                    items(projection.entries, key = { it.key }) { entry ->
                        PluginRow(entry, images, enabled = !state.changing && !state.selectingKind, compact = false,
                            nsfw = entry.plugin.nsfw || state.catalog.isPluginNsfw(entry.plugin.id),
                            modifier = Modifier.animateItem(fadeInSpec = EviloMotion.listItemFadeInSpec(),
                                placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                            onOpen = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) },
                            onSettings = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceClearFiltersButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
        modifier = modifier.heightIn(min = EviloLayout.CompactActionHeight),
    ) {
        Icon(EviloIcons.Close, null, Modifier.size(16.dp))
        Text(stringResource(Res.string.source_clear_filters_short), Modifier.padding(start = 6.dp),
            style = MaterialTheme.typography.labelMedium)
    }
}

internal fun hasActiveCatalogFilter(query: String?, filter: CatalogFilter?): Boolean =
    !query.isNullOrBlank() || (filter != null && filter != CatalogFilter.ALL)

internal fun sourceCheckError(check: SourceCheckState?, snapshot: CatalogSnapshot?): String? = check?.error ?: snapshot?.error

internal enum class SourceCatalogPresentation { CONTENT, LOADING, FAILURE, EMPTY }

internal fun sourceCatalogPresentation(hasEntries: Boolean, check: SourceCheckState?, snapshot: CatalogSnapshot?, refreshing: Boolean): SourceCatalogPresentation = when {
    hasEntries -> SourceCatalogPresentation.CONTENT
    sourceCheckError(check, snapshot) != null -> SourceCatalogPresentation.FAILURE
    check?.running == true || (refreshing && snapshot == null) -> SourceCatalogPresentation.LOADING
    else -> SourceCatalogPresentation.EMPTY
}
