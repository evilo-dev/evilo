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
class DownloadsPauseResumeSceneTest {
    @Test
    fun downloadsPagePausesResumesAndShowsClearStatusAtLargeText() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val toasts = EviloToastState()
        val publisher = "e".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "scene-pause")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Pause Manga", "https://example.invalid/pause")
        val chapter = MediaChapter(mediaId, "ch-1", "Chapter 1", "https://example.invalid/1", number = 1.0)
        val session = SceneGatedSession(publisher)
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
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to chapter), session))
            settle(scene)
            assertTrue(session.secondPageStarted.isCompleted, "Page 2 transfer must be in flight before pausing.")

            val pause = button(scene, "Pause")
            val cancel = button(scene, "Cancel")
            assertTouchTargets(listOf("Pause" to pause, "Cancel" to cancel))
            assertTrue(hasText(scene, "Downloading 1 / 3"))
            capture(scene, "downloads-pause-active-360")

            tap(scene, pause.boundsInRoot.center)
            settle(scene)
            assertEquals(OfflineDownloadStatus.PAUSED, manager.queueState.value.tasks.single().status)
            assertTrue(hasText(scene, "Paused · 1 / 3 pages"), "Paused task must show completed page progress.")
            assertTrue(hasText(scene, "1 paused"), "Queue subtitle must summarize paused tasks.")
            val resume = button(scene, "Resume")
            val pausedCancel = button(scene, "Cancel")
            assertTouchTargets(listOf("Resume" to resume, "Cancel" to pausedCancel))
            assertFalse(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Pause" } == true
            }, "Paused task cards must not show Pause.")
            capture(scene, "downloads-paused-360")

            tap(scene, resume.boundsInRoot.center)
            settle(scene)
            assertEquals(OfflineDownloadStatus.COMPLETED, manager.queueState.value.tasks.single().status)
            assertEquals(1, session.pageRequests.count { it.endsWith("/0.png") })
            assertEquals(1, session.pageRequests.count { it.endsWith("/2.png") })
            assertEquals(setOf("ch-1"), store.downloadedChapterIds(workKey).first())
            assertTrue(store.pausedDownloads().isEmpty())
            capture(scene, "downloads-resumed-360")
        } finally {
            scene.close()
            manager.close()
        }
    }

    private class SceneGatedSession(private val publisher: String) : MediaSourceSession {
        val secondPageStarted = CompletableDeferred<Unit>()
        val pageRequests = mutableListOf<String>()
        private var heldSecondPage = false

        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))

            override suspend fun execute(operation: PluginOperation): PluginResult {
                if (operation.operation != PluginOperationKind.CONTENT) return PluginResult()
                return PluginResult(content = MediaContent(images = listOf(
                    Page(0, "https://cdn.example/0.png"),
                    Page(1, "https://cdn.example/1.png"),
                    Page(2, "https://cdn.example/2.png"),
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

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(controls: List<Pair<String, SemanticsNode>>) {
        controls.forEach { (label, node) ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
        }
        for (i in controls.indices) for (j in i + 1 until controls.size) {
            val a = controls[i].second.boundsInRoot
            val b = controls[j].second.boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "${controls[i].first} and ${controls[j].first} must not overlap: $a / $b",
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
