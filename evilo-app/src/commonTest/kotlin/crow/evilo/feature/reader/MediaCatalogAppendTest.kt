package crow.evilo.feature.reader

import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginFilterValue
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaCatalogAppendTest {
    @Test
    fun largeCatalogSkipsUnfilteredCopiesAndKeepsStableCaseInsensitiveOrder() {
        val rows = List(10_000) { index ->
            MediaItem(MediaId("test.plugin", MediaKind.MANGA, index.toString()),
                if (index % 2 == 0) "Beta" else "alpha", "https://media.example/$index",
                authors = listOf(if (index % 3 == 0) "Author" else "Other"))
        }
        assertTrue(rows === mediaCatalogProjection(rows, MediaCatalogSort.SOURCE, "", " "))
        val sorted = mediaCatalogProjection(rows, MediaCatalogSort.TITLE_DESCENDING, " author ", "")
        kotlin.test.assertEquals(rows.filterIndexed { i, _ -> i % 3 == 0 }.sortedByDescending { it.title.lowercase() }, sorted)
        kotlin.test.assertEquals(5000, mediaCatalogProjection(rows, MediaCatalogSort.TITLE_ASCENDING, "", "ALPHA").size)
    }

    private val identity = MediaListIdentity("query")
    private fun loaded(page: MediaBrowserPage = MediaBrowserPage.CATALOG) = MediaBrowserState(MediaKind.MANGA,
        page = page, searchPage = 1, hasNextPage = true, searchSubmitted = page == MediaBrowserPage.SEARCH,
        listRequest = MediaListRequest(identity, 1), itemsIdentity = identity)

    @Test
    fun committedSearchAndCatalogueAppendButDraftSearchAndOtherRoutesDoNot() {
        assertTrue(mediaCatalogCanAppend(loaded(), true, true))
        assertTrue(mediaCatalogCanAppend(loaded(MediaBrowserPage.SEARCH), true, true))
        assertFalse(mediaCatalogCanAppend(loaded(MediaBrowserPage.SEARCH).copy(searchSubmitted = false), true, true))
        assertFalse(mediaCatalogCanAppend(loaded(MediaBrowserPage.DETAILS), true, true))
        assertFalse(mediaCatalogCanAppend(loaded(MediaBrowserPage.READER), true, true))
        assertFalse(mediaCatalogCanAppend(loaded(), false, true))
        assertFalse(mediaCatalogCanAppend(loaded(), true, false))
    }

    @Test
    fun retainedReplacementFailureAndUnmatchedItemIdentityCannotAppend() {
        assertFalse(mediaCatalogCanAppend(loaded().copy(error = "Failed"), true, true))
        assertFalse(mediaCatalogCanAppend(loaded().copy(busy = true), true, true))
        assertFalse(mediaCatalogCanAppend(loaded().copy(listRequest = MediaListRequest(MediaListIdentity("new"), 1)), true, true))
        assertFalse(mediaCatalogCanAppend(loaded().copy(itemsIdentity = null), true, true))
        assertFalse(mediaCatalogCanAppend(loaded().copy(searchPage = Int.MAX_VALUE), true, true))
    }

    @Test
    fun duplicateAppendStopsAutomaticRequestsUntilIdentityChanges() {
        val tracker = MediaAppendTracker()
        val first = MediaAppendDemand(identity, MediaListRequest(identity, 1), 1, 10, false, true, MediaBrowserPage.SEARCH)
        assertTrue(tracker.consume(first))
        assertFalse(tracker.consume(first))
        assertFalse(tracker.consume(first.copy(request = MediaListRequest(identity, 2), busy = true, eligible = false)))
        assertFalse(tracker.consume(first.copy(request = MediaListRequest(identity, 2), page = 2)))
        assertFalse(tracker.consume(first.copy(request = MediaListRequest(identity, 2), page = 2)))
        val filtered = MediaListIdentity("query", mapOf("tag" to PluginFilterValue(toggle = true)))
        assertTrue(tracker.consume(first.copy(identity = filtered, request = MediaListRequest(filtered, 1))))
    }

    @Test
    fun sameIdentityRefreshResetsDuplicateStallWithoutQueryChange() {
        val tracker = MediaAppendTracker()
        val first = MediaAppendDemand(identity, MediaListRequest(identity, 1), 1, 10, false, true, MediaBrowserPage.CATALOG)
        assertTrue(tracker.consume(first))
        assertFalse(tracker.consume(first.copy(page = 2)))
        assertFalse(tracker.consume(first.copy(page = 2, busy = true, eligible = false)))
        assertTrue(tracker.consume(first))
    }

    @Test
    fun routeAndFilterChangesDoNotReusePreviousViewportDemand() {
        val tracker = MediaAppendTracker()
        val first = MediaAppendDemand(identity, MediaListRequest(identity, 1), 1, 10, false, true, MediaBrowserPage.CATALOG)
        assertTrue(tracker.consume(first))
        assertFalse(tracker.consume(first.copy(page = 2)))
        assertTrue(tracker.consume(first.copy(route = MediaBrowserPage.SEARCH)))
    }

    @Test
    fun onlyTheLastTwoRowsRequestAppend() {
        assertFalse(mediaCatalogNearEnd(-1, 0, 2))
        assertFalse(mediaCatalogNearEnd(-1, 3, 2))
        assertFalse(mediaCatalogNearEnd(15, 20, 2))
        assertTrue(mediaCatalogNearEnd(16, 20, 2))
        assertFalse(mediaCatalogNearEnd(13, 20, 3))
        assertTrue(mediaCatalogNearEnd(14, 20, 3))
        assertFalse(mediaCatalogNearEnd(17, 20, 1))
        assertTrue(mediaCatalogNearEnd(18, 20, 1))
    }
}
