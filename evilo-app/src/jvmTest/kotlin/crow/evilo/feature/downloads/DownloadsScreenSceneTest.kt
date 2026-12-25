package crow.evilo.feature.downloads

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsScreenSceneTest {
    @Test
    fun formatDownloadBytesHandlesUnitsThroughGigabytes() {
        assertEquals("0 B", formatDownloadBytes(-5L))
        assertEquals("0 B", formatDownloadBytes(0L))
        assertEquals("512 B", formatDownloadBytes(512L))
        assertEquals("1 KB", formatDownloadBytes(1024L))
        assertEquals("1.0 MB", formatDownloadBytes(1024L * 1024L))
        assertEquals("1.5 MB", formatDownloadBytes((1.5 * 1024L * 1024L).toLong()))
        assertEquals("1.0 GB", formatDownloadBytes(1024L * 1024L * 1024L))
        assertEquals("2.5 GB", formatDownloadBytes((2.5 * 1024L * 1024L * 1024L).toLong()))
    }

    @Test
    fun downloadedWorkItemKeyDistinguishesKindPublisherAndDelimiterCollisions() {
        val pubA = "a".repeat(64)
        val pubB = "b".repeat(64)
        val mangaKey = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.MANGA, "work:1"), pubA)
        val novelKey = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.NOVEL, "work:1"), pubA)
        val otherPubKey = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.MANGA, "work:1"), pubB)
        val otherSourceKey = MediaLibraryWorkKey("src-2", MediaId("plugin", MediaKind.MANGA, "work:1"), pubA)
        val otherValueKey = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.MANGA, "work:2"), pubA)

        val keys = setOf(
            downloadedWorkItemKey(mangaKey),
            downloadedWorkItemKey(novelKey),
            downloadedWorkItemKey(otherPubKey),
            downloadedWorkItemKey(otherSourceKey),
            downloadedWorkItemKey(otherValueKey),
        )
        assertEquals(5, keys.size, "Every distinct MediaLibraryWorkKey must map to a unique LazyColumn item key.")
    }

    @Test
    fun downloadsScreenRendersSameWorkIdAcrossKindsAndCancelledQueueWithoutDuplicateKeyCrash() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val toasts = EviloToastState()
        val pub = "c".repeat(64)
        val mangaId = MediaId("shared.plugin", MediaKind.MANGA, "same-id")
        val novelId = MediaId("shared.plugin", MediaKind.NOVEL, "same-id")
        val mangaKey = MediaLibraryWorkKey("src", mangaId, pub)
        val novelKey = MediaLibraryWorkKey("src", novelId, pub)
        val mangaItem = MediaItem(mangaId, "Shared Title Manga", "https://example.invalid/m")
        val novelItem = MediaItem(novelId, "Shared Title Novel", "https://example.invalid/n")
        val mangaChapter = MediaChapter(mangaId, "ch-1", "Chapter 1", "https://example.invalid/m/1")
        val novelChapter = MediaChapter(novelId, "ch-1", "Chapter 1", "https://example.invalid/n/1")

        val dummySession = object : MediaSourceSession {
            override val verifiedPublisherId: String = pub
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("shared.plugin", "Shared", "1.0", 1L, setOf(MediaKind.MANGA, MediaKind.NOVEL), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
            override fun externalStreamUrl(stream: MediaStream) = stream.url
            override suspend fun close() = Unit
        }

        val scene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    DownloadsScreen(
                        dispatch = {},
                        manager = manager,
                    )
                }
            }
        }
        try {
            val emptySignature = renderSignature(scene)
            assertTrue(emptySignature != 0L)

            // Populate two downloaded works with identical sourceId/pluginId/value across MANGA and NOVEL.
            store.saveChapter(
                workKey = mangaKey,
                pluginName = "Shared",
                item = mangaItem,
                chapter = mangaChapter,
                chapterIndex = 0,
                textContent = null,
                pages = listOf(OfflineChapterPage(0, "https://example.invalid/0.png", byteArrayOf(1, 2, 3))),
            )
            store.saveChapter(
                workKey = novelKey,
                pluginName = "Shared",
                item = novelItem,
                chapter = novelChapter,
                chapterIndex = 0,
                textContent = "Hello offline novel",
                pages = emptyList(),
            )
            // Enqueue multiple chapters to show Cancel all, then cancelAll to show Retry and Clear finished.
            manager.enqueue(
                mangaKey,
                "Shared",
                mangaItem,
                listOf(
                    1 to MediaChapter(mangaId, "ch-2", "Chapter 2", "https://example.invalid/m/2"),
                    2 to MediaChapter(mangaId, "ch-3", "Chapter 3", "https://example.invalid/m/3"),
                ),
                dummySession,
            )
            val activeQueueSignature = renderSignature(scene)
            assertNotEquals(emptySignature, activeQueueSignature, "Active multi-task download queue should render Cancel all.")

            manager.cancelAll()
            val populatedSignature = renderSignature(scene)
            assertNotEquals(activeQueueSignature, populatedSignature, "Cancelled retryable tasks should swap to Retry and Clear finished actions.")

            // Clicking the Delete IconButton on the first work card must open a confirmation dialog, not delete immediately.
            assertEquals(2, store.works().first().size)
            val deleteX = 432f
            val deleteY = 390f
            scene.sendPointerEvent(PointerEventType.Press, Offset(deleteX, deleteY))
            renderSignature(scene)
            scene.sendPointerEvent(PointerEventType.Release, Offset(deleteX, deleteY))
            renderSignature(scene)
            assertEquals(2, store.works().first().size, "Tapping delete must require confirmation before removing downloaded work.")

            // Ensure store still holds both works intact.
            assertNotNull(store.work(mangaKey))
            assertNotNull(store.work(novelKey))
        } finally {
            scene.close()
            manager.close()
        }
    }

    @Test
    fun matchesDownloadedWorkMatchesTitlePluginAndAuthorsCaseInsensitively() {
        val id = MediaId("p", MediaKind.MANGA, "1")
        val work = OfflineDownloadedWork(
            workKey = MediaLibraryWorkKey("src", id, "a".repeat(64)),
            kind = MediaKind.MANGA,
            pluginId = "p",
            pluginName = "MangaDex",
            title = "Frieren: Beyond Journey's End",
            authors = listOf("Kanehito Yamada", "Tsukasa Abe"),
            item = MediaItem(id, "Frieren: Beyond Journey's End", "https://example.invalid/1"),
            chapterCount = 3,
            totalBytes = 4096L,
            updatedAtEpochMillis = 1L,
        )
        assertTrue(matchesDownloadedWork(work, ""))
        assertTrue(matchesDownloadedWork(work, "   "))
        assertTrue(matchesDownloadedWork(work, "frieren"))
        assertTrue(matchesDownloadedWork(work, "MANGADEX"))
        assertTrue(matchesDownloadedWork(work, "yamada"))
        assertFalse(matchesDownloadedWork(work, "one piece"))
    }

    @Test
    fun filterAppearsAtThresholdAndClearAllShowsToast() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val toasts = EviloToastState()
        val pub = "d".repeat(64)
        repeat(DOWNLOADS_FILTER_THRESHOLD) { index ->
            val id = MediaId("plugin.$index", MediaKind.NOVEL, "work-$index")
            val key = MediaLibraryWorkKey("src", id, pub)
            val item = MediaItem(id, "Offline Novel $index", "https://example.invalid/$index")
            val chapter = MediaChapter(id, "ch-1", "Chapter 1", "https://example.invalid/$index/1")
            store.saveChapter(
                workKey = key,
                pluginName = "Source$index",
                item = item,
                chapter = chapter,
                chapterIndex = 0,
                textContent = "Offline chapter text $index",
                pages = emptyList(),
            )
        }
        val scene = ImageComposeScene(480, 900, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    DownloadsScreen(dispatch = {}, manager = manager)
                }
            }
        }
        try {
            renderSignature(scene)
            val searchField = allNodes(scene).firstOrNull {
                it.config.getOrNull(SemanticsActions.SetText) != null
            }
            assertNotNull(searchField, "Filter field should appear once downloaded works reach threshold.")
            searchField.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("zzz-no-match"))
            renderSignature(scene)
            assertTrue(
                allNodes(scene).none { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Offline Novel 0" } == true
                },
                "Unmatched filter query should hide non-matching downloaded works.",
            )
            val clearFiltersButton = allNodes(scene).firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text.contains("Clear", ignoreCase = true) && !it.text.contains("downloads", ignoreCase = true) ||
                            it.text.contains("清除筛选")
                    } == true
            }
            assertNotNull(clearFiltersButton, "Empty filter state should offer a Clear filters button.")
            clearFiltersButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            assertTrue(
                allNodes(scene).any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Offline Novel 0" } == true
                },
                "Clearing filters should restore downloaded works.",
            )

            val clearAllTrigger = allNodes(scene).firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text.contains("Clear all", ignoreCase = true) || it.text.contains("清空全部")
                    } == true
            }
            assertNotNull(clearAllTrigger, "Downloaded works header should expose Clear all button.")
            clearAllTrigger.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            val confirmButton = allNodes(scene).lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text.contains("Clear all", ignoreCase = true) || it.text.contains("清空全部")
                    } == true
            }
            assertNotNull(confirmButton, "Clear all dialog should expose a confirmation button.")
            confirmButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            assertTrue(store.works().first().isEmpty(), "Confirming Clear all should empty offline downloads.")
            assertNotNull(toasts.current, "Clearing all downloads should display a confirmation toast.")
        } finally {
            scene.close()
            manager.close()
        }
    }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            result += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(6) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 16) {
                for (x in 0 until pixels.width step 16) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
