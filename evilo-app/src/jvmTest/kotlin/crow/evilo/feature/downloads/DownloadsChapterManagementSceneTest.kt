package crow.evilo.feature.downloads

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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsChapterManagementSceneTest {
    @Test
    fun downloadedWorkChapterDialogOpensChapterAndDeletesSingleOrLastChapter() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val publisher = "7".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "chapter-manage")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Managed Manga", "https://provider.example/manage")
        val first = MediaChapter(mediaId, "ch-1", "Chapter 1", "https://provider.example/1", number = 1.0)
        val second = MediaChapter(mediaId, "ch-2", "Chapter 2", "https://provider.example/2", number = 2.0)
        saveOffline(store, workKey, item, first, 0, pages = 2)
        saveOffline(store, workKey, item, second, 1, pages = 1)
        val toasts = EviloToastState()
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, 1.6f),
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = { dispatched += it }, manager = manager)
                    }
                }
            }
        }
        try {
            settle(scene)
            val manage = nodeByDescription(scene, "Manage downloaded chapters")
            assertTrue(manage.boundsInRoot.width >= 47.5f && manage.boundsInRoot.height >= 47.5f,
                "Manage chapters needs a 48dp touch target: ${manage.boundsInRoot}")
            assertTrue(manage.boundsInRoot.left >= -0.5f && manage.boundsInRoot.right <= 360.5f)
            tap(scene, manage.boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Downloaded chapters"))
            assertTrue(hasText(scene, "Managed Manga"))
            assertTrue(hasText(scene, "Chapter 1") && hasText(scene, "Chapter 2"))
            assertTrue(hasText(scene, "Pages 2 · 2 KB") && hasText(scene, "Pages 1 · 1 KB"))
            val opens = buttons(scene, "Open chapter")
            assertEquals(2, opens.size)
            val deletes = nodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Delete chapter" } == true
            }.sortedBy { it.boundsInRoot.top }
            assertEquals(2, deletes.size)
            (opens + deletes).forEach { node ->
                assertTrue(node.boundsInRoot.width >= 47.5f && node.boundsInRoot.height >= 47.5f,
                    "Chapter management actions need 48dp targets: ${node.boundsInRoot}")
                assertTrue(node.boundsInRoot.left >= -0.5f && node.boundsInRoot.right <= 360.5f)
            }
            capture(scene, "downloads-manage-chapters-360")

            tap(scene, opens.first().boundsInRoot.center)
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.OpenOfflineWork(workKey, "ch-1")), dispatched)
            assertFalse(hasText(scene, "Downloaded chapters"), "Opening a chapter must close the management dialog.")

            tap(scene, nodeByDescription(scene, "Manage downloaded chapters").boundsInRoot.center)
            settle(scene)
            tap(scene, sortedDeleteButtons(scene).first().boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Delete downloaded chapter \"Chapter 1\"?"))
            capture(scene, "downloads-delete-chapter-confirm-360")
            tap(scene, button(scene, "Cancel").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Downloaded chapters"))
            assertEquals(2, store.chapterList(workKey).size)

            tap(scene, sortedDeleteButtons(scene).first().boundsInRoot.center)
            settle(scene)
            tap(scene, button(scene, "Delete chapter").boundsInRoot.center)
            settle(scene)
            assertNotNull(toasts.current)
            assertEquals("Deleted downloaded chapter.", toasts.current?.message)
            assertTrue(hasText(scene, "Downloaded chapters"), "Management remains open after deleting one chapter.")
            assertFalse(hasText(scene, "Chapter 1"))
            assertTrue(hasText(scene, "Chapter 2"))
            assertEquals(listOf("ch-2"), store.chapterList(workKey).map { it.chapterId })
            assertEquals(1, store.works().first().size)

            tap(scene, sortedDeleteButtons(scene).single().boundsInRoot.center)
            settle(scene)
            tap(scene, button(scene, "Delete chapter").boundsInRoot.center)
            settle(scene)
            assertFalse(hasText(scene, "Downloaded chapters"), "Deleting the last chapter closes the management dialog.")
            assertNull(store.work(workKey), "Deleting the last chapter must not leave an empty work row.")
            assertTrue(store.works().first().isEmpty())
            assertTrue(hasTextContaining(scene, "No downloaded chapters yet"))
            capture(scene, "downloads-empty-after-last-chapter-360")
        } finally {
            scene.close()
            manager.close()
        }
    }

    @Test
    fun failedChapterDeleteKeepsDataAndShowsToast() = runTest {
        val delegate = MemoryOfflineDownloadStore()
        val publisher = "8".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "chapter-delete-fail")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Failing Manga", "https://provider.example/fail")
        val chapter = MediaChapter(mediaId, "ch-1", "Chapter 1", "https://provider.example/fail/1", number = 1.0)
        saveOffline(delegate, workKey, item, chapter, 0, pages = 1)
        val store = object : OfflineDownloadStore by delegate {
            override suspend fun deleteChapter(workKey: MediaLibraryWorkKey, chapterId: String) {
                error("Disk failed")
            }
        }
        val manager = OfflineDownloadManager(store, backgroundScope)
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 760, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, 1.6f),
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = {}, manager = manager)
                    }
                }
            }
        }
        try {
            settle(scene)
            tap(scene, nodeByDescription(scene, "Manage downloaded chapters").boundsInRoot.center)
            settle(scene)
            tap(scene, sortedDeleteButtons(scene).single().boundsInRoot.center)
            settle(scene)
            tap(scene, button(scene, "Delete chapter").boundsInRoot.center)
            settle(scene)
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Could not delete offline downloads.", toast.message)
            assertTrue(hasText(scene, "Delete downloaded chapter \"Chapter 1\"?"),
                "A failed delete keeps the confirmation dialog for retry or cancel.")
            assertEquals(1, delegate.chapterList(workKey).size)
            assertNotNull(delegate.work(workKey))
        } finally {
            scene.close()
            manager.close()
        }
    }

    private suspend fun saveOffline(
        store: MemoryOfflineDownloadStore,
        workKey: MediaLibraryWorkKey,
        item: MediaItem,
        chapter: MediaChapter,
        index: Int,
        pages: Int,
    ) {
        store.saveChapter(
            workKey = workKey,
            pluginName = "Demo source",
            item = item,
            chapter = chapter,
            chapterIndex = index,
            textContent = null,
            pages = List(pages) { page -> OfflineChapterPage(page, "https://cdn.example/$page.png", ByteArray(1024) { 1 }) },
        )
    }

    private fun sortedDeleteButtons(scene: ImageComposeScene): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Delete chapter" } == true
        }.sortedBy { it.boundsInRoot.top }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun buttons(scene: ImageComposeScene, label: String): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }.sortedBy { it.boundsInRoot.top }

    private fun nodeByDescription(scene: ImageComposeScene, text: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun hasTextContaining(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(text, ignoreCase = true) } == true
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
}
