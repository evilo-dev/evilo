package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginLabel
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class MediaDetailsChapterActionsSceneTest {
    @Test
    fun chapterInlineActionsMeet48dpAndTriggerSingleAction() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "work-actions")
        val item = MediaItem(itemId, "Action Manga", "https://example.invalid/work-actions")
        val longTitle = "Second chapter with an extremely long title that should truncate cleanly inside the chapter row"
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1", number = 1.0),
            MediaChapter(itemId, "ch-2", longTitle, "https://example.invalid/2", number = 2.0),
            MediaChapter(itemId, "ch-3", "Third", "https://example.invalid/3", number = 3.0),
        )
        val pub = "d".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Action Manga", listOf("Hana Sato"))
        val library = MemoryMediaLibraryStore()
        val downloadStore = MemoryOfflineDownloadStore()
        downloadStore.saveChapter(workKey, "Demo source", item, chapters[0], 0, null, emptyList(), null)
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession(pub)
        val sessionImages = images.sessionImages(session)
        val downloadManager = OfflineDownloadManager(downloadStore, backgroundScope)
        val toasts = EviloToastState()
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 0,
            detailsLoaded = true,
        )
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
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
                                library = library,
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
            val delete = control(scene, "Delete chapter").single()
            val downloads = controls(scene, "Download chapter").sortedBy { it.boundsInRoot.top }
            assertEquals(2, downloads.size, "Two chapters are not downloaded yet.")
            val bookmarks = nodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Bookmark ") } == true
            }.sortedBy { it.boundsInRoot.top }
            assertEquals(3, bookmarks.size, "Each chapter row should expose a bookmark toggle.")

            val actions = listOf(delete) + downloads + bookmarks
            actions.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "Chapter action needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "Chapter action must stay inside 360dp: $bounds")
            }
            for (first in actions.indices) for (second in first + 1 until actions.size) {
                val a = actions[first].boundsInRoot
                val b = actions[second].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Chapter actions must not overlap: $a / $b",
                )
            }
            val longTitleNode = nodes(scene).firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longTitle } == true
            }
            assertNotNull(longTitleNode, "Long chapter title should remain present in row semantics.")
            assertTrue(longTitleNode.boundsInRoot.right <= 360.5f,
                "Long chapter title must stay inside 360dp: ${longTitleNode.boundsInRoot}")
            capture(scene, "media-details-chapter-actions-360")

            val firstBookmark = bookmarks.first()
            tap(scene, firstBookmark.boundsInRoot.center)
            settle(scene)
            assertNotNull(library.bookmark(workKey, chapters[0].id).first(),
                "Bookmark action must save the chapter bookmark.")

            tap(scene, delete.boundsInRoot.center)
            settle(scene)
            assertTrue(scene.hasText("Delete downloaded chapter \"First\"?"),
                "Delete action must open the confirmation dialog.")
            assertTrue(downloadStore.chapterList(workKey).isNotEmpty(), "Opening confirmation must not delete yet.")
            val cancel = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Cancel" } == true
            }
            tap(scene, cancel.boundsInRoot.center)
            settle(scene)

            tap(scene, downloads.first().boundsInRoot.center)
            settle(scene)
            assertTrue(downloadManager.queueState.value.tasks.any { it.chapterId == chapters[1].id },
                "Download action must enqueue the selected chapter.")

            val select = sceneTextButton(scene, "Select chapters")
            val selectBounds = select.boundsInRoot
            assertTrue(selectBounds.height >= 39.5f, "Select chapters must share the compact 40dp action height: $selectBounds")
            assertTrue(selectBounds.left >= -0.5f && selectBounds.right <= 360.5f, "Select chapters outside 360dp: $selectBounds")
            val downloadAll = sceneTextButton(scene, "Download all")
            val downloadBounds = downloadAll.boundsInRoot
            assertTrue(
                selectBounds.right <= downloadBounds.left + 0.5f || downloadBounds.right <= selectBounds.left + 0.5f ||
                    selectBounds.bottom <= downloadBounds.top + 0.5f || downloadBounds.bottom <= selectBounds.top + 0.5f,
                "Select chapters must not overlap Download all: $selectBounds vs $downloadBounds",
            )
            capture(scene, "media-details-select-chapters-360")
            tap(scene, selectBounds.center)
            settle(scene)
            val done = sceneTextButton(scene, "Done")
            val doneBounds = done.boundsInRoot
            assertTrue(doneBounds.height >= 39.5f, "Done must share the compact 40dp action height: $doneBounds")
            assertTrue(doneBounds.left >= -0.5f && doneBounds.right <= 360.5f, "Done outside 360dp: $doneBounds")
            capture(scene, "media-details-select-done-360")
            tap(scene, doneBounds.center)
            settle(scene)
            assertEquals("Select", sceneTextButton(scene, "Select chapters").let { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            }, "Done must return to selection mode button once.")
        } finally {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun sceneTextButton(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true || node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
        }

    @Test
    fun pluginActionAndSavedChapterRetryShareCompactPillsAndActOnce() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "work-actions-state")
        val item = MediaItem(itemId, "Action Manga", "https://example.invalid/work-actions-state")
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1"),
        )
        val pub = "a".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Action Manga", listOf("Hana Sato"))
        val library = MemoryMediaLibraryStore()
        val downloadStore = MemoryOfflineDownloadStore()
        downloadStore.saveChapter(workKey, "Demo source", item, chapters[0], 0, null, emptyList(), null)
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession(pub)
        val sessionImages = images.sessionImages(session)
        val downloadManager = OfflineDownloadManager(downloadStore, backgroundScope)
        val toasts = EviloToastState()
        val configuration = PluginConfiguration(
            entries = listOf(PluginInteractionEntry("options", PluginLabel("Options"),
                setOf(PluginInteractionLocation.WORK_DETAILS))),
        )
        var interactions = 0
        var retries = 0
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 0,
            detailsLoaded = true,
            savedChapterMissing = false,
            savedChapterListIncomplete = true,
        )
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = state,
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = { retries++ },
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = configuration,
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = { interactions++ },
                                onResume = {},
                                library = library,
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
            val pluginAction = sceneTextButton(scene, "Options")
            val retry = sceneTextButton(scene, "Retry")
            listOf("Options" to pluginAction, "Retry" to retry).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 39.5f, "$label must share the compact 40dp action height: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            assertTrue(
                pluginAction.boundsInRoot.bottom <= retry.boundsInRoot.top + 0.5f ||
                    retry.boundsInRoot.bottom <= pluginAction.boundsInRoot.top + 0.5f ||
                    pluginAction.boundsInRoot.right <= retry.boundsInRoot.left + 0.5f ||
                    retry.boundsInRoot.right <= pluginAction.boundsInRoot.left + 0.5f,
                "Plugin action and Retry must not overlap: ${pluginAction.boundsInRoot} vs ${retry.boundsInRoot}",
            )
            capture(scene, "media-details-plugin-action-retry-360")
            pluginAction.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, interactions, "Plugin action must fire once.")
            sceneTextButton(scene, "Retry").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Saved chapter Retry must fire once.")
        } finally {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun control(scene: ImageComposeScene, description: String): List<SemanticsNode> = controls(scene, description)

    private fun controls(scene: ImageComposeScene, description: String): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes(this).any { node ->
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
        repeat(30) {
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
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }
}
