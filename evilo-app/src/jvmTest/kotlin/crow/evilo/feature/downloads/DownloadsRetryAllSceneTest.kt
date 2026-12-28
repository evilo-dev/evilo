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
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsRetryAllSceneTest {
    @Test
    fun retryAllActionRequeuesFailedTasksAndLeavesNothingBusy() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val toasts = EviloToastState()
        val publisher = "6".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "retry-all-scene")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Retry Manga", "https://provider.example/retry-all")
        val chapters = (1..2).map { index ->
            MediaChapter(mediaId, "ch-$index", "Chapter $index", "https://provider.example/$index", number = index.toDouble())
        }
        val session = RetryableSession(publisher)
        val scene = ImageComposeScene(360, 720, coroutineContext = backgroundScope.coroutineContext) {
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
            assertEquals(2, manager.enqueue(workKey, "Demo", item, chapters.mapIndexed { index, chapter -> index to chapter }, session))
            settle(scene)
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.FAILED })

            val retryAll = button(scene, "Retry all")
            assertTrue(retryAll.boundsInRoot.height >= 47.5f, "Retry all needs a 48dp touch target: ${retryAll.boundsInRoot}")
            assertTrue(retryAll.boundsInRoot.left >= -0.5f && retryAll.boundsInRoot.right <= 360.5f)
            val chips = listOf("All (2)", "Active (0)", "Paused (0)", "Failed & cancelled (2)", "Completed (0)")
                .map { chip(scene, it) }
            assertDisjoint(listOf(retryAll) + chips, "Retry all and filter chips")
            capture(scene, "downloads-retry-all-360")

            tap(scene, retryAll.boundsInRoot.center)
            settle(scene)
            assertTrue(manager.queueState.value.tasks.all { it.isActive }, "Retry all must move failed tasks back into the queue.")
            assertFalse(hasButton(scene, "Retry all"), "Retry all disappears once every retryable task is queued again.")
            assertNull(toasts.current, "A complete retry must not report an unavailable notice.")
        } finally {
            scene.close()
            manager.close()
        }
    }

    private fun chip(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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

    private fun TestScope.tap(scene: ImageComposeScene, point: androidx.compose.ui.geometry.Offset) {
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, point)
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

    private class RetryableSession(private val publisher: String) : MediaSourceSession {
        private val attempts = mutableMapOf<String, Int>()
        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult {
                val chapter = operation.chapter?.id ?: error("Missing chapter")
                val attempt = (attempts[chapter] ?: 0) + 1
                attempts[chapter] = attempt
                if (attempt == 1) throw IllegalStateException("Network failed")
                kotlinx.coroutines.awaitCancellation()
            }
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }
}
