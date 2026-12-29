package crow.evilo.feature.downloads

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.model.Page
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsQueueFilterSceneTest {
    @Test
    fun queueFilterGroupsTasksKeepsUnderlyingOperationsAndClearsEmptyFilter() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val toasts = EviloToastState()
        val publisher = "f".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "queue-filter")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Filter Manga", "https://example.invalid/filter")
        val labels = listOf("Completed", "Failed", "Cancelled", "Paused", "Active")
        val chapters = labels.mapIndexed { index, label ->
            MediaChapter(mediaId, "ch-${index + 1}", "$label Chapter", "https://example.invalid/ch-${index + 1}",
                number = (index + 1).toDouble())
        }
        val session = SceneFilterSession(publisher)
        val scene = ImageComposeScene(360, 2200, coroutineContext = backgroundScope.coroutineContext) {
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
            assertEquals(5, manager.enqueue(workKey, "Demo", item, chapters.mapIndexed { index, chapter -> index to chapter }, session))
            assertTrue(manager.pause(workKey, "ch-4"), "Queued Paused chapter should park before the worker starts it.")
            runCurrent()
            assertTrue(session.ch3Started.isCompleted, "Worker must reach Cancelled chapter after Completed and Failed finish.")
            assertCompletedFailedAndActive(manager)
            manager.cancel(workKey, "ch-3")
            runCurrent()
            assertTrue(session.ch5Started.isCompleted, "Cancelling the active download must let the worker start the last chapter.")
            assertEquals(OfflineDownloadStatus.CANCELLED, manager.status("ch-3"))
            assertEquals(OfflineDownloadStatus.PAUSED, manager.status("ch-4"))
            assertEquals(OfflineDownloadStatus.DOWNLOADING, manager.status("ch-5"))
            assertEquals(1, store.pausedDownloads().size)
            assertEquals(setOf("ch-1"), store.downloadedChapterIds(workKey).first())
            settle(scene)

            val allChip = chip(scene, "All (5)")
            assertEquals(true, allChip.config.getOrNull(SemanticsProperties.Selected))
            listOf("Active (1)", "Paused (1)", "Failed & cancelled (2)", "Completed (1)").forEach { label ->
                assertEquals(false, chip(scene, label).config.getOrNull(SemanticsProperties.Selected), "$label must start unselected.")
                assertEquals(Role.RadioButton, chip(scene, label).config.getOrNull(SemanticsProperties.Role))
            }
            val chips = listOf("All (5)", "Active (1)", "Paused (1)", "Failed & cancelled (2)", "Completed (1)")
                .map { chip(scene, it) }
            assertTouchTargets(chips, "Filter chips")
            assertDisjoint(chips, "Filter chips")
            listOf("Pause all", "Resume all", "Cancel all", "Clear finished").forEach { label ->
                val action = button(scene, label)
                assertTouchTargets(listOf(action), label)
                assertDisjoint(chips + action, "Header actions and filter chips")
            }
            listOf("Completed Chapter", "Failed Chapter", "Cancelled Chapter", "Paused Chapter", "Active Chapter").forEach { label ->
                assertTrue(hasText(scene, label), "All filter must show $label.")
            }
            assertTrue(hasText(scene, "5"), "Queue header count must show all five tasks.")
            capture(scene, "downloads-filter-all-360")

            clickChip(scene, "Paused (1)")
            assertEquals(true, chip(scene, "Paused (1)").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, chip(scene, "All (5)").config.getOrNull(SemanticsProperties.Selected))
            assertTrue(hasText(scene, "Paused Chapter"))
            listOf("Completed Chapter", "Failed Chapter", "Cancelled Chapter", "Active Chapter").forEach { label ->
                assertFalse(hasText(scene, label), "Paused filter must hide $label.")
            }
            assertTrue(hasText(scene, "1"), "Queue header count must follow the filtered list.")
            assertTrue(hasText(scene, "Showing 1 of 5 tasks"), "Filtered subtitle must explain the visible subset.")
            assertEquals(5, manager.queueState.value.tasks.size)
            assertEquals(1, store.pausedDownloads().size)
            capture(scene, "downloads-filter-paused-360")

            clickChip(scene, "Completed (1)")
            assertTrue(hasText(scene, "Completed Chapter"))
            assertFalse(hasText(scene, "Paused Chapter"))
            clickButton(scene, "Clear finished")
            assertTrue(hasButton(scene, "Clear filter"), "Clearing finished tasks under an empty filter must offer Clear filter.")
            assertTrue(hasText(scene, "No matching tasks"))
            assertEquals(setOf("ch-4", "ch-5"),
                manager.queueState.value.tasks.map { it.chapterId }.toSet(),
                "Clear finished must remove completed, failed and cancelled tasks only.")
            assertEquals(1, store.pausedDownloads().size, "Paused persistence must survive clear finished under a filter.")
            assertTrue(hasText(scene, "0"), "Empty filtered queue must report zero visible tasks.")
            capture(scene, "downloads-filter-completed-empty-360")

            clickButton(scene, "Clear filter")
            assertEquals(true, chip(scene, "All (2)").config.getOrNull(SemanticsProperties.Selected))
            listOf("All (2)", "Active (1)", "Paused (1)", "Failed & cancelled (0)", "Completed (0)").forEach { label ->
                chip(scene, label)
            }
            assertTrue(hasText(scene, "Active Chapter"))
            assertTrue(hasText(scene, "Paused Chapter"))
            assertFalse(hasText(scene, "Completed Chapter"))

            clickChip(scene, "Paused (1)")
            assertTrue(hasText(scene, "Paused Chapter"))
            clickButton(scene, "Cancel")
            assertTrue(hasButton(scene, "Clear filter"))
            assertEquals(OfflineDownloadStatus.CANCELLED, manager.status("ch-4"))
            assertEquals(OfflineDownloadStatus.DOWNLOADING, manager.status("ch-5"))
            assertTrue(store.pausedDownloads().isEmpty(), "Cancelling a filtered paused task must delete its persisted pause row.")
            clickButton(scene, "Clear filter")
            clickChip(scene, "Active (1)")
            assertTrue(hasText(scene, "Active Chapter"))
            clickButton(scene, "Pause")
            assertEquals(OfflineDownloadStatus.PAUSED, manager.status("ch-5"))
            assertEquals(1, store.pausedDownloads().size, "Pausing a filtered active task must persist paused progress.")
            assertTrue(hasButton(scene, "Clear filter"))

            clickButton(scene, "Clear filter")
            clickChip(scene, "Paused (1)")
            assertTrue(hasText(scene, "Active Chapter"))
            clickButton(scene, "Resume")
            settle(scene)
            assertTrue(hasButton(scene, "Clear filter"), "Resumed task leaves the Paused filter and shows its empty state.")
            assertEquals(OfflineDownloadStatus.DOWNLOADING, manager.status("ch-5"))
            assertTrue(store.pausedDownloads().isEmpty(), "Resuming must remove the persisted paused row.")
            clickButton(scene, "Clear filter")
            assertTrue(hasText(scene, "Active Chapter"))
            assertTrue(hasText(scene, "Paused Chapter"))
            assertTrue(hasText(scene, "2"))
            assertEquals(2, manager.queueState.value.tasks.size)
            assertTrue(store.pausedDownloads().isEmpty(), "The paused state must be cleared after resuming.")
        } finally {
            scene.close()
            manager.close()
        }
    }

    private suspend fun assertCompletedFailedAndActive(manager: OfflineDownloadManager) {
        assertEquals(OfflineDownloadStatus.COMPLETED, manager.status("ch-1"))
        assertEquals(OfflineDownloadStatus.FAILED, manager.status("ch-2"))
        assertEquals(OfflineDownloadStatus.DOWNLOADING, manager.status("ch-3"))
    }

    private fun OfflineDownloadManager.status(chapterId: String): OfflineDownloadStatus? =
        queueState.value.tasks.firstOrNull { it.chapterId == chapterId }?.status

    private class SceneFilterSession(private val publisher: String) : MediaSourceSession {
        val ch3Started = CompletableDeferred<Unit>()
        val ch5Started = CompletableDeferred<Unit>()
        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult {
                if (operation.operation != PluginOperationKind.CONTENT) return PluginResult()
                val chapter = operation.chapter ?: error("Missing chapter")
                if (chapter.id == "ch-2") error("Server rejected chapter")
                return PluginResult(content = MediaContent(images = listOf(
                    Page(0, "https://cdn.example/${chapter.id}/0.png"),
                )))
            }
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
            when {
                "/ch-3/" in url -> { ch3Started.complete(Unit); awaitCancellation() }
                "/ch-5/" in url -> { ch5Started.complete(Unit); awaitCancellation() }
            }
            return byteArrayOf(1, 2, 3)
        }
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }

    private fun chip(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun TestScope.clickChip(scene: ImageComposeScene, label: String) {
        chip(scene, label).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        settle(scene)
    }

    private fun TestScope.clickButton(scene: ImageComposeScene, label: String) {
        button(scene, label).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        settle(scene)
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) != Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun hasButton(scene: ImageComposeScene, label: String): Boolean =
        nodes(scene).any { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) != Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(nodes: List<SemanticsNode>, label: String) {
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
            assertTrue(bounds.width >= 47.5f, "$label needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
        }
    }

    private fun assertDisjoint(nodes: List<SemanticsNode>, label: String) {
        for (first in nodes.indices) for (second in first + 1 until nodes.size) {
            val a = nodes[first].boundsInRoot
            val b = nodes[second].boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "$label must not overlap: $a / $b",
            )
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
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
