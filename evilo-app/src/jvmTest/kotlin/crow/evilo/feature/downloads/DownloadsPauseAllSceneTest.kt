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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsPauseAllSceneTest {
    @Test
    fun downloadsPagePausesAllAndResumesAllAtLargeText() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val toasts = EviloToastState()
        val publisher = "a".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "scene-pause-all")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Pause All Manga", "https://example.invalid/pause-all")
        val chapters = (1..3).map { index ->
            MediaChapter(mediaId, "ch-$index", "Chapter $index", "https://example.invalid/$index", number = index.toDouble())
        }
        val session = SceneGatedSession(publisher)
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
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
            assertEquals(3, manager.enqueue(workKey, "Demo", item,
                chapters.mapIndexed { index, chapter -> index to chapter }, session))
            settle(scene)
            assertTrue(session.secondPageStarted.isCompleted, "The first chapter must be transferring before Pause all.")
            assertTrue(hasText(scene, "3 downloading"))
            val pauseAll = button(scene, "Pause all")
            val cancelAll = button(scene, "Cancel all")
            assertTouchTargets(listOf("Pause all" to pauseAll, "Cancel all" to cancelAll))
            assertDisjoint(pauseAll, cancelAll)
            assertTrue(buttonLabels(scene, "Pause").size == 3, "Each active task card keeps its own Pause action.")
            capture(scene, "downloads-pause-all-active-360")

            tap(scene, pauseAll.boundsInRoot.center)
            settle(scene)
            val paused = manager.queueState.value
            assertEquals(0, paused.activeCount)
            assertEquals(3, paused.pausedCount)
            assertTrue(paused.tasks.all { it.status == OfflineDownloadStatus.PAUSED && it.error == null })
            assertEquals(3, store.pausedDownloads().size)
            assertTrue(hasText(scene, "3 paused"), "Queue subtitle must report the accurate paused count.")
            assertFalse(hasButton(scene, "Pause all"), "Pause all must disappear when nothing is active.")
            assertTrue(buttonLabels(scene, "Resume").size == 3, "Each paused task card shows Resume.")
            val resumeAll = button(scene, "Resume all")
            val cancelAllPaused = button(scene, "Cancel all")
            assertTouchTargets(listOf("Resume all" to resumeAll, "Cancel all" to cancelAllPaused))
            assertDisjoint(resumeAll, cancelAllPaused)
            capture(scene, "downloads-pause-all-paused-360")

            tap(scene, resumeAll.boundsInRoot.center)
            settle(scene)
            val resumed = manager.queueState.value
            assertEquals(0, resumed.pausedCount)
            assertTrue(resumed.tasks.all { it.status == OfflineDownloadStatus.COMPLETED && it.error == null })
            assertEquals(setOf("ch-1", "ch-2", "ch-3"), store.downloadedChapterIds(workKey).first())
            assertTrue(store.pausedDownloads().isEmpty())
            assertFalse(hasButton(scene, "Resume all"))
            assertFalse(hasButton(scene, "Pause all"))
            assertEquals(listOf("ch-1", "ch-3", "ch-2"), session.contentRequests,
                "Resume all must resume in queue order and reuse the first chapter's fetched content.")
            assertEquals(3, session.pageRequests.count { it.endsWith("/0.png") })
            assertEquals(4, session.pageRequests.count { it.endsWith("/1.png") })
            listOf("ch-1", "ch-2", "ch-3").forEach { id ->
                assertEquals(listOf(0, 1), store.chapterContent(workKey, id)?.pageIndices)
            }
            capture(scene, "downloads-resume-all-360")
        } finally {
            scene.close()
            manager.close()
        }
    }

    @Test
    fun resumeAllShowsNoticeWhenRestoredPausedTaskHasNoSession() = runTest {
        val store = MemoryOfflineDownloadStore()
        val publisher = "b".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "scene-resume-all-missing")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Restored Pause", "https://example.invalid/restored")
        val chapter = MediaChapter(mediaId, "ch-1", "Chapter 1", "https://example.invalid/restored/1", number = 1.0)
        store.savePausedDownload(OfflinePausedDownload(workKey, "Demo", item, chapter, 0, completedPages = 1, totalPages = 2))
        val manager = OfflineDownloadManager(store, this)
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
            advanceUntilIdle()
            settle(scene)
            assertEquals(1, manager.queueState.value.pausedCount)
            val resumeAll = button(scene, "Resume all")
            assertTouchTargets(listOf("Resume all" to resumeAll))
            assertTrue(hasText(scene, "1 paused"))
            assertTrue(hasText(scene, "Paused · 1 / 2 pages"))
            tap(scene, resumeAll.boundsInRoot.center)
            settle(scene)
            assertEquals(OfflineDownloadStatus.PAUSED, manager.queueState.value.tasks.single().status)
            assertEquals(1, manager.queueState.value.pausedCount)
            assertEquals(1, store.pausedDownloads().size)
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Some paused downloads need their title reopened before resuming.", toast.message)
            assertTrue(hasButton(scene, "Resume all"),
                "Unresumable paused tasks remain in the queue with Resume all available.")
            capture(scene, "downloads-resume-all-unavailable-360")
        } finally {
            scene.close()
            manager.close()
        }
    }

    private class SceneGatedSession(private val publisher: String) : MediaSourceSession {
        val contentRequests = mutableListOf<String>()
        val secondPageStarted = CompletableDeferred<Unit>()
        val pageRequests = mutableListOf<String>()
        private var heldSecondPage = false

        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))

            override suspend fun execute(operation: PluginOperation): PluginResult {
                if (operation.operation != PluginOperationKind.CONTENT) return PluginResult()
                contentRequests += operation.chapter?.id ?: error("Missing chapter")
                return PluginResult(content = MediaContent(images = listOf(
                    Page(0, "https://cdn.example/0.png"),
                    Page(1, "https://cdn.example/1.png"),
                )))
            }

            override suspend fun close() = Unit
        }

        override fun approveImageRequest(url: String, headers: Map<String, String>) =
            SourceRequest(url = url, headers = headers)

        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
            pageRequests += url
            val index = url.substringAfterLast('/').substringBefore('.').toInt()
            if (index == 1 && !heldSecondPage) {
                heldSecondPage = true
                secondPageStarted.complete(Unit)
                awaitCancellation()
            }
            return byteArrayOf(index.toByte())
        }

        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun hasButton(scene: ImageComposeScene, label: String): Boolean =
        buttonLabels(scene, label).isNotEmpty()

    private fun buttonLabels(scene: ImageComposeScene, label: String): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(controls: List<Pair<String, SemanticsNode>>) {
        controls.forEach { (label, node) ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
        }
    }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "Queue actions must not overlap: $a / $b",
        )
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
