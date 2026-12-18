package crow.evilo.feature.reader

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect

internal fun mediaCatalogNearEnd(lastVisibleIndex: Int, itemCount: Int, columns: Int): Boolean =
    itemCount > 0 && lastVisibleIndex >= (itemCount - columns.coerceAtLeast(1) * 2).coerceAtLeast(0)

/** A manual request is valid only for the committed list page currently owned by the viewport. */
internal fun mediaCatalogCanLoadMore(state: MediaBrowserState, enabled: Boolean): Boolean =
    enabled && state.page in setOf(MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH) &&
        (state.page != MediaBrowserPage.SEARCH || state.searchSubmitted) &&
        state.searchPage > 0 && state.searchPage < Int.MAX_VALUE && state.hasNextPage &&
        !state.busy && state.error == null && state.itemsIdentity != null &&
        state.itemsIdentity == state.listRequest?.identity

/** Empty pages never append automatically; they expose an explicit next-page action instead. */
internal fun mediaCatalogCanAppend(state: MediaBrowserState, enabled: Boolean, nearEnd: Boolean): Boolean =
    state.items.isNotEmpty() && nearEnd && mediaCatalogCanLoadMore(state, enabled)

internal fun mediaCatalogEmptyPageCanLoadMore(state: MediaBrowserState, enabled: Boolean): Boolean =
    state.items.isEmpty() && mediaCatalogCanLoadMore(state, enabled)

internal data class MediaAppendDemand(
    val identity: MediaListIdentity?, val request: MediaListRequest?, val page: Int, val itemCount: Int,
    val busy: Boolean, val eligible: Boolean, val route: MediaBrowserPage,
)

/** State belongs to this viewport; unchanged/duplicate source pages never drain the provider. */
internal class MediaAppendTracker {
    private var identity: MediaListIdentity? = null
    private var route: MediaBrowserPage? = null
    private var requestedPage: Int? = null
    private var requestedCount = 0
    private var previousPage = 0
    private var stalled = false

    fun consume(demand: MediaAppendDemand): Boolean {
        if (identity != demand.identity || route != demand.route || demand.page < previousPage ||
            demand.busy && demand.request?.page == 1) {
            identity = demand.identity
            route = demand.route
            requestedPage = null
            stalled = false
        }
        previousPage = demand.page
        if (stalled && demand.itemCount > requestedCount) stalled = false
        val requested = requestedPage
        if (requested != null && demand.page > requested && !demand.busy) {
            stalled = demand.itemCount <= requestedCount
            requestedPage = null
        }
        if (!demand.eligible || demand.itemCount <= 0 || stalled || requestedPage == demand.page) return false
        requestedPage = demand.page
        requestedCount = demand.itemCount
        return true
    }
}

/** Append both catalogue and committed search pages; failures require the visible Retry action. */
@Composable
internal fun MediaCatalogAppend(state: MediaBrowserState, grid: LazyGridState, visibleCount: Int,
    columns: Int, enabled: Boolean, onMore: () -> Unit) {
    val latestState by rememberUpdatedState(state)
    val latestVisibleCount by rememberUpdatedState(visibleCount)
    val latestColumns by rememberUpdatedState(columns)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestMore by rememberUpdatedState(onMore)
    LaunchedEffect(grid) {
        val tracker = MediaAppendTracker()
        snapshotFlow {
            val current = latestState
            val nearEnd = mediaCatalogNearEnd(grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1,
                latestVisibleCount, latestColumns)
            MediaAppendDemand(current.listRequest?.identity, current.listRequest, current.searchPage,
                current.items.size, current.busy, mediaCatalogCanAppend(current, latestEnabled, nearEnd), current.page)
        }.collect { demand -> if (tracker.consume(demand)) latestMore() }
    }
}
