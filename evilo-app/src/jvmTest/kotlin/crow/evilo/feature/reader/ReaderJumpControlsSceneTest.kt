package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.model.Page
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.ui.EviloTheme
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

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderJumpControlsSceneTest {
    @Test
    fun novelControlsExpose48dpJumpAndDisableItWithoutPages() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "jump-book")
        val item = MediaItem(itemId, "Jump Novel", "https://example.invalid/jump-book")
        val chapters = List(5) { index ->
            MediaChapter(itemId, "ch-${index + 1}", "Chapter ${index + 1}", "https://example.invalid/${index + 1}")
        }
        val state = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 2,
        )
        var count by mutableIntStateOf(12)
        var jumps = 0
        val scene = ImageComposeScene(360, 460, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        NovelReaderControls(
                            state = state,
                            chapterTitle = chapters[2].title,
                            position = remember { mutableIntStateOf(3) },
                            count = count,
                            enabled = true,
                            onPage = {},
                            onChapter = {},
                            onChapters = {},
                            onSettings = {},
                            ttsSupported = true,
                            ttsActive = false,
                            onToggleTts = {},
                            searchAvailable = true,
                            searchActive = false,
                            onSearch = {},
                            onJump = { jumps++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val descriptions = listOf(
                "Previous", "Search in chapter", "Jump to page", "Chapters", "Read aloud", "Appearance", "Next",
            )
            val controls = descriptions.map { it to control(scene, it) }
            controls.forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            assertNoOverlap(controls)
            capture(scene, "reader-jump-novel-controls-360")
            tap(scene, control(scene, "Jump to page").boundsInRoot.center)
            settle(scene)
            assertEquals(1, jumps, "Jump to page must fire once.")
            count = 0
            settle(scene)
            val disabledJump = control(scene, "Jump to page")
            assertNotNull(disabledJump.config.getOrNull(SemanticsProperties.Disabled),
                "Jump must be disabled when the chapter has no pages.")
            tap(scene, disabledJump.boundsInRoot.center)
            settle(scene)
            assertEquals(1, jumps, "A disabled Jump control must not fire.")
            capture(scene, "reader-jump-novel-controls-disabled-360")
        } finally {
            scene.close()
        }
    }

    @Test
    fun mangaControlsExpose48dpJumpAndDisableItWithoutPages() = runTest {
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("This scene must not request images or network.") }) {
                followRedirects = false
            },
            requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val publisher = "b".repeat(64)
        val session = object : MediaSourceSession {
            override val verifiedPublisherId: String = publisher
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                    setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() = Unit
        }
        val sessionImages = images.sessionImages(session)
        val itemId = MediaId("manga.plugin", MediaKind.MANGA, "jump-manga")
        val item = MediaItem(itemId, "Jump Manga", "https://example.invalid/jump-manga")
        val chapter = MediaChapter(itemId, "ch-1", "Chapter 1", "https://example.invalid/jump-manga/1")
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = listOf(chapter),
            chapterIndex = 0,
            content = MediaContent(images = List(12) { index -> Page(index, "https://example.invalid/$index.png") }),
        )
        var count by mutableIntStateOf(12)
        var jumps = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderControls(
                            state = state,
                            position = remember { mutableIntStateOf(4) },
                            count = count,
                            images = sessionImages,
                            reverse = false,
                            enabled = true,
                            onPage = {},
                            onChapter = {},
                            showPreview = false,
                            novel = false,
                            attemptFor = { 0 },
                            onReload = {},
                            onJump = { jumps++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val jump = control(scene, "Jump to page")
            val controls = listOf(
                "Previous" to control(scene, "Previous"),
                "Jump to page" to jump,
                "Next" to control(scene, "Next"),
            )
            controls.forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            assertNoOverlap(controls)
            val slider = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reading position" } == true
            }
            assertNoOverlap(listOf("Jump to page" to jump, "Reading position" to slider))
            capture(scene, "reader-jump-manga-controls-360")
            tap(scene, jump.boundsInRoot.center)
            settle(scene)
            assertEquals(1, jumps, "Jump to page must fire once.")
            count = 0
            settle(scene)
            val disabledJump = control(scene, "Jump to page")
            assertNotNull(disabledJump.config.getOrNull(SemanticsProperties.Disabled),
                "Jump must be disabled when the chapter has no pages.")
            tap(scene, disabledJump.boundsInRoot.center)
            settle(scene)
            assertEquals(1, jumps, "A disabled Jump control must not fire.")
            capture(scene, "reader-jump-manga-controls-disabled-360")
        } finally {
            scene.close()
            images.close()
            transport.close()
        }
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun assertNoOverlap(controls: List<Pair<String, SemanticsNode>>) {
        for (first in controls.indices) for (second in first + 1 until controls.size) {
            val a = controls[first].second.boundsInRoot
            val b = controls[second].second.boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "${controls[first].first} and ${controls[second].first} must not overlap: $a / $b",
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
