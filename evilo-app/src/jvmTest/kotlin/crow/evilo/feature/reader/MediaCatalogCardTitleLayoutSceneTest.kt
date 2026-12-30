package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.ImageLoadPhase
import crow.evilo.app.SessionImages
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaCatalogCardTitleLayoutSceneTest {
    @Test
    fun overlayKeepsTitleAndHidesAuthorsBelowKeepsAuthors() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-1"),
            "Overlay Work",
            "https://example.invalid/work",
            coverUrl = COVER_URL,
            authors = listOf("Hana Sato"),
        )
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val release = CompletableDeferred<Unit>()
        val sessionImages = images.sessionImages(FakeSession("demo") { release.await(); coverPng })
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
                assertFalse(overlayScene.hasText(item.title), "A pending cover must not paint the caption.")
                assertFalse(hasTitleScrim(overlayScene), "The placeholder must not have a bottom scrim.")
                release.complete(Unit)
                awaitCover(overlayScene, sessionImages)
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
    fun missingAndFailedCoversKeepPlainTitlesAndRetryWithoutPaintingAScrim() = runTest {
        val item = mutableStateOf(MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "work-missing"),
            "No artwork yet", "https://example.invalid/work"))
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo") { error("Temporary image failure") })
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                SharedTransitionLayout {
                    MediaCatalogCard(item.value, sessionImages, this, shareCovers = false, listLayout = false,
                        onItem = {}, onTitle = {}, onAuthors = {}, onPluginDetails = null)
                }
            }
        }
        try {
            settle(scene)
            assertTrue(scene.hasText(item.value.title))
            assertFalse(hasTitleScrim(scene))
            item.value = item.value.copy(coverUrl = COVER_URL)
            awaitCover(scene, sessionImages, ImageLoadPhase.FAILED)
            assertTrue(scene.hasText(item.value.title))
            assertFalse(hasTitleScrim(scene))
            for (label in listOf("Retry image for No artwork yet", "Details")) {
                val action = scene.semantics().single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                        it.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertTrue(action.boundsInRoot.height >= 47.5f, label)
            }
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun failedPinnedArtworkLeavesBothToolbarTargetsFreeOnShortScreens() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "landscape"),
            "Valley", "https://example.invalid/work", coverUrl = COVER_URL)
        val state = MediaBrowserState(kind = MediaKind.MANGA, page = MediaBrowserPage.DETAILS,
            selectedItem = item, detailsLoaded = true,
            chapters = listOf(MediaChapter(item.id, "first", "Trail", "https://example.invalid/first")))
        val library = MemoryMediaLibraryStore()
        val toasts = EviloToastState()
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo") { error("Temporary image failure") })
        val scene = ImageComposeScene(640, 240, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f), LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    SharedTransitionLayout(Modifier.fillMaxSize()) {
                        MediaDetails(state = state, images = sessionImages, onChapter = {}, pagePadding = 16.dp,
                            onPluginDetails = null, onRetry = {}, coverTransitions = this, shareCovers = false,
                            configuration = PluginConfiguration(), onAccess = {}, onAccessInteraction = { _, _ -> },
                            onInteraction = {}, onResume = {}, library = library, work = null, sourceName = "Demo source",
                            scrollMode = DetailScrollMode.PIN_TAGS)
                    }
                }
            }
        }
        try {
            awaitCover(scene, sessionImages, ImageLoadPhase.FAILED)
            assertTrue(scene.hasText(item.title))
            val nodes = scene.semantics()
            fun bounds(label: String) = nodes.single {
                it.config.getOrNull(SemanticsActions.OnClick) != null &&
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
            }.boundsInRoot
            val back = bounds("Back")
            val retry = bounds("Retry image for Valley")
            val details = bounds("Details")
            val settings = bounds("Work details display")
            for (target in listOf(back, retry, details, settings)) {
                assertTrue(target.height >= 47.5f && target.width >= 47.5f, "Clipped action: $target")
            }
            assertTrue(back.right <= retry.left && retry.right <= details.left && details.right <= settings.left,
                "A header too short to stack actions must place them between the toolbar buttons.")
        } finally {
            scene.close()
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
            "https://example.invalid/work",
            coverUrl = COVER_URL,
            authors = listOf("Hana Sato"),
        )
        val transport = offlineTransport()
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
            awaitCover(scene, sessionImages)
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
            "https://example.invalid/work",
            coverUrl = COVER_URL,
            authors = listOf("Hana Sato"),
        )
        val transport = offlineTransport()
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
            "https://example.invalid/work",
            coverUrl = COVER_URL,
            authors = listOf("Hana Sato"),
        )
        val transport = offlineTransport()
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
            awaitCover(scene, sessionImages)
            assertTrue(scene.hasText("Toggle Work"))
            assertFalse(scene.hasText("Hana Sato"), "Overlay must start with authors hidden.")
            assertTrue(hasTitleScrim(scene), "Overlay must paint the bottom title scrim.")

            layout.value = CatalogCardTitleLayout.BELOW
            settle(scene)
            assertTrue(scene.hasText("Toggle Work"))
            assertTrue(scene.hasText("Hana Sato"), "Switching to BELOW must reveal authors on the same card.")
            assertFalse(hasTitleScrim(scene), "Switching to BELOW must clear the scrim.")

            layout.value = CatalogCardTitleLayout.OVERLAY
            // This size and identity were decoded above. The first painted caption must
            // already have its final contrast, rather than starting a second 220ms fade.
            for (frame in 0 until 20) {
                settle(scene, frames = 1)
                if (scene.hasText(item.title)) break
            }
            assertTrue(scene.hasText(item.title) && hasTitleScrim(scene), "Cached artwork must not replay its arrival.")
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

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 16) {
        repeat(frames) {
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

    private companion object {
        const val COVER_URL = "https://example.invalid/cover.png"
        // A flat, opaque 4:5 cover makes the contrast assertions independent of a remote file.
        val coverPng by lazy {
            val info = ImageInfo(32, 40, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            val bgra = byteArrayOf(112, 177.toByte(), 48, -1)
            Image.makeRaster(info, ByteArray(32 * 40 * 4) { bgra[it % 4] }, 32 * 4).use { image ->
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
            }
        }
    }

    private fun offlineTransport() = BoundedHttpTransport(HttpClient(MockEngine {
        error("Artwork is supplied by the test session, never over HTTP.")
    }) { followRedirects = false }, requestTimeoutMillis = 0)

    // The production decoder runs on Dispatchers.Default, outside the virtual frame clock.
    private suspend fun TestScope.awaitCover(scene: ImageComposeScene, images: SessionImages,
        expected: ImageLoadPhase = ImageLoadPhase.READY) {
        settle(scene)
        val request = checkNotNull(images.request(COVER_URL, emptyMap()))
        val state = checkNotNull(images.loadState(request)).first {
            it.phase == ImageLoadPhase.READY || it.phase == ImageLoadPhase.FAILED
        }
        assertEquals(expected, state.phase, "Unexpected image result: ${state.failure}")
        settle(scene)
    }

    private class FakeSession(private val pub: String, private val read: suspend () -> ByteArray = { coverPng }) : MediaSourceSession {
        override val verifiedPublisherId: String = pub
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = read()
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }
}
