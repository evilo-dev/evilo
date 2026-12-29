package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class MediaDetailsSelectionAllSceneTest {
    @Test
    fun selectAllUsesOnlyVisibleFilteredChaptersAndHandlesEmptyResults() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "selection-all")
        val item = MediaItem(itemId, "Select All Manga", "https://example.invalid/selection-all")
        val chapters = (1..10).map { index ->
            MediaChapter(itemId, "ch-$index", "Chapter $index", "https://example.invalid/$index", number = index.toDouble())
        }
        val pub = "e".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Select All Manga", listOf("Hana Sato"))
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession(pub)
        val sessionImages = images.sessionImages(session)
        val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), backgroundScope)
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 0,
            detailsLoaded = true,
        )
        val scene = ImageComposeScene(360, 1400, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalEviloToastState provides EviloToastState(),
                LocalDensity provides Density(1f, 1.6f),
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = state,
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = {},
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = work,
                                sourceName = "Demo source",
                                downloadSession = session,
                                downloadManager = downloadManager,
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            setSearch(scene, "Chapter 1")
            settle(scene)
            assertTrue(hasText(scene, "Chapter 1") && hasText(scene, "Chapter 10"))
            assertTrue(!hasText(scene, "Chapter 2"), "Search must hide chapters outside the filtered result.")

            tap(scene, button(scene, "Select chapters").boundsInRoot.center)
            settle(scene)
            val downloadZero = button(scene, "Download (0)")
            val selectAll = button(scene, "Select all")
            val clearSelection = button(scene, "Clear selection")
            val done = button(scene, "Done")
            val toolbar = listOf(
                "Download (0)" to downloadZero,
                "Select all" to selectAll,
                "Clear selection" to clearSelection,
                "Done" to done,
            )
            assertCompactToolbar(toolbar)
            assertNotNull(clearSelection.config.getOrNull(SemanticsProperties.Disabled),
                "Clear selection starts disabled with nothing selected.")
            assertTrue(selectAll.config.getOrNull(SemanticsProperties.Disabled) == null)

            tap(scene, selectAll.boundsInRoot.center)
            settle(scene)
            val visibleRows = selectionRows(scene)
            assertEquals(2, visibleRows.size, "Only the two filtered chapter rows are selectable.")
            assertTrue(visibleRows.all { it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On })
            val allSelected = button(scene, "All selected")
            assertNotNull(allSelected.config.getOrNull(SemanticsProperties.Disabled),
                "Select all must show the selected state and stop acting once every visible chapter is selected.")
            val downloadTwo = button(scene, "Download (2)")
            assertTrue(downloadTwo.config.getOrNull(SemanticsProperties.Disabled) == null)
            val clearEnabled = button(scene, "Clear selection")
            assertTrue(clearEnabled.config.getOrNull(SemanticsProperties.Disabled) == null)
            assertCompactToolbar(listOf(
                "Download (2)" to downloadTwo,
                "All selected" to allSelected,
                "Clear selection" to clearEnabled,
                "Done" to button(scene, "Done"),
            ))
            capture(scene, "detail-selection-all-filtered-360")

            tap(scene, clearEnabled.boundsInRoot.center)
            settle(scene)
            assertTrue(selectionRows(scene).all { it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.Off })
            assertTrue(hasText(scene, "Download (0)"))
            tap(scene, button(scene, "Select all").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Download (2)"))
            tap(scene, button(scene, "Download (2)").boundsInRoot.center)
            settle(scene)
            val queued = downloadManager.queueState.value.tasks
            assertEquals(2, queued.size, "Download must enqueue only the two filtered selected chapters.")
            assertEquals(setOf("ch-1", "ch-10"), queued.map { it.chapterId }.toSet())

            setSearch(scene, "zzz-no-match")
            settle(scene)
            assertTrue(hasText(scene, "No matching chapters"))
            tap(scene, button(scene, "Select chapters").boundsInRoot.center)
            settle(scene)
            val emptySelectAll = button(scene, "Select all")
            val emptyClear = button(scene, "Clear selection")
            val emptyDownload = button(scene, "Download (0)")
            assertNotNull(emptySelectAll.config.getOrNull(SemanticsProperties.Disabled),
                "Select all must be disabled when the visible filtered result is empty.")
            assertNotNull(emptyClear.config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(emptyDownload.config.getOrNull(SemanticsProperties.Disabled))
            assertCompactToolbar(listOf(
                "Download (0)" to emptyDownload,
                "Select all" to emptySelectAll,
                "Clear selection" to emptyClear,
                "Done" to button(scene, "Done"),
            ))
            capture(scene, "detail-selection-empty-360")

            tap(scene, button(scene, "Clear filters").boundsInRoot.center)
            settle(scene)
            val restoredSelectAll = button(scene, "Select all")
            assertTrue(restoredSelectAll.config.getOrNull(SemanticsProperties.Disabled) == null,
                "Clearing the empty filter restores Select all for the full chapter list.")
            tap(scene, restoredSelectAll.boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Download (10)"), "Select all must select all ten visible chapters after clearing filters.")
            capture(scene, "detail-selection-all-360")
        } finally {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun assertCompactToolbar(buttons: List<Pair<String, SemanticsNode>>) {
        buttons.forEach { (label, node) ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.height >= 39.5f, "$label must keep the compact action height: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
        }
        for (first in buttons.indices) for (second in first + 1 until buttons.size) {
            val a = buttons[first].second.boundsInRoot
            val b = buttons[second].second.boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "${buttons[first].first} and ${buttons[second].first} must not overlap: $a / $b",
            )
        }
    }

    private fun selectionRows(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox
    }

    private fun setSearch(scene: ImageComposeScene, value: String) {
        val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
        field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(value))
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true || node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }

    private class FakeSession(private val pub: String) : MediaSourceSession {
        override val verifiedPublisherId: String = pub
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA, MediaKind.NOVEL), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }
}
