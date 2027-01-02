package crow.evilo.feature.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.EviloImages
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.feature.browse.selectableMediaKinds
import crow.evilo.feature.reader.CatalogCardTitleLayout
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.CoverlessMediaCatalogRow
import crow.evilo.feature.reader.MediaCatalogCard
import crow.evilo.feature.reader.MediaCatalogFullText
import crow.evilo.feature.reader.isCoverlessCatalog
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistoryScope
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSettingSwitch
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun GlobalSearchScreen(
    initialKind: MediaKind,
    dispatch: (PluginHomeIntent) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val store = koinInject<AggregatedSearchStore>()
    val imageLoader = koinInject<EviloImages>()
    val catalogDisplayStore = koinInject<CatalogDisplaySettingsStore>()
    val catalogDisplay by catalogDisplayStore.state.collectAsState()
    val state by store.state.collectAsState()
    var onlyWithResults by rememberSaveable { mutableStateOf(false) }
    var selectedSourceKey by rememberSaveable { mutableStateOf<String?>(null) }
    val allSourcesLabel = stringResource(Res.string.browse_all_sources)
    val sourceFilterLabel = stringResource(Res.string.global_search_source_filter)
    val sourceChoices = remember(state.groups, allSourcesLabel) { aggregatedSourceChoices(state.groups, allSourcesLabel) }
    val activeSourceKey = effectiveSourceKey(selectedSourceKey, state.groups)
    val sourceKeys = remember(state.groups) { state.groups.map { it.installationKey } }
    LaunchedEffect(selectedSourceKey, sourceKeys) {
        if (selectedSourceKey != null && selectedSourceKey !in sourceKeys) selectedSourceKey = null
    }

    LaunchedEffect(initialKind) {
        if (state.submittedQuery.isEmpty() && state.query.isEmpty()) {
            store.setKind(initialKind)
        }
    }

    val displayedGroups = remember(state.groups, onlyWithResults, activeSourceKey) {
        visibleAggregatedGroups(state.groups, activeSourceKey, onlyWithResults)
    }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val showHistory = crow.evilo.ui.rememberHistoryVisibility(list, state.query) {
        list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
    }
    val identity = listOf(state.submittedQuery, state.kind, activeSourceKey, onlyWithResults)
    var previous by remember { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        if (previous != identity) { list.scrollToItem(0); previous = identity }
    }
    SharedTransitionLayout(modifier = modifier.fillMaxSize()) {
        val transitions = this
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            crow.evilo.ui.EviloSearchResults(Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize(), header = {
                EviloSearchField(
                    value = state.query,
                    onValueChange = { store.editQuery(it) },
                    hint = stringResource(Res.string.global_search_hint),
                    enabled = enabled,
                    historyScope = SearchHistoryScope.GlobalMedia, historyVisible = showHistory,
                    searchIconActionable = true,
                    onSearch = { term ->
                        val clean = term.trim()
                        if (clean.isNotEmpty()) store.search(state.kind, clean)
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = padding).padding(top = padding),
                )
            }) {
                LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = padding, end = padding, top = EviloSpacing.Medium,
                        bottom = padding + EviloLayout.MinimumTouchTarget + EviloSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                ) {
                    item(key = "global-search-header") {
                        Column(Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                            EviloSingleChoice(
                                title = stringResource(Res.string.global_search_type),
                                current = state.kind,
                                choices = selectableMediaKinds.map { it to mediaKindLabel(it) },
                                enabled = enabled,
                                onSelect = { store.setKind(it) },
                            )

                            AnimatedVisibility(
                                visible = state.submittedQuery.isNotEmpty() && state.groups.isNotEmpty(),
                                enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                GlobalSearchSourceFilter(
                                    choices = sourceChoices,
                                    selectedKey = activeSourceKey,
                                    onSelect = { selectedSourceKey = it },
                                    enabled = enabled,
                                    contentDescription = sourceFilterLabel,
                                )
                            }

                            val showProgress = state.searching && state.totalPlugins > 0
                            val showSummary = !state.searching && state.submittedQuery.isNotEmpty() && state.totalPlugins > 0
                            AnimatedVisibility(
                                visible = showProgress || showSummary,
                                enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                AnimatedContent(
                                    targetState = showProgress,
                                    transitionSpec = {
                                        fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec())
                                    },
                                    label = "global-search-status-phase",
                                ) { searchingNow ->
                                    if (searchingNow) {
                                        val animatedProgress by animateFloatAsState(
                                            targetValue = (state.completedPlugins.toFloat() / state.totalPlugins.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
                                            animationSpec = EviloMotion.componentSpec(),
                                            label = "global-search-progress",
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                            EviloChangingText(
                                                text = stringResource(Res.string.global_search_progress, state.completedPlugins, state.totalPlugins),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            LinearProgressIndicator(
                                                progress = { animatedProgress },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    } else if (showSummary) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            EviloAnimatedText(
                                                text = stringResource(Res.string.global_search_summary, state.totalPlugins, state.totalItems),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                label = "global-search-summary",
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedButton(
                                                enabled = enabled,
                                                onClick = {
                                                    onlyWithResults = false
                                                    selectedSourceKey = null
                                                    store.clear(state.kind)
                                                },
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                                                Text(stringResource(Res.string.global_search_clear), Modifier.padding(start = 6.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = state.submittedQuery.isNotEmpty() && state.groups.isNotEmpty(),
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                ) {
                                    EviloSettingSwitch(
                                        title = stringResource(Res.string.global_search_only_with_results),
                                        checked = onlyWithResults,
                                        enabled = enabled,
                                        onChange = { onlyWithResults = it },
                                        description = stringResource(Res.string.global_search_only_with_results_description),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (showProgress) {
                                        OutlinedButton(
                                            enabled = enabled,
                                            onClick = {
                                                onlyWithResults = false
                                                selectedSourceKey = null
                                                store.clear(state.kind)
                                            },
                                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                        ) {
                                            Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                                            Text(stringResource(Res.string.global_search_clear), Modifier.padding(start = 6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.submittedQuery.isEmpty()) {
                        item(key = "global-search-prompt") {
                            EviloEmptyState(
                                icon = EviloIcons.Search,
                                title = stringResource(Res.string.global_search_title),
                                description = stringResource(Res.string.global_search_empty_prompt),
                                modifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                ),
                            )
                        }
                    } else if (!state.searching && state.groups.isEmpty()) {
                        item(key = "global-search-no-plugins") {
                            EviloEmptyState(
                                icon = EviloIcons.Browse,
                                title = stringResource(Res.string.global_search_title),
                                description = stringResource(Res.string.global_search_no_plugins, mediaKindLabel(state.kind)),
                                modifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                ),
                                action = {
                                    Button(
                                        enabled = enabled,
                                        onClick = { dispatch(PluginHomeIntent.ShowSources) },
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Link, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.home_manage_sources), Modifier.padding(start = 6.dp))
                                    }
                                },
                            )
                        }
                    } else if (onlyWithResults && !state.searching && displayedGroups.isEmpty()) {
                        item(key = "global-search-filtered-empty") {
                            EviloEmptyState(
                                icon = EviloIcons.Search,
                                title = stringResource(Res.string.global_search_no_matches),
                                description = if (activeSourceKey != null) {
                                    stringResource(Res.string.global_search_source_filtered_empty)
                                } else {
                                    stringResource(Res.string.global_search_filtered_empty, state.submittedQuery)
                                },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                ),
                                action = {
                                    OutlinedButton(
                                        enabled = enabled,
                                        onClick = {
                                            onlyWithResults = false
                                            selectedSourceKey = null
                                        },
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Browse, null, Modifier.size(18.dp))
                                        Text(stringResource(Res.string.global_search_show_all_plugins), Modifier.padding(start = 6.dp))
                                    }
                                },
                            )
                        }
                    } else {
                        items(displayedGroups, key = { it.installationKey }) { group ->
                            AggregatedPluginGroupCard(
                                group = group,
                                imageLoader = imageLoader,
                                transitions = transitions,
                                enabled = enabled,
                                display = catalogDisplay.preferences.effective(group.installationKey),
                                modifier = Modifier.animateItem(
                                    fadeInSpec = EviloMotion.componentSpec(),
                                    placementSpec = EviloMotion.spatialSpec(),
                                    fadeOutSpec = EviloMotion.exitSpec(),
                                ),
                                onOpenItem = { item ->
                                    dispatch(PluginHomeIntent.OpenPluginItem(group.installationKey, group.kind, item))
                                },
                                onOpenPlugin = {
                                    dispatch(PluginHomeIntent.OpenPlugin(group.installationKey, rememberSource = false, targetKind = group.kind))
                                },
                                onManagePlugin = {
                                    dispatch(PluginHomeIntent.ManagePlugin(group.installationKey, rememberSourceOnOpen = false))
                                },
                                onRetry = { store.retryPlugin(group.installationKey) },
                                onLoadMore = { store.loadMore(group.installationKey) },
                            )
                        }
                    }
                }
            }
            if (state.submittedQuery.isNotEmpty() && displayedGroups.isNotEmpty()) {
                crow.evilo.ui.EviloFloatingListJumps(list, identity, Modifier.align(Alignment.BottomEnd).padding(padding))
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AggregatedPluginGroupCard(
    group: AggregatedPluginGroup,
    imageLoader: EviloImages,
    transitions: androidx.compose.animation.SharedTransitionScope,
    enabled: Boolean,
    display: CatalogDisplaySettings,
    modifier: Modifier = Modifier,
    onOpenItem: (crow.evilo.model.MediaItem) -> Unit,
    onOpenPlugin: () -> Unit,
    onManagePlugin: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sessionImages = remember(group.session, imageLoader) {
        group.session?.let { imageLoader.sessionImages(it) }
    }
    DisposableEffect(sessionImages) {
        onDispose { sessionImages?.close() }
    }
    val active = enabled && LocalEviloPageActive.current
    var fullText by remember(active, group.session, group.items) { mutableStateOf<Pair<String, Boolean>?>(null) }
    fullText?.let { (text, author) -> MediaCatalogFullText(text, author) { fullText = null } }

    Surface(
        modifier = modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = group.pluginName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = group.sourceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (group.status == AggregatedPluginSearchStatus.LOADING) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(
                        enabled = enabled,
                        onClick = onOpenPlugin,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Text(stringResource(Res.string.global_search_open_plugin))
                    }
                }
            }

            AnimatedContent(
                targetState = group.status,
                transitionSpec = {
                    fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec())
                },
                label = "global-search-group-status",
            ) { status ->
                when (status) {
                    AggregatedPluginSearchStatus.LOADING -> {
                        Text(
                            text = stringResource(Res.string.source_loading_content),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    AggregatedPluginSearchStatus.NEEDS_ACCESS -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = stringResource(Res.string.global_search_needs_access),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                enabled = enabled,
                                onClick = onOpenPlugin,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Text(stringResource(Res.string.global_search_open_plugin))
                            }
                        }
                    }
                    AggregatedPluginSearchStatus.ERROR -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = group.error ?: stringResource(Res.string.source_load_failed_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.error,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                enabled = enabled,
                                onClick = onRetry,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                Text(stringResource(Res.string.source_retry), Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    AggregatedPluginSearchStatus.READY -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            if (group.items.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.global_search_no_matches),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            } else {
                                val coverless = remember(group.session, group.items) {
                                    isCoverlessCatalog(group.session?.source?.descriptor?.extensions.orEmpty(), group.items)
                                }
                                if (coverless || sessionImages == null) {
                                    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                        group.items.forEach { item ->
                                            CoverlessMediaCatalogRow(
                                                item = item,
                                                onItem = { if (enabled) onOpenItem(item) },
                                                enabled = active,
                                                onTitle = { fullText = item.title to false },
                                                onAuthors = { fullText = item.authors.joinToString(", ") to true },
                                                hideAuthors = display.cardTitleLayout == CatalogCardTitleLayout.OVERLAY,
                                            )
                                        }
                                    }
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                        contentPadding = PaddingValues(vertical = EviloSpacing.ExtraSmall),
                                    ) {
                                        items(group.items, key = { it.id.value }) { item ->
                                            Box(Modifier.width(136.dp)) {
                                                MediaCatalogCard(
                                                    item = item,
                                                    images = sessionImages,
                                                    transitions = transitions,
                                                    shareCovers = false,
                                                    listLayout = false,
                                                    onItem = { if (enabled) onOpenItem(item) },
                                                    enabled = active,
                                                    onTitle = { fullText = item.title to false },
                                                    onAuthors = { fullText = item.authors.joinToString(", ") to true },
                                                    onPluginDetails = if (enabled) onManagePlugin else null,
                                                    cardTitleLayout = display.cardTitleLayout,
                                                    coverRadiusDp = display.coverRadiusDp,
                                                    titleWithCover = display.titleWithCover,
                                                    coverPlaceholder = display.coverArt,
                                                )
                                            }
                                        }
                                    }
                                }

                                if (group.hasNextPage) {
                                    val pageError = group.error?.takeIf { it.isNotBlank() }
                                    if (pageError != null && !group.loadingMore) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                                        ) {
                                            Text(
                                                text = pageError,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.error,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedButton(
                                                enabled = enabled,
                                                onClick = onLoadMore,
                                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                            ) {
                                                Icon(EviloIcons.Refresh, null, Modifier.size(18.dp))
                                                Text(stringResource(Res.string.source_retry), Modifier.padding(start = 6.dp))
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (group.loadingMore) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                TextButton(
                                                    enabled = enabled,
                                                    onClick = onLoadMore,
                                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                                ) {
                                                    Text(stringResource(Res.string.global_search_load_more))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
