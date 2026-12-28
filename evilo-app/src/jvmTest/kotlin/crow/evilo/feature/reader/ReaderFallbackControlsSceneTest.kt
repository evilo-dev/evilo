package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.SessionImages
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderFallbackControlsSceneTest {
    @Test
    fun fallbackNovelSliderCommitsRoundedPageAndHidesSingleGroupCaption() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "fallback-slider")
        val item = MediaItem(itemId, "Fallback Novel", "https://provider.example/fallback")
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "Chapter 1", "https://provider.example/1", number = 1.0),
        )
        val state = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 0,
            detailsLoaded = true,
        )
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = object : MediaSourceSession {
            override val verifiedPublisherId: String = "h".repeat(64)
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("novel.plugin", "Novel", "1.0", 1L,
                    setOf(MediaKind.NOVEL), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = ByteArray(0)
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() = Unit
        }
        val sessionImages: SessionImages = images.sessionImages(session)
        val position = mutableIntStateOf(3)
        val requestedPages = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderControls(
                            state = state,
                            position = position,
                            count = 5,
                            images = sessionImages,
                            reverse = false,
                            enabled = true,
                            onPage = { page -> requestedPages += page; position.intValue = page },
                            onChapter = {},
                            showPreview = false,
                            novel = true,
                            attemptFor = { 0 },
                            onReload = {},
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val slider = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reading position" } == true
            }
            assertEquals("Page 4 / 5 · 80%", slider.config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(hasText(scene, "Page 4 / 5 · 80%"))
            assertFalse(hasText(scene, "Chapter 1 / 1"), "A single group must not repeat its chapter position.")
            capture(scene, "reader-fallback-novel-slider-360")

            slider.config.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(1f)
            settle(scene)
            assertEquals(listOf(1), requestedPages, "The rounded slider value must commit through onPage.")
            assertEquals(1, position.intValue)
            val updatedSlider = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reading position" } == true
            }
            assertEquals("Page 2 / 5 · 40%", updatedSlider.config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(hasText(scene, "Page 2 / 5 · 40%"))
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(20) {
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
