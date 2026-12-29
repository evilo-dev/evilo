package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import coil3.PlatformContext
import crow.evilo.app.EviloImages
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
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaCatalogCardTitleLayoutSceneTest {
    @Test
    fun overlayKeepsTitleAndHidesAuthorsBelowKeepsAuthors() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-1"),
            "Overlay Work",
            "https://example.invalid/cover.png",
            authors = listOf("Hana Sato"),
        )
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo"))
        try {
            val overlayScene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaCatalogCard(
                                item = item,
                                images = sessionImages,
                                transitions = this,
                                shareCovers = false,
                                listLayout = false,
                                onItem = {},
                                onTitle = {},
                                onAuthors = {},
                                onPluginDetails = null,
                                cardTitleLayout = CatalogCardTitleLayout.OVERLAY,
                            )
                        }
                    }
                }
            }
            try {
                settle(overlayScene)
                capture(overlayScene, "catalog-card-title-overlay-360")
                assertTrue(overlayScene.semantics().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Overlay Work" } == true
                })
                assertFalse(overlayScene.semantics().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Hana Sato" } == true
                }, "Overlay mode must hide authors below the cover.")
                val pixels = pixels(overlayScene)
                for (x in listOf(1, 358)) {
                    assertTrue(pixels[x, 418] == pixels[x, 1],
                        "The title gradient must not paint over either lower corner: x=$x")
                }
                val cover = pixels[340, 200]
                val scrim = pixels[340, 410]
                assertTrue(scrim.green < cover.green - 0.3f,
                    "The overlay title scrim must darken the card bottom: cover=$cover, scrim=$scrim")
            } finally {
                overlayScene.close()
            }

            val belowScene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaCatalogCard(
                                item = item,
                                images = sessionImages,
                                transitions = this,
                                shareCovers = false,
                                listLayout = false,
                                onItem = {},
                                onTitle = {},
                                onAuthors = {},
                                onPluginDetails = null,
                                cardTitleLayout = CatalogCardTitleLayout.BELOW,
                            )
                        }
                    }
                }
            }
            try {
                settle(belowScene)
                capture(belowScene, "catalog-card-title-below-360")
                assertTrue(belowScene.semantics().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Overlay Work" } == true
                })
                assertTrue(belowScene.semantics().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Hana Sato" } == true
                }, "Below mode must keep authors visible.")
                val pixels = pixels(belowScene)
                assertTrue(pixels[340, 410].green >= pixels[340, 200].green - 0.02f,
                    "The below-cover layout must not paint the on-cover title scrim.")
            } finally {
                belowScene.close()
            }
        } finally {
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun darkThemeOverlayKeepsScrimContrastAndHidesAuthors() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-dark-overlay"),
            "Dark Overlay Work",
            "https://example.invalid/cover.png",
            authors = listOf("Hana Sato"),
        )
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo"))
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SharedTransitionLayout {
                        MediaCatalogCard(
                            item = item,
                            images = sessionImages,
                            transitions = this,
                            shareCovers = false,
                            listLayout = false,
                            onItem = {},
                            onTitle = {},
                            onAuthors = {},
                            onPluginDetails = null,
                            cardTitleLayout = CatalogCardTitleLayout.OVERLAY,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(scene.hasText("Dark Overlay Work"))
            assertFalse(scene.hasText("Hana Sato"))
            val pixels = pixels(scene)
            val cover = pixels[340, 200]
            val scrim = pixels[340, 410]
            assertTrue(scrim.green < cover.green - 0.1f,
                "Dark theme overlay scrim must still darken the bottom: cover=$cover, scrim=$scrim")
            assertTrue(scrim.green < cover.green,
                "Dark theme overlay title backdrop must stay darker than the cover.")
            capture(scene, "catalog-card-title-overlay-dark-360")
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun listLayoutFollowsTitleLayoutForAuthorVisibility() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-list-1"),
            "List Overlay Work",
            "https://example.invalid/cover.png",
            authors = listOf("Hana Sato"),
        )
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo"))
        try {
            for ((layout, authorVisible) in listOf(
                CatalogCardTitleLayout.OVERLAY to false,
                CatalogCardTitleLayout.BELOW to true,
            )) {
                val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SharedTransitionLayout {
                                MediaCatalogCard(
                                    item = item,
                                    images = sessionImages,
                                    transitions = this,
                                    shareCovers = false,
                                    listLayout = true,
                                    onItem = {},
                                    onTitle = {},
                                    onAuthors = {},
                                    onPluginDetails = null,
                                    cardTitleLayout = layout,
                                )
                            }
                        }
                    }
                }
                try {
                    settle(scene)
                    val nodes = scene.semantics()
                    assertTrue(nodes.any { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "List Overlay Work" } == true
                    }, "List layout must keep the title in ${layout.name}.")
                    val hasAuthor = nodes.any { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Hana Sato" } == true
                    }
                    assertEquals(authorVisible, hasAuthor,
                        "List layout author pills must follow ${layout.name}.")
                    capture(scene, "catalog-card-title-list-${layout.name.lowercase()}-360")
                } finally {
                    scene.close()
                }
            }
        } finally {
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun sameCardTogglesOverlayAndBelowWithoutStaleScrimOrAuthors() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-toggle-1"),
            "Toggle Work",
            "https://example.invalid/cover.png",
            authors = listOf("Hana Sato"),
        )
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo"))
        val layout = mutableStateOf(CatalogCardTitleLayout.OVERLAY)
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SharedTransitionLayout {
                        MediaCatalogCard(
                            item = item,
                            images = sessionImages,
                            transitions = this,
                            shareCovers = false,
                            listLayout = false,
                            onItem = {},
                            onTitle = {},
                            onAuthors = {},
                            onPluginDetails = null,
                            cardTitleLayout = layout.value,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(scene.hasText("Toggle Work"))
            assertFalse(scene.hasText("Hana Sato"), "Overlay must start with authors hidden.")
            assertTrue(hasTitleScrim(scene), "Overlay must paint the bottom title scrim.")

            layout.value = CatalogCardTitleLayout.BELOW
            settle(scene)
            assertTrue(scene.hasText("Toggle Work"))
            assertTrue(scene.hasText("Hana Sato"), "Switching to BELOW must reveal authors on the same card.")
            assertFalse(hasTitleScrim(scene), "Switching to BELOW must clear the scrim.")

            layout.value = CatalogCardTitleLayout.OVERLAY
            settle(scene)
            assertTrue(scene.hasText("Toggle Work"))
            assertFalse(scene.hasText("Hana Sato"), "Switching back to OVERLAY must hide authors again.")
            assertTrue(hasTitleScrim(scene), "Switching back to OVERLAY must restore the scrim.")
            capture(scene, "catalog-card-title-toggle-back-overlay-360")
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun ImageComposeScene.hasText(text: String): Boolean = semantics().any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun TestScope.hasTitleScrim(scene: ImageComposeScene): Boolean {
        val pixels = pixels(scene)
        return pixels[340, 410].green < pixels[340, 200].green - 0.3f
    }

    private fun ImageComposeScene.semantics(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(12) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.pixels(scene: ImageComposeScene): androidx.compose.ui.graphics.PixelMap =
        scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }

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
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }
}
