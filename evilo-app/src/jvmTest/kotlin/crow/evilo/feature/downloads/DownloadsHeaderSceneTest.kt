package crow.evilo.feature.downloads

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadsHeaderSceneTest {
    @Test
    fun sectionHeadersUseCountPillsStorageSubtitleAndResponsiveActionRows() = runTest {
        for ((width, fontScale, dark) in listOf(
            Triple(360, 1f, false),
            Triple(360, 1.6f, false),
            Triple(820, 1f, true),
        )) {
            val fixture = Fixture(this, width, dark, fontScale)
            try {
                fixture.populate()
                settle(fixture.scene)

                val queueTitle = fixture.text("Download queue")
                val savedTitle = fixture.text("Downloaded works")
                assertTrue(queueTitle.config.getOrNull(SemanticsProperties.Heading) != null)
                assertTrue(savedTitle.config.getOrNull(SemanticsProperties.Heading) != null)
                assertTrue(fixture.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "3" } == true
                }, "Queue count pill should show all listed tasks.")
                assertTrue(fixture.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "2" } == true
                }, "Saved count pill should show downloaded works.")
                assertNotNull(fixture.text("2 downloading"), "Queue subtitle should summarize active downloads.")
                assertNotNull(fixture.nodesStartingWith("Storage "), "Saved subtitle should summarize stored bytes.")

                val cancelAll = fixture.button("Cancel all")
                val clearFinished = fixture.button("Clear finished")
                val clearAll = fixture.button("Clear all downloads")
                val actionButtons = listOf(cancelAll, clearFinished, clearAll)
                assertTrue(actionButtons.all { it.boundsInRoot.height >= 47.5f },
                    "Header actions need 48dp touch targets: ${actionButtons.map { it.boundsInRoot }}")
                assertTrue(actionButtons.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width + 1f })
                for (first in actionButtons.indices) for (second in first + 1 until actionButtons.size) {
                    assertFalse(actionButtons[first].rect().overlaps(actionButtons[second].rect()),
                        "Section actions must not overlap.")
                }
                val stacked = width < 560 || fontScale > 1.3f
                if (stacked) {
                    assertTrue(cancelAll.boundsInRoot.top >= queueTitle.boundsInRoot.bottom - 1f,
                        "Queue actions must stack under the title when the row cannot fit.")
                    assertTrue(clearAll.boundsInRoot.top >= savedTitle.boundsInRoot.bottom - 1f,
                        "Saved actions must stack under the title when the row cannot fit.")
                } else {
                    assertTrue(cancelAll.boundsInRoot.top < queueTitle.boundsInRoot.bottom - 1f,
                        "Wide layouts keep queue actions inline with the title.")
                    assertTrue(clearAll.boundsInRoot.top < savedTitle.boundsInRoot.bottom - 1f,
                        "Wide layouts keep saved actions inline with the title.")
                }
                val labels = setOf("Download queue", "Downloaded works", "2 downloading",
                    "Cancel all", "Clear finished", "Clear all downloads", "Read offline")
                val layouts = fixture.textLayouts().filter { layout ->
                    layout.layoutInput.text.text in labels || layout.layoutInput.text.text.startsWith("Storage ")
                }
                assertTrue(layouts.isNotEmpty())
                assertTrue(layouts.none { layout ->
                    layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                        (0 until layout.lineCount).any { line ->
                            layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                        }
                }, "Header and action labels must stay fully readable.")
                if (stacked) {
                    val openOffline = fixture.button("Read offline")
                    assertTrue(openOffline.boundsInRoot.right <= width + 1f)
                    assertTrue(openOffline.boundsInRoot.height >= 39f)
                    assertTrue(fixture.text("Offline Work 0").boundsInRoot.width >= 120f,
                        "Large-text work cards must keep their titles readable instead of squeezing into a column.")
                }
                capture(fixture.scene, "downloads-header-$width-${fontScale}-$dark")
            } finally { fixture.close() }
        }
    }

    @Test
    fun queueHeaderActionsStillClearFinishedAndCancelAll() = runTest {
        val fixture = Fixture(this, 360, false, 1f)
        try {
            fixture.populate()
            settle(fixture.scene)
            assertTrue(fixture.manager.queueState.value.tasks.any { !it.isActive })
            assertEquals(2, fixture.manager.queueState.value.activeCount)

            tap(fixture.scene, fixture.button("Clear finished"))
            settle(fixture.scene)
            assertTrue(fixture.manager.queueState.value.tasks.none { !it.isActive },
                "Clear finished must still remove cancelled or finished tasks.")
            assertEquals(2, fixture.manager.queueState.value.activeCount)
            assertFalse(fixture.hasButton("Clear finished"))

            tap(fixture.scene, fixture.button("Cancel all"))
            settle(fixture.scene)
            assertEquals(0, fixture.manager.queueState.value.activeCount)
            assertFalse(fixture.hasButton("Cancel all"), "Cancel all should disappear after cancelling the queue.")
        } finally { fixture.close() }
    }

    private class Fixture(
        scope: TestScope,
        width: Int,
        dark: Boolean,
        fontScale: Float,
    ) {
        val gate = CompletableDeferred<Unit>()
        val toasts = EviloToastState()
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, scope.backgroundScope)
        private val pub = "e".repeat(64)
        private val taskWorkKey = MediaLibraryWorkKey(
            "src", MediaId("shared.plugin", MediaKind.MANGA, "queued-work"), pub,
        )
        private val session = object : MediaSourceSession {
            override val verifiedPublisherId: String = pub
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("shared.plugin", "Shared", "1.0", 1L,
                    setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    gate.await()
                    return PluginResult()
                }
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
            override fun externalStreamUrl(stream: MediaStream) = stream.url
            override suspend fun close() = Unit
        }
        val scene = ImageComposeScene(width, 1200, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, fontScale)) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = {}, manager = manager)
                    }
                }
            }
        }

        suspend fun populate() {
            repeat(2) { index ->
                val id = MediaId("shared.plugin", MediaKind.MANGA, "saved-$index")
                val key = MediaLibraryWorkKey("src", id, pub)
                val item = MediaItem(id, "Offline Work $index", "https://example.invalid/$index")
                val chapter = MediaChapter(id, "ch-1", "Chapter 1", "https://example.invalid/$index/1")
                store.saveChapter(
                    workKey = key,
                    pluginName = "Shared",
                    item = item,
                    chapter = chapter,
                    chapterIndex = 0,
                    textContent = null,
                    pages = listOf(OfflineChapterPage(0, "https://example.invalid/$index/0.png", ByteArray(1024) { 1 })),
                )
            }
            val queuedId = MediaId("shared.plugin", MediaKind.MANGA, "queued-work")
            val item = MediaItem(queuedId, "Queued Work", "https://example.invalid/queued")
            val chapters = (0..2).map { index ->
                index to MediaChapter(queuedId, "ch-$index", "Chapter ${index + 1}", "https://example.invalid/q/$index")
            }
            manager.enqueue(taskWorkKey, "Shared", item, chapters, session)
            manager.cancel(taskWorkKey, "ch-2")
        }

        fun nodes(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }

        fun text(value: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
        }

        fun nodesStartingWith(prefix: String): SemanticsNode? = nodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith(prefix) } == true
        }

        fun button(label: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(label) } == true
        }

        fun hasButton(label: String): Boolean = nodes().any { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(label) } == true
        }

        fun textLayouts(): List<androidx.compose.ui.text.TextLayoutResult> {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            nodes().forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            return layouts
        }

        suspend fun close() {
            gate.complete(Unit)
            scene.close()
            manager.close()
        }
    }

    private fun SemanticsNode.rect() = Rect(boundsInRoot.left, boundsInRoot.top, boundsInRoot.right, boundsInRoot.bottom)

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
