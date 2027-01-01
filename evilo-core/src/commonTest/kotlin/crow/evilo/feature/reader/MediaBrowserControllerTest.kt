@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginLabel
import crow.evilo.plugin.api.PluginAccessAction
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessKind
import crow.evilo.plugin.api.PluginAccessRequirement
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginCredentialGrant
import crow.evilo.plugin.api.PluginCredentialReference
import crow.evilo.plugin.api.PluginFilterOption
import crow.evilo.plugin.api.PluginFilterOptionQuery
import crow.evilo.plugin.api.PluginFilterOptions
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginFormAction
import crow.evilo.plugin.api.PluginInteractionCompletion
import crow.evilo.plugin.api.PluginInteractionEffect
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginInteractionPage
import crow.evilo.plugin.api.PluginInteractionRequest
import crow.evilo.plugin.api.PluginInteractionResult
import crow.evilo.plugin.api.PluginScopedFilterGroup
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaBrowserControllerTest {
    @Test
    fun groupedDisplaySelectionOpensTheOriginalGlobalChapterIndex() = runTest {
        val selected = item("grouped")
        val chapters = listOf(
            MediaChapter(selected.id, "main", "Main", "https://media.example.com/main", extensions = mapOf(
                "copymanga.group_path_word" to "default", "copymanga.group_name" to "Main")),
            MediaChapter(selected.id, "color", "Full color", "https://media.example.com/color", extensions = mapOf(
                "copymanga.group_path_word" to "color", "copymanga.group_name" to "Full color")),
            MediaChapter(selected.id, "translation", "Translation", "https://media.example.com/translation", extensions = mapOf(
                "copymanga.group_path_word" to "translation", "copymanga.group_name" to "Translation")),
        )
        val requests = mutableListOf<PluginOperation>()
        val session = FakeSession { operation ->
            requests += operation
            when (operation.operation) {
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = chapters)
                PluginOperationKind.CONTENT -> PluginResult(content = MediaContent(text = operation.chapter?.id))
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            val stateBeforeFiltering = controller.state.value
            val requestCount = requests.size
            val projection = chapterGroups(stateBeforeFiltering.chapters)
            val translationEntry = projection.entriesFor(projection.groups.last().id).single()
            assertEquals(stateBeforeFiltering, controller.state.value)
            assertEquals(requestCount, requests.size)
            assertEquals(2, translationEntry.sourceIndex)
            controller.dispatch(MediaBrowserIntent.OpenChapter(translationEntry.sourceIndex))
            runCurrent()
            assertEquals(chapters[2], requests.last().chapter)
            assertEquals(2, controller.state.value.chapterIndex)
            assertEquals("translation", controller.state.value.content?.text)
            assertEquals(chapters, controller.state.value.chapters)
        } finally { controller.close() }
    }

    @Test
    fun backPreviewDoesNotDispatchRequestsOrChangeControllerState() = runTest {
        val selected = item("a")
        var calls = 0
        val session = FakeSession { operation ->
            calls++
            when (operation.operation) {
                PluginOperationKind.SEARCH -> PluginResult(items = listOf(selected))
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult()
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("retained"))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            val current = controller.state.value
            val requestCount = calls
            val preview = current.backDestination()
            assertEquals(MediaBrowserPage.CATALOG, preview?.page)
            assertEquals("retained", preview?.query)
            assertEquals(listOf(selected), preview?.items)
            assertEquals(current, controller.state.value)
            assertEquals(requestCount, calls)
            controller.dispatch(MediaBrowserIntent.Back)
            runCurrent()
            assertEquals(preview, controller.state.value)
            assertEquals(requestCount, calls)
        } finally { controller.close() }
    }

    @Test
    fun returningThroughDetailsKeepsTheCatalogQueryPagesAndResultsWithoutAnotherSearch() = runTest {
        val selected = item("a")
        val calls = mutableListOf<PluginOperation>()
        val session = FakeSession { operation ->
            calls += operation
            when (operation.operation) {
                PluginOperationKind.SEARCH -> if (operation.page == 1) PluginResult(items = listOf(selected), hasNextPage = true)
                    else PluginResult(items = listOf(item("b")))
                PluginOperationKind.DETAILS -> PluginResult(details = selected.copy(description = "Details"))
                PluginOperationKind.CHAPTERS -> PluginResult()
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog query"))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            val catalog = controller.state.value
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.Back)
            runCurrent()
            assertEquals(MediaBrowserPage.CATALOG, controller.state.value.page)
            assertEquals(catalog.query, controller.state.value.query)
            assertEquals(catalog.searchPage, controller.state.value.searchPage)
            assertEquals(catalog.items, controller.state.value.items)
            assertEquals(catalog.hasNextPage, controller.state.value.hasNextPage)
            assertEquals(2, calls.count { it.operation == PluginOperationKind.SEARCH })
            assertNull(controller.state.value.error)
        } finally { controller.close() }
    }

    @Test
    fun backCancelsDetailsAndCannotPublishItsLateResponseOrStartChapters() = runTest {
        val selected = item("a")
        val gate = CompletableDeferred<PluginResult>()
        var detailsStarted = false
        var chapterCalls = 0
        val session = FakeSession { operation ->
            when (operation.operation) {
                PluginOperationKind.SEARCH -> PluginResult(items = listOf(selected))
                PluginOperationKind.DETAILS -> { detailsStarted = true; withContext(NonCancellable) { gate.await() } }
                PluginOperationKind.CHAPTERS -> { chapterCalls++; PluginResult() }
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("kept query"))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            assertTrue(detailsStarted)
            controller.dispatch(MediaBrowserIntent.Back)
            gate.complete(PluginResult(details = selected.copy(description = "Obsolete details")))
            runCurrent()
            assertEquals(MediaBrowserPage.CATALOG, controller.state.value.page)
            assertEquals("kept query", controller.state.value.query)
            assertEquals(listOf(selected), controller.state.value.items)
            assertNull(controller.state.value.selectedItem)
            assertNull(controller.state.value.error)
            assertEquals(0, chapterCalls)
        } finally { gate.complete(PluginResult()); controller.close() }
    }

    @Test
    fun backCancelsChapterContentAndKeepsTheAlreadyLoadedDetails() = runTest {
        val selected = item("a")
        val chapter = MediaChapter(selected.id, "chapter-1", "Chapter one", "https://media.example.com/one")
        val gate = CompletableDeferred<PluginResult>()
        var contentStarted = false
        val session = FakeSession { operation ->
            when (operation.operation) {
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = listOf(chapter))
                PluginOperationKind.CONTENT -> { contentStarted = true; withContext(NonCancellable) { gate.await() } }
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(0))
            runCurrent()
            assertTrue(contentStarted)
            controller.dispatch(MediaBrowserIntent.Back)
            gate.complete(PluginResult(content = MediaContent(text = "Obsolete content")))
            runCurrent()
            assertEquals(MediaBrowserPage.DETAILS, controller.state.value.page)
            assertEquals(selected, controller.state.value.selectedItem)
            assertEquals(listOf(chapter), controller.state.value.chapters)
            assertNull(controller.state.value.chapterIndex)
            assertNull(controller.state.value.content)
            assertNull(controller.state.value.error)
        } finally { gate.complete(PluginResult()); controller.close() }
    }

    @Test
    fun tenThousandItemsKeepFirstOccurrenceAndImmutableSnapshots() {
        val first = CatalogItems.Empty.append(listOf(item("0")))
        var items = first
        repeat(100) { page ->
            val batch = List(100) { item((page * 100 + it).toString()) }
            items = items.append(batch + batch.first().copy(title = "later"))
        }
        assertEquals(1, first.size)
        assertEquals((0 until 10_000).map { it.toString() }, items.map { it.title })
        assertTrue(items === items.append(listOf(item("0"), item("9999"))))
        assertEquals(listOf("0"), CatalogItems.Empty.append(listOf(item("0"))).map { it.title })
    }

    @Test
    fun retryingFailedPaginationRequestsTheFailedPageWithoutDiscardingPriorResults() = runTest {
        val pages = mutableListOf<Int>()
        var failed = false
        val session = FakeSession { operation ->
            pages += operation.page
            when {
                operation.page == 1 -> PluginResult(items = listOf(item("a")), hasNextPage = true)
                !failed -> { failed = true; error("Page two failed.") }
                else -> PluginResult(items = listOf(item("a"), item("b")))
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("kept query"))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(1, controller.state.value.searchPage)
            assertEquals(listOf("a"), controller.state.value.items.map { it.id.value })
            assertEquals("Page two failed.", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(listOf(1, 2), pages)
            controller.dispatch(MediaBrowserIntent.Retry)
            runCurrent()
            assertEquals(listOf(1, 2, 2), pages)
            assertEquals(2, controller.state.value.searchPage)
            assertEquals("kept query", controller.state.value.query)
            assertEquals(listOf("a", "b"), controller.state.value.items.map { it.id.value })
            assertNull(controller.state.value.error)
        } finally { controller.close() }
    }

    @Test
    fun replacedSearchDoesNotPublishAResponseFromACancelledOperation() = runTest {
        val delayed = CompletableDeferred<PluginResult>()
        var started = false
        val session = FakeSession { operation ->
            if (operation.query == "old") {
                started = true
                withContext(NonCancellable) { delayed.await() }
            } else PluginResult(items = listOf(item("new")))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("old"))
            runCurrent()
            assertTrue(started)
            controller.dispatch(MediaBrowserIntent.Search("new"))
            delayed.complete(PluginResult(items = listOf(item("old"))))
            runCurrent()
            assertEquals("new", controller.state.value.query)
            assertEquals(listOf("new"), controller.state.value.items.map { it.id.value })
            assertNull(controller.state.value.error)
        } finally {
            delayed.complete(PluginResult())
            controller.close()
        }
    }

    @Test
    fun paginationDeduplicatesQualifiedIdsAndStopsAtTheLastPage() = runTest {
        var calls = 0
        val session = FakeSession { operation ->
            calls++
            if (operation.page == 1) PluginResult(items = listOf(item("a")), hasNextPage = true)
            else PluginResult(items = listOf(item("a"), item("b")))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search(""))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(2, controller.state.value.searchPage)
            assertEquals(listOf("a", "b"), controller.state.value.items.map { it.id.value })
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(2, calls)
        } finally {
            controller.close()
        }
    }

    @Test
    fun repeatedAppendWhileLoadingAndAppendOnDetailsAreIgnored() = runTest {
        val gate = CompletableDeferred<PluginResult>()
        var searches = 0
        val selected = item("a")
        val session = FakeSession { operation ->
            when (operation.operation) {
                PluginOperationKind.SEARCH -> {
                    searches++
                    if (operation.page == 1) PluginResult(items = listOf(selected), hasNextPage = true)
                    else gate.await()
                }
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult()
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search(""))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore)
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(2, searches)
            gate.complete(PluginResult(items = listOf(item("b")), hasNextPage = true))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore)
            runCurrent()
            assertEquals(2, searches)
            assertEquals(MediaBrowserPage.DETAILS, controller.state.value.page)
        } finally { gate.complete(PluginResult()); controller.close() }
    }

    @Test
    fun failedContentCanRetryTheSelectedChapterAndReturnToDetails() = runTest {
        val selected = item("a")
        val chapter = MediaChapter(selected.id, "chapter-1", "Chapter one", "https://media.example.com/one")
        var contentCalls = 0
        val session = FakeSession { operation ->
            when (operation.operation) {
                PluginOperationKind.DETAILS -> PluginResult(details = selected.copy(description = "Details"))
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = listOf(chapter))
                PluginOperationKind.CONTENT -> {
                    assertEquals(chapter, operation.chapter)
                    if (++contentCalls == 1) error("Content request failed.")
                    PluginResult(content = MediaContent(text = "Chapter text"))
                }
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.OpenItem(selected))
            runCurrent()
            assertEquals(listOf(chapter), controller.state.value.chapters)
            controller.dispatch(MediaBrowserIntent.OpenChapter(0))
            runCurrent()
            assertEquals("Content request failed.", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.Retry)
            runCurrent()
            assertEquals("Chapter text", controller.state.value.content?.text)
            assertNull(controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.Back)
            runCurrent()
            assertEquals(MediaBrowserPage.DETAILS, controller.state.value.page)
            assertNull(controller.state.value.content)
            assertEquals(selected.id, controller.state.value.selectedItem?.id)
        } finally {
            controller.close()
            controller.close()
        }
        assertEquals(1, session.closeCalls)
    }

    @Test
    fun switchingChaptersRetainsPriorContentUntilSuccessAndBackClearsPreparedTextWithoutSearching() = runTest {
        val selected = item("work")
        val chapters = listOf(MediaChapter(selected.id, "one", "One", "https://media.example/one"),
            MediaChapter(selected.id, "two", "Two", "https://media.example/two"))
        val gate = CompletableDeferred<PluginResult>()
        var searchCalls = 0
        val session = FakeSession { operation ->
            when (operation.operation) {
                PluginOperationKind.SEARCH -> { searchCalls++; PluginResult(items = listOf(selected)) }
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = chapters)
                PluginOperationKind.CONTENT -> if (operation.chapter == chapters[0]) PluginResult(content = MediaContent(text = "a".repeat(6000)))
                    else gate.await()
                else -> error("Unexpected test operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("retained")); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected)); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(0)); runCurrent()
            assertEquals(3, controller.state.value.readerTextBlocks.size)
            controller.dispatch(MediaBrowserIntent.OpenChapter(1)); runCurrent()
            assertTrue(controller.state.value.busy)
            assertEquals(0, controller.state.value.chapterIndex)
            assertEquals(1, controller.state.value.requestedChapterIndex)
            assertEquals("a".repeat(6000), controller.state.value.content?.text)
            assertEquals(3, controller.state.value.readerTextBlocks.size)
            gate.complete(PluginResult(content = MediaContent(text = "second"))); runCurrent()
            assertEquals(1, controller.state.value.chapterIndex)
            assertNull(controller.state.value.requestedChapterIndex)
            assertEquals("second", controller.state.value.content?.text)
            assertEquals(listOf(ReaderTextBlock(0, 6)), controller.state.value.readerTextBlocks)
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertTrue(controller.state.value.readerTextBlocks.isEmpty())
            assertEquals(chapters, controller.state.value.chapters)
            assertEquals(1, searchCalls)
        } finally { gate.complete(PluginResult()); controller.close() }
    }

    @Test
    fun failedChapterSwitchRetainsDisplayedIdentityAndRetriesRequestedTarget() = runTest {
        val selected = item("work")
        val chapters = listOf(MediaChapter(selected.id, "one", "One", "https://media.example/one"),
            MediaChapter(selected.id, "two", "Two", "https://media.example/two"))
        val contentRequests = mutableListOf<String>()
        var failSecond = true
        val session = FakeSession { operation -> when (operation.operation) {
            PluginOperationKind.DETAILS -> PluginResult(details = selected)
            PluginOperationKind.CHAPTERS -> PluginResult(chapters = chapters)
            PluginOperationKind.CONTENT -> {
                contentRequests += requireNotNull(operation.chapter).id
                if (operation.chapter == chapters[1] && failSecond) error("Second chapter failed.")
                PluginResult(content = MediaContent(text = if (operation.chapter == chapters[0]) "first content" else "second content"))
            }
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.OpenItem(selected)); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(0)); runCurrent()
            val displayed = controller.state.value
            controller.dispatch(MediaBrowserIntent.OpenChapter(1)); runCurrent()
            assertEquals(0, controller.state.value.chapterIndex)
            assertEquals(1, controller.state.value.requestedChapterIndex)
            assertEquals(displayed.content, controller.state.value.content)
            assertEquals(displayed.readerTextBlocks, controller.state.value.readerTextBlocks)
            assertEquals("Second chapter failed.", controller.state.value.error)
            assertFalse(controller.state.value.busy)
            failSecond = false
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(listOf("one", "two", "two"), contentRequests)
            assertEquals(1, controller.state.value.chapterIndex)
            assertNull(controller.state.value.requestedChapterIndex)
            assertEquals("second content", controller.state.value.content?.text)
            assertEquals(listOf(ReaderTextBlock(0, 14)), controller.state.value.readerTextBlocks)
            assertNull(controller.state.value.error)
        } finally { controller.close() }
    }

    @Test
    fun retryingDetailsFailureStillReturnsToOriginatingSearch() = runTest {
        var failDetails = true
        val selected = item("search-item")
        val session = FakeSession { operation -> when (operation.operation) {
            PluginOperationKind.SEARCH -> PluginResult(items = listOf(selected))
            PluginOperationKind.DETAILS -> {
                if (failDetails) error("Details failed.")
                PluginResult(details = selected)
            }
            PluginOperationKind.CHAPTERS -> PluginResult()
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("query")); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected)); runCurrent()
            failDetails = false
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(MediaBrowserPage.SEARCH, controller.state.value.listOrigin)
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(MediaBrowserPage.SEARCH, controller.state.value.page)
            assertEquals("query", controller.state.value.query)
        } finally { controller.close() }
    }

    @Test
    fun refreshFailureRetainsLoadedPagesAndRetryRepeatsPageOne() = runTest {
        val pages = mutableListOf<Int>()
        var failRefresh = false
        val session = FakeSession { operation ->
            pages += operation.page
            if (failRefresh && operation.page == 1) { failRefresh = false; error("Refresh failed.") }
            PluginResult(items = listOf(item(if (operation.page == 1) "a" else "b")), hasNextPage = true)
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            failRefresh = true
            controller.dispatch(MediaBrowserIntent.RefreshList); runCurrent()
            assertEquals(listOf("a", "b"), controller.state.value.items.map { it.id.value })
            assertEquals(2, controller.state.value.searchPage)
            assertEquals(1, controller.state.value.listRequest?.page)
            assertEquals("Refresh failed.", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(listOf(1, 2, 1, 1), pages)
            assertEquals(1, controller.state.value.searchPage)
            assertNull(controller.state.value.error)
            assertEquals(listOf("a"), controller.state.value.items.map { it.id.value })
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(listOf("a", "b"), controller.state.value.items.map { it.id.value })
        } finally { controller.close() }
    }

    @Test
    fun independentSearchKeepsBothQueriesAndReturnsToSearchOriginThroughReader() = runTest {
        val calls = mutableListOf<PluginOperation>()
        val selected = item("search-result")
        val chapter = MediaChapter(selected.id, "one", "One", "https://media.example/one")
        val session = FakeSession { operation ->
            calls += operation
            when (operation.operation) {
                PluginOperationKind.SEARCH -> PluginResult(items = listOf(if (operation.query == "catalog") item("catalog-result") else selected), hasNextPage = true)
                PluginOperationKind.DETAILS -> PluginResult(details = selected)
                PluginOperationKind.CHAPTERS -> PluginResult(chapters = listOf(chapter))
                PluginOperationKind.CONTENT -> PluginResult(content = MediaContent(text = "text"))
                else -> error("Unexpected operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertTrue(controller.state.value.items.isEmpty())
            controller.dispatch(MediaBrowserIntent.EditSearch(" draft "))
            controller.dispatch(MediaBrowserIntent.SubmitSearch(" search ")); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("search")); runCurrent()
            assertEquals(2, calls.count { it.operation == PluginOperationKind.SEARCH })
            val search = controller.state.value.listSnapshot()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected)); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(0)); runCurrent()
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(MediaBrowserPage.SEARCH, controller.state.value.page)
            assertEquals(search, controller.state.value.listSnapshot())
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals("catalog", controller.state.value.query)
            assertEquals(listOf("catalog-result"), controller.state.value.items.map { it.id.value })
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertEquals("search", controller.state.value.query)
            assertEquals(search, controller.state.value.listSnapshot())
            assertEquals(2, calls.count { it.operation == PluginOperationKind.SEARCH })
        } finally { controller.close() }
    }

    @Test
    fun committedSearchAppendAndItsFailureRetryRemainIndependentOfCataloguePages() = runTest {
        val calls = mutableListOf<Pair<String, Int>>()
        var failSearchAppend = true
        val session = FakeSession { operation ->
            calls += operation.query to operation.page
            if (operation.query == "search" && operation.page == 2 && failSearchAppend) error("Search append failed.")
            PluginResult(items = listOf(item("${operation.query}-${operation.page}")), hasNextPage = true)
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(listOf("catalog" to 1, "catalog" to 2), calls)
            controller.dispatch(MediaBrowserIntent.SubmitSearch("search")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(1, controller.state.value.searchPage)
            assertEquals("Search append failed.", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(2, controller.state.value.searchPage)
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            failSearchAppend = false
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(listOf("catalog" to 1, "catalog" to 2, "search" to 1, "search" to 2, "search" to 2), calls)
            assertEquals(listOf("search-1", "search-2"), controller.state.value.items.map { it.id.value })
            assertEquals(2, controller.state.value.searchPage)
        } finally { controller.close() }
    }

    @Test
    fun replacementFailureRetainsOldItemsButRetryUsesNewQueryAndBackRetainsFailure() = runTest {
        val queries = mutableListOf<String>()
        var failNew = true
        val session = FakeSession { operation ->
            queries += operation.query
            if (operation.query == "new" && failNew) error("New query failed.")
            PluginResult(items = listOf(item(operation.query)), hasNextPage = true)
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("old")); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("new")); runCurrent()
            val failure = controller.state.value.listSnapshot()
            assertEquals("new", failure.query)
            assertEquals("old", failure.itemsIdentity?.query)
            assertEquals("new", failure.listRequest?.identity?.query)
            assertEquals(listOf("old"), failure.items.map { it.id.value })
            controller.dispatch(MediaBrowserIntent.SubmitSearch(" new ")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(listOf("catalog", "old", "new"), queries)
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertEquals(failure, controller.state.value.listSnapshot())
            failNew = false
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(listOf("catalog", "old", "new", "new"), queries)
            assertEquals(controller.state.value.itemsIdentity, controller.state.value.listRequest?.identity)
            assertEquals(listOf("new"), controller.state.value.items.map { it.id.value })
        } finally { controller.close() }
    }

    @Test
    fun emptySearchCanAdvanceRetryTheSamePageAndRefreshFromPageOne() = runTest {
        val pages = mutableListOf<Int>()
        val session = FakeSession { operation ->
            pages += operation.page
            when {
                operation.page == 1 -> PluginResult(items = emptyList(), hasNextPage = true)
                pages.size == 2 -> error("Temporary failure")
                operation.page == 2 -> PluginResult(items = emptyList(), hasNextPage = true)
                else -> PluginResult(items = listOf(item("found")), hasNextPage = false)
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("books")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals("Temporary failure", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(2, controller.state.value.searchPage)
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(item("found"), controller.state.value.items.single())
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            controller.dispatch(MediaBrowserIntent.RefreshList); runCurrent()
            assertEquals(listOf(1, 2, 2, 3, 1), pages)
        } finally { controller.close() }
    }

    @Test
    fun detailsBackRestoresPaginationErrorInsteadOfClearingIt() = runTest {
        val selected = item("a")
        val session = FakeSession { operation -> when (operation.operation) {
            PluginOperationKind.SEARCH -> if (operation.page == 1) PluginResult(items = listOf(selected), hasNextPage = true)
                else error("Append failed.")
            PluginOperationKind.DETAILS -> PluginResult(details = selected)
            PluginOperationKind.CHAPTERS -> PluginResult()
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            val failedList = controller.state.value.listSnapshot()
            controller.dispatch(MediaBrowserIntent.OpenItem(selected)); runCurrent()
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(failedList, controller.state.value.listSnapshot())
            assertEquals("Append failed.", controller.state.value.error)
        } finally { controller.close() }
    }

    @Test
    fun catalogueAndSearchProviderFiltersStayIndependentAndFilterRetryUsesPageOne() = runTest {
        val calls = mutableListOf<PluginOperation>()
        var failFiltered = false
        val session = FakeSession(filterConfiguration()) { operation ->
            calls += operation
            if (failFiltered && operation.filters["provider"]?.toggle == true) error("Filtered refresh failed.")
            PluginResult(items = listOf(item("${operation.query}-${operation.page}")), hasNextPage = true)
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            failFiltered = true
            controller.dispatch(MediaBrowserIntent.ApplyFilters(mapOf("provider" to PluginFilterValue(toggle = true)))); runCurrent()
            assertEquals(2, controller.state.value.searchPage)
            assertEquals(1, controller.state.value.listRequest?.page)
            assertEquals(false, controller.state.value.itemsIdentity?.providerFilters?.get("provider")?.toggle)
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertEquals(listOf(1, 2, 1, 1), calls.map { it.page })
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertTrue(controller.state.value.filters.isEmpty())
            controller.dispatch(MediaBrowserIntent.SubmitSearch("search")); runCurrent()
            assertEquals(false, calls.last().filters["provider"]?.toggle)
            controller.dispatch(MediaBrowserIntent.ApplyFilters(mapOf("local" to PluginFilterValue(toggle = true)))); runCurrent()
            assertEquals(5, calls.size)
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(true, controller.state.value.filters["provider"]?.toggle)
            assertEquals("Filtered refresh failed.", controller.state.value.error)
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertEquals(true, controller.state.value.filters["local"]?.toggle)
            assertEquals(false, controller.state.value.listRequest?.identity?.providerFilters?.get("provider")?.toggle)
        } finally { controller.close() }
    }

    @Test
    fun lateCancelledFilterRefreshCannotReplaceOriginOrEraseItsRetryIdentity() = runTest {
        val delayed = CompletableDeferred<PluginResult>()
        val calls = mutableListOf<PluginOperation>()
        val session = FakeSession(filterConfiguration()) { operation ->
            calls += operation
            if (operation.filters["provider"]?.toggle == true) withContext(NonCancellable) { delayed.await() }
            else PluginResult(items = listOf(item("original")), hasNextPage = true)
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.dispatch(MediaBrowserIntent.ApplyFilters(mapOf("provider" to PluginFilterValue(toggle = true)))); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenSearch)
            delayed.complete(PluginResult(items = listOf(item("obsolete")))); runCurrent()
            assertEquals(MediaBrowserPage.SEARCH, controller.state.value.page)
            assertTrue(controller.state.value.items.isEmpty())
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(listOf("original"), controller.state.value.items.map { it.id.value })
            assertEquals(true, controller.state.value.listRequest?.identity?.providerFilters?.get("provider")?.toggle)
            assertEquals(false, controller.state.value.itemsIdentity?.providerFilters?.get("provider")?.toggle)
            controller.dispatch(MediaBrowserIntent.LoadMore); runCurrent()
            assertEquals(2, calls.size)
        } finally { delayed.complete(PluginResult()); controller.close() }
    }

    @Test
    fun repeatedSearchSubmitWhileLoadingRunsOnceAndLateReplacementCannotPublish() = runTest {
        val delayed = CompletableDeferred<PluginResult>()
        val queries = mutableListOf<String>()
        val session = FakeSession { operation ->
            queries += operation.query
            if (operation.query == "first") withContext(NonCancellable) { delayed.await() }
            else PluginResult(items = listOf(item(operation.query)))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("first")); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch(" first ")); runCurrent()
            assertEquals(listOf("first"), queries)
            controller.dispatch(MediaBrowserIntent.SubmitSearch("second"))
            delayed.complete(PluginResult(items = listOf(item("obsolete")))); runCurrent()
            assertEquals(listOf("first", "second"), queries)
            assertEquals("second", controller.state.value.query)
            assertEquals(listOf("second"), controller.state.value.items.map { it.id.value })
        } finally { delayed.complete(PluginResult()); controller.close() }
    }

    @Test
    fun enteringTheListWarmsScopedChoicesAndReopeningDoesNotReloadThem() = runTest {
        val group = PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(
            PluginFilterField("topic", PluginLabel("Topic"), control = PluginFilterControl.CHOICE, dynamicOptions = true),
        ))
        val configuration = PluginConfiguration(scopedGroups = listOf(PluginScopedFilterGroup(group, setOf(PluginFilterSurface.CATALOG))))
        val options = PluginFilterOptions("topic", listOf(PluginFilterOption("history", PluginLabel("History"))))
        val gate = CompletableDeferred<Unit>()
        var requests = 0
        val session = FakeSession(configuration) { op -> when (op.operation) {
            PluginOperationKind.SEARCH -> PluginResult(items = listOf(item("listed")))
            PluginOperationKind.FILTER_OPTIONS -> {
                requests++
                assertEquals(PluginFilterSurface.CATALOG, op.filterSurface)
                gate.await()
                PluginResult(filterOptions = options)
            }
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            assertEquals(1, requests, "Options should be warming before the first sheet opens")
            assertTrue(!controller.state.value.busy, "Option warm-up must not hold the list busy")
            val query = PluginFilterOptionQuery("topic")
            val first = async { controller.queryFilterOptions(PluginFilterSurface.CATALOG, query, emptyMap()) }
            runCurrent()
            assertEquals(1, requests, "Opening while warming must share the request")
            first.cancel(); runCurrent()
            val reopened = async { controller.queryFilterOptions(PluginFilterSurface.CATALOG, query, emptyMap()) }
            runCurrent()
            assertEquals(1, requests, "Closing the sheet must not cancel an in-flight catalogue lookup")
            gate.complete(Unit)
            assertEquals(options, reopened.await())
            repeat(2) { assertEquals(options, controller.queryFilterOptions(PluginFilterSurface.CATALOG, query, emptyMap())) }
            assertEquals(1, requests)
            controller.dispatch(MediaBrowserIntent.OpenSearch)
            controller.dispatch(MediaBrowserIntent.SubmitSearch("find")); runCurrent()
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(1, requests, "Unrelated search and return must not start another catalogue request")
            controller.dispatch(MediaBrowserIntent.RefreshList); runCurrent()
            assertEquals(2, requests, "Explicit refresh also refreshes initial choices")
        } finally { gate.complete(Unit); controller.close() }
    }

    @Test
    fun optionSearchRetriesTheOtherScriptOnlyWhenNoNewResultsAreReturned() = runTest {
        val field = PluginFilterField("genre", PluginLabel("Genre"), control = PluginFilterControl.CHOICE, dynamicOptions = true)
        val surface = PluginFilterSurface.CATALOG
        val group = PluginScopedFilterGroup(PluginFilterGroup("browse", PluginLabel("Browse"), listOf(field)), setOf(surface))
        val options = listOf(PluginFilterOption("romance", PluginLabel("愛情")),
            PluginFilterOption("school", PluginLabel("School", mapOf("zh-Hant" to "校園"))),
            PluginFilterOption("combat", PluginLabel("战斗")))
        assertEquals("romance", matchingFilterOptions(options, "爱情").single().id)
        assertEquals("school", matchingFilterOptions(options, "校园").single().id)
        assertEquals("combat", matchingFilterOptions(options, "戰鬥").single().id)
        assertEquals("school", matchingFilterOptions(options, "sChOoL").single().id)
        val terms = mutableListOf<String>()
        val session = FakeSession(PluginConfiguration(scopedGroups = listOf(group))) { op ->
            val query = checkNotNull(op.filterOptionQuery)
            terms += query.term
            val selected = op.filters[field.id]?.choiceIds.orEmpty()
            PluginResult(filterOptions = PluginFilterOptions(field.id, options.filter {
                it.id in selected || it.label.fallback.contains(query.term)
            }))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            suspend fun search(term: String) = controller.queryFilterOptions(surface, PluginFilterOptionQuery(field.id, term),
                mapOf(field.id to PluginFilterValue(choiceIds = listOf("school")))).options.map { it.id }
            assertEquals(listOf("romance", "school"), search("爱情"))
            assertEquals(listOf("school", "combat"), search("戰鬥"))
            assertEquals(listOf("romance", "school"), search("愛情"))
            assertEquals(listOf("school"), search("missing"))
            assertEquals(listOf("爱情", "愛情", "戰鬥", "战斗", "愛情", "missing"), terms)
        } finally { controller.close() }
    }

    @Test
    fun leavingTheListDiscardsLateOptionsEvenAfterReturningToTheSameSurface() = runTest {
        val field = PluginFilterField("genre", PluginLabel("Genre"), control = PluginFilterControl.CHOICE, dynamicOptions = true)
        val surface = PluginFilterSurface.CATALOG
        val group = PluginScopedFilterGroup(PluginFilterGroup("browse", PluginLabel("Browse"), listOf(field)), setOf(surface))
        val configuration = PluginConfiguration(scopedGroups = listOf(group))
        val old = CompletableDeferred<PluginResult>()
        val current = PluginFilterOptions(field.id, listOf(PluginFilterOption("new", PluginLabel("New"))))
        var requests = 0
        val session = FakeSession(configuration) { op -> when (op.operation) {
            PluginOperationKind.SEARCH -> PluginResult(items = listOf(item("listed")))
            PluginOperationKind.FILTER_OPTIONS -> if (++requests == 1) withContext(NonCancellable) { old.await() }
                else PluginResult(filterOptions = current)
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            assertEquals(1, requests)
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(2, requests)
            old.complete(PluginResult(filterOptions = PluginFilterOptions(field.id))); runCurrent()
            assertEquals(current, controller.cachedFilterOptions(surface, PluginFilterOptionQuery(field.id), emptyMap()))
            assertTrue(controller.state.value.emptyFilterFields.isEmpty())
        } finally { old.complete(PluginResult()); controller.close() }
    }

    @Test
    fun emptyWarmChoicesAreScopedToTheActiveListAndCanRecoverOnRefresh() = runTest {
        val group = PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(
            PluginFilterField("genre", PluginLabel("Genre"), control = PluginFilterControl.CHOICE, dynamicOptions = true),
        ))
        val config = PluginConfiguration(scopedGroups = listOf(PluginScopedFilterGroup(group, setOf(PluginFilterSurface.CATALOG))))
        var supported = false
        val session = FakeSession(config) { op ->
            if (op.operation == PluginOperationKind.SEARCH) PluginResult(items = listOf(item("listed")))
            else PluginResult(filterOptions = PluginFilterOptions("genre", if (supported)
                listOf(PluginFilterOption("new", PluginLabel("New"))) else emptyList()))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            assertEquals(setOf("genre"), controller.state.value.emptyFilterFields)
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertTrue(controller.state.value.emptyFilterFields.isEmpty())
            controller.dispatch(MediaBrowserIntent.Back); runCurrent()
            assertEquals(setOf("genre"), controller.state.value.emptyFilterFields)
            supported = true
            controller.dispatch(MediaBrowserIntent.RefreshList); runCurrent()
            assertTrue(controller.state.value.emptyFilterFields.isEmpty())
            assertEquals("new", controller.cachedFilterOptions(PluginFilterSurface.CATALOG,
                PluginFilterOptionQuery("genre"), emptyMap())?.options?.single()?.id)
        } finally { controller.close() }
    }

    @Test
    fun optionLookupUsesOnlyCatalogueDependenciesAndDoesNotCommitTheDraft() = runTest {
        val calls = mutableListOf<PluginOperation>()
        val line = PluginFilterValue(choiceIds = listOf("workshop"))
        val topic = PluginFilterValue(choiceIds = listOf("history"))
        val group = PluginFilterGroup("catalog", PluginLabel("Catalog"), listOf(
            PluginFilterField("line", PluginLabel("Line"), control = PluginFilterControl.CHOICE,
                options = listOf(PluginFilterOption("workshop", PluginLabel("Workshop"))), defaultValue = line),
            PluginFilterField("topic", PluginLabel("Topic"), control = PluginFilterControl.CHOICE,
                dynamicOptions = true, optionDependencies = setOf("line")),
        ))
        val configuration = filterConfiguration().copy(scopedGroups = listOf(PluginScopedFilterGroup(group, setOf(PluginFilterSurface.CATALOG))))
        val options = PluginFilterOptions("topic", listOf(PluginFilterOption("history", PluginLabel("History"))))
        val session = FakeSession(configuration) { operation ->
            calls += operation
            when (operation.operation) {
                PluginOperationKind.FILTER_OPTIONS -> PluginResult(filterOptions = options)
                PluginOperationKind.SEARCH -> PluginResult(items = listOf(item("listed")))
                else -> error("Unexpected operation.")
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            val snapshot = controller.state.value.listSnapshot()
            val draft = mapOf("topic" to topic, "provider" to PluginFilterValue(toggle = true))
            assertEquals(options, controller.queryFilterOptions(PluginFilterSurface.CATALOG, PluginFilterOptionQuery("topic"), draft))
            assertEquals(mapOf("line" to line, "topic" to topic), calls.last().filters)
            assertEquals(snapshot, controller.state.value.listSnapshot())
            controller.dispatch(MediaBrowserIntent.ApplyFilters(draft)); runCurrent()
            assertEquals(1, calls.last().page)
            assertEquals(PluginFilterSurface.CATALOG, calls.last().filterSurface)
            assertEquals(topic, calls.last().filters["topic"])
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            controller.dispatch(MediaBrowserIntent.SubmitSearch("find")); runCurrent()
            assertEquals(PluginFilterSurface.SEARCH, calls.last().filterSurface)
            assertEquals(emptySet(), calls.last().filters.keys.intersect(setOf("line", "topic")))
        } finally { controller.close() }
    }

    @Test
    fun accessEntrySubmitsOnlyTheCurrentPageAndRetriesTheRequestedChapter() = runTest {
        val work = item("work")
        val chapters = listOf(MediaChapter(work.id, "first", "First", work.url), MediaChapter(work.id, "second", "Second", work.url))
        val access = PluginAccessState("preview", PluginAccessStatus.CHALLENGE)
        val openPage = PluginInteractionPage("preview", PluginLabel("Preview"),
            actions = listOf(PluginFormAction("confirm", PluginLabel("Confirm"), submitsValues = false)), context = "preview-context")
        val config = PluginConfiguration(
            access = listOf(PluginAccessRequirement("preview", PluginLabel("Preview"), PluginAccessKind.CHALLENGE, interactionEntryId = "unlock")),
            entries = listOf(PluginInteractionEntry("unlock", PluginLabel("Unlock"), setOf(PluginInteractionLocation.ACCESS))),
        )
        val contentRequests = mutableListOf<String>()
        val interactions = mutableListOf<PluginInteractionRequest>()
        var unlocked = false
        val session = FakeSession(config) { operation -> when (operation.operation) {
            PluginOperationKind.DETAILS -> PluginResult(details = work)
            PluginOperationKind.CHAPTERS -> PluginResult(chapters = chapters)
            PluginOperationKind.CONTENT -> {
                val chapterId = requireNotNull(operation.chapter).id
                contentRequests += chapterId
                if (chapterId == "second" && !unlocked) PluginResult(access = listOf(access))
                else PluginResult(content = MediaContent(text = chapterId))
            }
            PluginOperationKind.INTERACTION -> {
                val request = requireNotNull(operation.interaction)
                interactions += request
                val submission = request.submission
                if (submission == null) PluginResult(interaction = PluginInteractionResult(page = openPage)) else {
                    assertEquals("confirm", submission.actionId)
                    assertEquals("preview-context", submission.pageContext)
                    assertTrue(submission.values.isEmpty())
                    unlocked = true
                    PluginResult(interaction = PluginInteractionResult(completion = PluginInteractionCompletion(PluginInteractionEffect.RETRY_ORIGIN)))
                }
            }
            else -> error("Unexpected operation.")
        } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this, StandardTestDispatcher(testScheduler))
        try {
            controller.dispatch(MediaBrowserIntent.OpenItem(work)); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(0)); runCurrent()
            controller.dispatch(MediaBrowserIntent.OpenChapter(1)); runCurrent()
            assertEquals("first", controller.state.value.content?.text)
            assertEquals(listOf(access), controller.state.value.access)
            val entry = MediaBrowserIntent.OpenInteraction("unlock", PluginInteractionLocation.ACCESS, "preview")
            controller.dispatch(entry.copy(requirementId = "other")); runCurrent()
            assertTrue(interactions.isEmpty())
            controller.dispatch(entry); runCurrent()
            val first = assertNotNull(controller.interaction.value.screen)
            assertEquals("", first.page?.context)
            assertEquals(work.id, interactions.single().workId)
            assertEquals("second", interactions.single().chapterId)
            controller.dispatch(MediaBrowserIntent.CloseInteraction)
            controller.dispatch(entry); runCurrent()
            val current = assertNotNull(controller.interaction.value.screen)
            controller.dispatch(MediaBrowserIntent.SubmitInteraction(first.pageRevision, "confirm", emptyMap())); runCurrent()
            assertEquals(2, interactions.size)
            controller.dispatch(MediaBrowserIntent.SubmitInteraction(current.pageRevision, "confirm", emptyMap())); runCurrent()
            assertNull(controller.interaction.value.screen)
            assertEquals(listOf("first", "second", "second"), contentRequests)
            assertEquals("second", controller.state.value.content?.text)
            assertTrue(controller.state.value.access.isEmpty())
        } finally { controller.close() }
    }

    @Test
    fun credentialGrantPublishesReadyAndRevokesOnlySelectedRequirementWithoutSecretState() = runTest {
        val session = CredentialSession()
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.grantCredential("token-one", "fictional-account", "fictional-secret")
            controller.grantCredential("token-two", "other-account", "other-secret")
            assertEquals(setOf("one", "two"), controller.state.value.authorizedRequirements)
            assertTrue(controller.state.value.access.all { it.status == PluginAccessStatus.READY })
            assertFalse(controller.state.value.toString().contains("fictional-account"))
            assertFalse(controller.state.value.toString().contains("fictional-secret"))
            assertFailsWith<IllegalArgumentException> { controller.grantCredential("token-one", "account", "rejected") }
            assertEquals(setOf("one", "two"), controller.state.value.authorizedRequirements)
            controller.revokeCredential("one")
            assertEquals(setOf("two"), controller.state.value.authorizedRequirements)
            assertEquals(listOf(PluginCredentialReference("ref-1")), session.revoked)
            assertEquals(PluginAccessStatus.MISSING, controller.state.value.access.first { it.requirementId == "one" }.status)
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            assertEquals(setOf("two"), session.requests.last().credentialRefs.keys)
            controller.dispatch(MediaBrowserIntent.OpenSearch); runCurrent()
            assertEquals(PluginAccessStatus.MISSING, controller.state.value.access.first { it.requirementId == "one" }.status)
        } finally { controller.close() }
    }

    @Test
    fun currentExpiredAccessReportRemovesAuthorizedRequirementAndNextRetryHasNoRevokedReference() = runTest {
        var expire = true
        val session = CredentialSession {
            if (expire) PluginResult(access = listOf(PluginAccessState("one", PluginAccessStatus.EXPIRED)))
            else PluginResult(items = listOf(item("a")))
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.grantCredential("token-one", "account", "secret")
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            assertTrue(controller.state.value.authorizedRequirements.isEmpty())
            assertEquals(PluginAccessStatus.EXPIRED, controller.state.value.access.first().status)
            assertEquals(listOf(PluginCredentialReference("ref-1")), session.revoked)
            expire = false
            controller.dispatch(MediaBrowserIntent.Retry); runCurrent()
            assertTrue(session.requests.last().credentialRefs.isEmpty())
        } finally { controller.close() }
    }

    @Test
    fun lateExpiredAccessReportCannotRevokeAReplacementCredential() = runTest {
        val delayed = CompletableDeferred<PluginResult>()
        val session = CredentialSession { withContext(NonCancellable) { delayed.await() } }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        try {
            controller.grantCredential("token-one", "account", "first-secret")
            controller.dispatch(MediaBrowserIntent.Search("catalog")); runCurrent()
            controller.grantCredential("token-one", "account", "second-secret")
            delayed.complete(PluginResult(items = listOf(item("a")),
                access = listOf(PluginAccessState("one", PluginAccessStatus.EXPIRED)))); runCurrent()
            assertEquals(setOf("one"), controller.state.value.authorizedRequirements)
            assertEquals(PluginAccessStatus.READY, controller.state.value.access.first { it.requirementId == "one" }.status)
            assertEquals(listOf(PluginCredentialReference("ref-1")), session.revoked)
            assertEquals(1L, controller.state.value.accountGeneration)
            assertTrue(controller.state.value.items.isEmpty())
            assertTrue(controller.state.value.listNeedsReload)
        } finally { delayed.complete(PluginResult()); controller.close() }
    }

    @Test
    fun optionWarmupFailuresAreRetryableSearchTermsAreTransientAndAccountChangesEvictChoices() = runTest {
        val field = PluginFilterField("region", PluginLabel("Region"), control = PluginFilterControl.CHOICE, dynamicOptions = true)
        val group = PluginScopedFilterGroup(PluginFilterGroup("browse", PluginLabel("Browse"), listOf(field)),
            setOf(PluginFilterSurface.CATALOG))
        val query = PluginFilterOptionQuery(field.id)
        val options = PluginFilterOptions(field.id, listOf(PluginFilterOption("north", PluginLabel("North"))))
        var lookups = 0
        val session = CredentialSession(listOf(group)) { op ->
            if (op.operation == PluginOperationKind.SEARCH) PluginResult(items = listOf(item("title")))
            else {
                if (++lookups == 1) error("Unavailable")
                PluginResult(filterOptions = options)
            }
        }
        val controller = MediaBrowserController(session, MediaKind.MANGA, this)
        val surface = PluginFilterSurface.CATALOG
        try {
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            assertEquals(1, lookups)
            assertNull(controller.state.value.error)
            assertNull(controller.cachedFilterOptions(surface, query, emptyMap()))
            assertEquals(options, controller.queryFilterOptions(surface, query, emptyMap()))
            assertEquals(options, controller.cachedFilterOptions(surface, query, emptyMap()))
            val typed = query.copy(term = "nor")
            repeat(2) { controller.queryFilterOptions(surface, typed, emptyMap()) }
            assertEquals(4, lookups)
            assertNull(controller.cachedFilterOptions(surface, typed, emptyMap()))
            controller.grantCredential("token-one", "account-a", "first")
            assertNull(controller.cachedFilterOptions(surface, query, emptyMap()))
            controller.dispatch(MediaBrowserIntent.Search("")); runCurrent()
            assertEquals(options, controller.cachedFilterOptions(surface, query, emptyMap()))
            controller.grantCredential("token-one", "account-b", "second")
            assertNull(controller.cachedFilterOptions(surface, query, emptyMap()))
            assertEquals(5, lookups)
        } finally { controller.close() }
    }

    private class CredentialSession(scopedGroups: List<PluginScopedFilterGroup> = emptyList(),
        private val handler: suspend (PluginOperation) -> PluginResult = { PluginResult(items = listOf(item("a"))) }) :
        ConfigurableMediaSourceSession {
        val requests = mutableListOf<PluginOperation>()
        val revoked = mutableListOf<PluginCredentialReference>()
        private var sequence = 0
        override val configuration = PluginConfiguration(
            scopedGroups = scopedGroups,
            access = listOf("one", "two").map { PluginAccessRequirement(it, PluginLabel(it), PluginAccessKind.TOKEN, actionId = "token-$it") },
            actions = listOf("one", "two").map { PluginAccessAction("token-$it", PluginLabel(it), it,
                PluginAccessActionKind.SESSION_TOKEN, grants = listOf(PluginCredentialGrant("https://api.example.invalid", pathPrefix = "/api/"))) },
        )
        override val source = object : MediaSource {
            override val descriptor = PluginDescriptor("test.plugin", "Test", "1.0.0", 1, setOf(MediaKind.MANGA), listOf("en"), configuration = configuration)
            override suspend fun execute(operation: PluginOperation): PluginResult { requests += operation; return handler(operation) }
            override suspend fun close() = Unit
        }
        override fun grantCredential(actionId: String, accountId: String, secret: String): PluginCredentialReference {
            require(secret != "rejected")
            return PluginCredentialReference("ref-${++sequence}")
        }
        override fun revokeCredential(reference: PluginCredentialReference) { revoked += reference }
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("No images.")
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }

    private class FakeSession(override val configuration: PluginConfiguration = PluginConfiguration(),
        handler: suspend (PluginOperation) -> PluginResult) : ConfigurableMediaSourceSession {
        var closeCalls = 0
        override val source = object : MediaSource {
            override val descriptor = PluginDescriptor("test.plugin", "Test", "1.0.0", 1, setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = handler(operation)
            override suspend fun close() = Unit
        }
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray =
            error("These tests do not request images.")
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url = url, headers = headers)
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override fun grantCredential(actionId: String, accountId: String, secret: String): PluginCredentialReference =
            error("These tests do not grant credentials.")
        override fun revokeCredential(reference: PluginCredentialReference) = Unit
        override suspend fun close() { closeCalls++; source.close() }
    }

    private companion object {
        fun filterConfiguration() = PluginConfiguration(groups = listOf(PluginFilterGroup("test", PluginLabel("Filters"), listOf(
            PluginFilterField("provider", PluginLabel("Provider"), control = PluginFilterControl.TOGGLE,
                defaultValue = PluginFilterValue(toggle = false)),
            PluginFilterField("local", PluginLabel("Local"), scope = PluginFilterScope.LOCAL,
                localMetadataKey = "provider.complete",
                control = PluginFilterControl.TOGGLE, defaultValue = PluginFilterValue(toggle = false)),
        ))))
        fun item(id: String) = MediaItem(MediaId("test.plugin", MediaKind.MANGA, id), id, "https://media.example.com/$id")
    }
}
