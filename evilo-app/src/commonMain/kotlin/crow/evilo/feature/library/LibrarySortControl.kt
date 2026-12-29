package crow.evilo.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.library_filter_hint
import crow.evilo.app.resources.library_loaded_count_more
import crow.evilo.app.resources.library_sort_oldest
import crow.evilo.app.resources.library_sort_recent
import crow.evilo.app.resources.library_sort_title
import crow.evilo.ui.EviloCountBadge
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSortMenu
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.WindowQuery
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LibrarySortControl(
    description: String,
    current: LibrarySort,
    onSelect: (LibrarySort) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    enabled: Boolean,
    count: String? = null,
) {
    val search: @Composable (Modifier) -> Unit = { modifier ->
        EviloSearchField(
            value = query,
            onValueChange = onQueryChange,
            hint = stringResource(Res.string.library_filter_hint),
            modifier = modifier,
            enabled = enabled,
            showHistory = false,
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < EviloLayout.RailBreakpoint || LocalDensity.current.fontScale > 1.3f
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            if (stacked) search(Modifier.fillMaxWidth())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (!stacked) search(Modifier.weight(1f))
                EviloSortMenu(
                    description = description,
                    current = current,
                    choices = listOf(
                        LibrarySort.RECENT to stringResource(Res.string.library_sort_recent),
                        LibrarySort.OLDEST to stringResource(Res.string.library_sort_oldest),
                        LibrarySort.TITLE to stringResource(Res.string.library_sort_title),
                    ),
                    enabled = enabled,
                    onSelect = onSelect,
                )
                if (count != null) EviloCountBadge(count)
            }
        }
    }
}

/** Wait for the reordered rows, but never reset a restored page or an ordinary refresh. */
@Composable
internal fun ScrollToTopOnSortChange(list: LazyListState, sort: LibrarySort, loading: Boolean) {
    var displayed by remember { mutableStateOf(sort) }
    LaunchedEffect(sort, loading) {
        if (displayed != sort && !loading) {
            displayed = sort
            list.scrollToItem(0)
        }
    }
}

/** Search has an exact total. Unfiltered counts describe the same loaded window in every order. */
@Composable
internal fun WindowQuery<*>.sortableListCount(needle: String): String? {
    val window = page ?: return null
    if (window.rows.isEmpty()) return null
    val matches = total
    return when {
        needle.isNotEmpty() && matches != null -> matches.toString()
        window.hasMore -> stringResource(Res.string.library_loaded_count_more, window.rows.size)
        else -> window.rows.size.toString()
    }
}
