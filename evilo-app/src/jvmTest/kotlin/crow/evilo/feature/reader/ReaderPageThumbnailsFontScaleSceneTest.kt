package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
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
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderPageThumbnailsFontScaleSceneTest {
    @Test
    fun thumbnailStripAdaptsToFontScaleWithoutClippingLabels() = runTest {
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("This scene must not request images or network.") }) {
                followRedirects = false
            },
            requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = object : MediaSourceSession {
            override val verifiedPublisherId: String = "a".repeat(64)
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor(
                    "demo.plugin", "Demo", "1.0", 1L,
                    setOf(MediaKind.MANGA), listOf("en"),
                )
                override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) =
                SourceRequest(url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
            override fun externalStreamUrl(stream: MediaStream) = stream.url
            override suspend fun close() = Unit
        }
        val sessionImages = images.sessionImages(session)
        try {
            for ((fontScale, expectedCellHeight, labelBarHeight) in listOf(
                Triple(1.0f, 96f, 32f),
                Triple(1.6f, 97.6f, 33.6f),
                Triple(2.0f, 104f, 40f),
            )) {
                val state = MediaBrowserState(
                    kind = MediaKind.MANGA,
                    readerTextBlocks = listOf(
                        ReaderTextBlock(0, 1),
                        ReaderTextBlock(1, 2),
                        ReaderTextBlock(2, 3),
                    ),
                )
                val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        EviloTheme(darkTheme = false) {
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                Column(Modifier.fillMaxSize().padding(16.dp)) {
                                    ReaderPageThumbnails(
                                        state = state,
                                        currentUnit = 1,
                                        count = 3,
                                        images = sessionImages,
                                        reverse = false,
                                        enabled = true,
                                        onPage = {},
                                    )
                                }
                            }
                        }
                    }
                }
                try {
                    settle(scene)
                    val cells = nodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                    assertEquals(3, cells.size)
                    for (cell in cells) {
                        assertTrue(kotlin.math.abs(cell.boundsInRoot.height - expectedCellHeight) < 0.75f,
                            "fontScale=$fontScale cell height ${cell.boundsInRoot.height} expected $expectedCellHeight")
                        assertTrue(kotlin.math.abs(cell.boundsInRoot.width - 64f) < 0.75f)
                        val layouts = mutableListOf<TextLayoutResult>()
                        cell.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                        val label = layouts.firstOrNull { it.layoutInput.text.text in setOf("1", "2", "3") }
                            ?: error("Each thumbnail cell must expose its page label layout.")
                        assertTrue(!label.multiParagraph.didExceedMaxLines && label.lineCount == 1)
                        assertTrue(!label.isLineEllipsized(0))
                        assertTrue(label.size.height + 5f <= labelBarHeight,
                            "fontScale=$fontScale label height ${label.size.height} must fit $labelBarHeight bar with bottom/vertical padding.")
                    }
                    capture(scene, "reader-thumbnails-360-$fontScale")
                } finally {
                    scene.close()
                }
            }
        } finally {
            images.close()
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
