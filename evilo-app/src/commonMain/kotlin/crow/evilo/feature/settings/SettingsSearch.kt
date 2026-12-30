package crow.evilo.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.search.SearchHistoryScope
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSearchHistoryChips
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloSearchHistory
import org.jetbrains.compose.resources.stringResource

/** Results follow the draft immediately; explicit submission only commits history and hides the IME. */
@Composable
internal fun SettingsSearchScreen(state: PluginHomeState, host: HostDescriptor, dispatch: (PluginHomeIntent) -> Unit) {
    val histories = LocalEviloSearchHistory.current
    val entries = histories?.entries?.collectAsState()?.value.orEmpty()
    val error = histories?.error?.collectAsState()?.value
    val history = entries[SearchHistoryScope.Settings].orEmpty()
    val active = LocalEviloPageActive.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val index = settingsSearchIndex(state, host)
    val query = state.settingsSearchQuery
    val normalizedQuery = query.trim()
    val results = index.filter { it.matches(normalizedQuery) }
    val list = rememberSettingsListState(emptyList())
    var positionedQuery by remember { mutableStateOf(normalizedQuery) }
    LaunchedEffect(active, normalizedQuery) {
        if (active && positionedQuery != normalizedQuery) {
            positionedQuery = normalizedQuery
            list.scrollToItem(0)
        }
    }
    LaunchedEffect(active) {
        if (active) {
            // Wait for the actual editor to mount; the home shell must not take its focus.
            withFrameNanos { }
            focus.requestFocus()
            keyboard?.show()
        }
    }
    fun submit(term: String) {
        if (active) {
            dispatch(PluginHomeIntent.SubmitSettingsSearch(term))
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    crow.evilo.ui.EviloSearchTransferHost(Modifier.fillMaxSize(), enabled = active) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                EviloSearchField(query, { if (active) dispatch(PluginHomeIntent.SearchSettings(it)) },
                    stringResource(Res.string.settings_search_hint),
                    Modifier.padding(horizontal = EviloLayout.PagePadding).padding(top = EviloSpacing.Medium),
                    enabled = active, onSearch = ::submit, historyScope = SearchHistoryScope.Settings, showHistory = false,
                    onClose = {
                        if (active) {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            dispatch(PluginHomeIntent.Back)
                        }
                    }, searchIconActionable = true,
                    searchContentDescription = stringResource(Res.string.settings_plan_search_submit),
                    closeContentDescription = stringResource(Res.string.settings_plan_search_close), focusRequester = focus)
                if (error != null) Text(error, Modifier.padding(horizontal = EviloLayout.PagePadding),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
                    contentPadding = PaddingValues(start = EviloLayout.PagePadding, end = EviloLayout.PagePadding,
                        top = EviloSpacing.ExtraSmall, bottom = EviloLayout.PagePadding),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    if (normalizedQuery.isEmpty() && history.isNotEmpty()) item(key = "search.history") {
                        EviloSearchHistoryChips(history,
                            onPick = { term ->
                                if (active) { histories?.record(SearchHistoryScope.Settings, term); submit(term) }
                            },
                            onRemove = { term -> if (active) histories?.remove(SearchHistoryScope.Settings, term) },
                            onClear = { if (active) histories?.clear(SearchHistoryScope.Settings) }, enabled = active)
                    }
                    if (normalizedQuery.isNotEmpty() && results.isNotEmpty()) item(key = "search.count") {
                        Text(
                            stringResource(Res.string.settings_plan_search_result_count, results.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(results, key = { it.itemId }) { result ->
                        // Results identify the destination without repeating its long description
                        // as a search-origin breadcrumb on the page being opened.
                        val path = settingsSectionPath(result.section) ?: settingsSectionTitle(result.section)
                        SettingLink(EviloIcons.Settings, result.title, path,
                            enabled = active,
                            modifier = settingsSearchItemModifier(result.itemId).animateItem(
                                fadeInSpec = EviloMotion.componentSpec(),
                                placementSpec = EviloMotion.spatialSpec(),
                                fadeOutSpec = EviloMotion.exitSpec(),
                            )) {
                            if (active) {
                                histories?.record(SearchHistoryScope.Settings, normalizedQuery)
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                dispatch(PluginHomeIntent.NavigateSettingsSearch(result.section, result.itemId, normalizedQuery, result.destination))
                            }
                        }
                    }
                    if (normalizedQuery.isNotEmpty() && results.isEmpty()) item(key = "search.empty") {
                        SettingsSearchEmptyState(
                            query = normalizedQuery,
                            enabled = active,
                            onClear = { if (active) dispatch(PluginHomeIntent.SearchSettings("")) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSearchEmptyState(
    query: String,
    enabled: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EviloEmptyState(
        icon = EviloIcons.Search,
        title = stringResource(Res.string.settings_plan_search_empty_title),
        description = stringResource(Res.string.settings_plan_search_empty_hint, query),
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedButton(
            onClick = onClear,
            enabled = enabled,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Close, null, Modifier.size(18.dp))
            Text(stringResource(Res.string.home_clear_search), Modifier.padding(start = 6.dp))
        }
    }
}
