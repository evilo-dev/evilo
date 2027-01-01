package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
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
import crow.evilo.app.ImageExportAction
import crow.evilo.app.ImageExportCapabilities
import crow.evilo.app.ImageExportResult
import crow.evilo.app.ImageExportService
import crow.evilo.app.ImageLoadPhase
import crow.evilo.app.OriginalImage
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
                assertTrue(overlayScene.hasText(item.title), "The default title must not wait for the image.")
                assertTrue(hasTitleScrim(overlayScene), "The title must stay legible while its cover is pending.")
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
    fun measuredCoverDownloadLeavesTheImmediateTitleReadableInThreeColumns() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "small"), "Journey to a distant world",
            "https://example.invalid/work", coverUrl = COVER_URL)
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val release = CompletableDeferred<Unit>()
        val session = images.sessionImages(object : MediaSourceSession by FakeSession("demo") {
            override suspend fun imageBytes(url: String, headers: Map<String, String>,
                onProgress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray {
                onProgress(crow.evilo.network.ktor.HttpTransferProgress(512, 1024))
                release.await()
                return coverPng
            }
        })
        val width = mutableStateOf(100.dp)
        val scene = ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    SharedTransitionLayout {
                        MediaCatalogCard(item, session, this, shareCovers = false, listLayout = false,
                            onItem = {}, onTitle = {}, onAuthors = {}, onPluginDetails = null, modifier = Modifier.width(width.value))
                    }
                }
            }
        }
        fun progress() = scene.semantics().filter { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
        try {
            settle(scene)
            val request = checkNotNull(session.request(COVER_URL, emptyMap()))
            checkNotNull(session.loadState(request)).first { it.progress.receivedBytes == 512L }
            settle(scene)
            assertTrue(scene.hasText(item.title))
            assertTrue(progress().isEmpty(), "The transfer ring would overlap the two-line title on a narrow cover.")
            width.value = 240.dp
            settle(scene)
            assertTrue(scene.hasText(item.title))
            assertEquals(.5f, progress().single().config[SemanticsProperties.ProgressBarRangeInfo].current, .01f)
        } finally {
            release.complete(Unit); scene.close(); session.close(); images.close(); transport.close()
        }
    }

    @Test
    fun synchronizedTitlesWaitForSuccessAndAnimeUsesPortraitCards() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.ANIME, "anime"), "Summer stars",
            "https://example.invalid/work", coverUrl = COVER_URL)
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val release = CompletableDeferred<Unit>()
        val session = images.sessionImages(FakeSession("demo") { release.await(); coverPng })
        val layout = mutableStateOf(CatalogCardTitleLayout.OVERLAY)
        val scene = ImageComposeScene(240, 480, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = true) {
                SharedTransitionLayout {
                    MediaCatalogCard(item, session, this, shareCovers = false, listLayout = false,
                        onItem = {}, onTitle = {}, onAuthors = {}, onPluginDetails = null,
                        cardTitleLayout = layout.value, titleWithCover = true, coverPlaceholder = CatalogCoverArt(CatalogCoverPlaceholder.ORBIT))
                }
            }
        }
        try {
            settle(scene)
            assertFalse(scene.hasText(item.title))
            val card = scene.semantics().first { it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertEquals(300f, card.boundsInRoot.height, 1f, "Anime and manga covers must both be 4:5.")
            layout.value = CatalogCardTitleLayout.BELOW
            settle(scene)
            assertFalse(scene.hasText(item.title))
            release.complete(Unit)
            awaitCover(scene, session)
            assertTrue(scene.hasText(item.title))
        } finally {
            release.complete(Unit); scene.close(); session.close(); images.close(); transport.close()
        }
    }

    @Test
    fun synchronizedBelowCaptionDoesNotFadeAgainOnAMemoryHit() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "cached"), "Northern Lights",
            "https://example.invalid/work", coverUrl = COVER_URL)
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        var downloads = 0
        val session = images.sessionImages(FakeSession("demo") { downloads++; coverPng })
        val mount = mutableStateOf(0)
        val scene = ImageComposeScene(240, 400, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = true) {
                SharedTransitionLayout {
                    androidx.compose.runtime.key(mount.value) {
                        MediaCatalogCard(item, session, this, shareCovers = false, listLayout = false,
                            onItem = {}, onTitle = {}, onAuthors = {}, onPluginDetails = null,
                            cardTitleLayout = CatalogCardTitleLayout.BELOW, titleWithCover = true)
                    }
                }
            }
        }
        // The title is the only painted content below the 240 x 300 cover.
        fun titleInk(): Float {
            val frame = pixels(scene)
            return (304 until 344).maxOf { y -> (0 until 240).maxOf { x -> frame[x, y].alpha } }
        }
        try {
            awaitCover(scene, session)
            val opaque = titleInk()
            assertTrue(opaque > .9f)
            mount.value++
            for (frame in 0 until 20) {
                settle(scene, 1)
                if (scene.hasText(item.title)) break
            }
            assertTrue(scene.hasText(item.title))
            assertEquals(1, downloads, "The second mount should use the memory cache")
            assertEquals(opaque, titleInk(), .02f, "A cached cover must not leave its title fading behind it")
        } finally {
            scene.close(); session.close(); images.close(); transport.close()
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
            assertFalse(scene.semantics().any { it.config.getOrNull(SemanticsActions.OnLongClick) != null })
            val title = scene.semantics().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.value.title } == true }
            scene.sendPointerEvent(PointerEventType.Press, title.boundsInRoot.center)
            advanceTimeBy(710); settle(scene)
            assertTrue(scene.hasText("Copy"))
            scene.sendPointerEvent(PointerEventType.Release, title.boundsInRoot.center); settle(scene)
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
    fun illustratedPlaceholdersMoveOnlyWhenAllowedAndSolidUsesTheExactColor() = runTest {
        val art = mutableStateOf(CatalogCoverArt(CatalogCoverPlaceholder.PEAKS))
        val loading = mutableStateOf(true)
        val reduced = mutableStateOf(false)
        val scene = ImageComposeScene(96, 120, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false, appearance = crow.evilo.appearance.AppearanceSettings(
                motionPace = if (reduced.value) crow.evilo.appearance.MotionPace.OFF else crow.evilo.appearance.MotionPace.STANDARD)) {
                crow.evilo.ui.EviloCoverPlaceholder(art.value, Modifier.fillMaxSize(), loading.value)
            }
        }
        fun sample(): List<androidx.compose.ui.graphics.Color> {
            settle(scene, 5)
            val frame = pixels(scene)
            return (0 until 120 step 2).flatMap { y -> (0 until 96 step 2).map { x -> frame[x, y] } }
        }
        try {
            for (style in listOf(CatalogCoverPlaceholder.PEAKS, CatalogCoverPlaceholder.ORBIT)) {
                art.value = CatalogCoverArt(style); loading.value = true; reduced.value = false
                assertTrue(sample() != sample(), "$style must animate while loading")
                art.value = art.value.copy(animated = false)
                assertTrue(sample() == sample(), "$style must honor the local switch")
                art.value = art.value.copy(animated = true); reduced.value = true
                assertTrue(sample() == sample(), "$style must honor reduced motion")
                reduced.value = false; loading.value = false
                assertTrue(sample() == sample(), "Missing artwork must not animate forever")
            }
            art.value = CatalogCoverArt(CatalogCoverPlaceholder.PLAIN, colorRgb = 0x2162A0)
            assertTrue(sample().all { it == androidx.compose.ui.graphics.Color(0xFF2162A0) })
        } finally { scene.close() }
    }

    @Test
    fun longPressRoutesTitleAndArtworkSeparatelyAcrossCatalogLayouts() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "hold"), "Moonlit valley", "https://example.invalid/work",
            coverUrl = COVER_URL, authors = listOf("Writer"))
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("demo"))
        var opens = 0
        val list = mutableStateOf(false)
        val layout = mutableStateOf(CatalogCardTitleLayout.OVERLAY)
        val active = mutableStateOf(true)
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(crow.evilo.ui.LocalEviloPageActive provides active.value, LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    crow.evilo.ui.EviloFullscreenOverlayHost {
                        SharedTransitionLayout {
                            MediaCatalogCard(item, sessionImages, this, false, list.value,
                                onItem = { opens++ }, onTitle = {}, onAuthors = {}, onPluginDetails = null,
                                cardTitleLayout = layout.value)
                        }
                    }
                }
            }
        }
        fun touch(point: Offset, hold: Boolean, title: Boolean = false) {
            scene.sendPointerEvent(PointerEventType.Press, point)
            advanceTimeBy(if (hold) 710 else 20)
            if (hold) settle(scene)
            if (title && hold) assertTrue(scene.hasText("Copy"), "A title hold should reveal the Copy action")
            scene.sendPointerEvent(PointerEventType.Release, point)
            settle(scene, 32)
            if (title && hold) {
                assertTrue(scene.hasText("Copy"))
                scene.sendPointerEvent(PointerEventType.Press, Offset(350f, 630f))
                scene.sendPointerEvent(PointerEventType.Release, Offset(350f, 630f))
                settle(scene, 32)
                assertFalse(scene.hasText("Copy"))
            }
        }
        try {
            awaitCover(scene, sessionImages)
            val modes = listOf(false, true).flatMap { vertical -> CatalogCardTitleLayout.entries.map { vertical to it } }
            for ((index, configuration) in modes.withIndex()) {
                val (vertical, mode) = configuration
                list.value = vertical; layout.value = mode; settle(scene)
                val title = scene.semantics().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true }
                val point = title.boundsInRoot.center
                touch(point, hold = false)
                assertEquals(index + 1, opens)
                touch(point, hold = true, title = true)
                if (!vertical && mode == CatalogCardTitleLayout.BELOW) {
                    val author = scene.semantics().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Writer" } == true }
                    val authorPoint = author.boundsInRoot.center
                    scene.sendPointerEvent(PointerEventType.Press, authorPoint)
                    advanceTimeBy(700); settle(scene)
                    assertTrue(scene.hasText("Copy"))
                    assertFalse(scene.hasText("Preview cover"))
                    scene.sendPointerEvent(PointerEventType.Release, authorPoint); settle(scene)
                    scene.sendPointerEvent(PointerEventType.Press, Offset(350f, 630f))
                    scene.sendPointerEvent(PointerEventType.Release, Offset(350f, 630f)); settle(scene)
                }
                assertFalse(scene.hasText("Preview cover"))
                assertEquals(index + 1, opens)
                touch(Offset(43f, 44f), hold = true)
                assertTrue(scene.hasText("Preview cover"), "Expected cover actions for $mode / list=${list.value}")
                assertFalse(scene.hasText("Set as wallpaper"), "Desktop must not misroute wallpaper to the save dialog")
                assertEquals(index + 1, opens)
                if (index == 0) {
                    val view = scene.semantics().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Preview cover" } == true &&
                        n.config.getOrNull(SemanticsActions.OnClick) != null }
                    view.config[SemanticsActions.OnClick].action!!.invoke(); settle(scene, 48)
                    val back = scene.semantics().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Back") == true &&
                        it.config.getOrNull(SemanticsActions.OnClick) != null }
                    back.config[SemanticsActions.OnClick].action!!.invoke(); settle(scene, 36)
                }
                active.value = false; settle(scene); active.value = true; settle(scene)
                assertFalse(scene.hasText("Preview cover"))
            }
        } finally { scene.close(); sessionImages.close(); images.close(); transport.close() }
    }

    @Test
    fun detailStripCentersOnlyTheFieldsProvidedByTheSource() = runTest {
        val date = MediaDetailMetadata(MediaDetailField.UPDATED, "2026-12-31")
        val loaded = mutableStateOf(false)
        val fields = mutableStateOf(listOf(date))
        val scene = ImageComposeScene(360, 440, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    MediaDetailFacts(fields.value, MediaKind.MANGA, if (loaded.value) "8 / 16" else null, null)
                }
            }
        }
        fun cell(label: String) = scene.semantics().single { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }.boundsInRoot
        try {
            settle(scene)
            assertEquals(180f, cell("2026-12-31").center.x, 1f)
            assertFalse(scene.hasText("Popularity"))
            assertFalse(scene.hasText("Latest chapter"))
            loaded.value = true; settle(scene)
            val left = cell("2026-12-31"); val right = cell("8 / 16")
            assertEquals(92f, left.center.x, 1f)
            assertEquals(268f, right.center.x, 1f)
            assertEquals(left.width, right.width, 1f)
            assertEquals(left.top, right.top, 1f)
            fields.value = listOf(date, MediaDetailMetadata(null, "Print", "Edition"),
                MediaDetailMetadata(null, "First published in 1991", "Note"))
            settle(scene)
            assertEquals(180f, cell("8 / 16").center.x, 1f)
            assertEquals(cell("Edition"), cell("Print"))
            assertTrue(scene.hasText("Note: First published in 1991"))
            assertFalse(scene.hasText("Edition: Print"))
        } finally { scene.close() }
    }

    @Test
    fun coverSheetShowsOnlyAvailableActionsAndDoesNotFetchOnEntry() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "menu"), "Star tides: beyond the moon",
            "https://example.invalid/work", coverUrl = COVER_URL)
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        var downloads = 0
        val session = images.sessionImages(FakeSession("demo") { downloads++; coverPng })
        var dismissed = 0
        val service = object : ImageExportService {
            override val capabilities = ImageExportCapabilities(true, true, wallpaper = true)
            override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult =
                error("Showing the menu must never invoke a platform action")
            override fun close() = Unit
        }
        val scene = ImageComposeScene(360, 620, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CatalogCoverActions(item, session, onDismiss = { dismissed++ }, onPreview = {}, service = service)
            }
        }
        try {
            settle(scene, 40)
            for (text in listOf("Preview cover", "Save cover", "Share cover", "Set as wallpaper")) {
                val button = scene.semantics().single { n -> n.config.getOrNull(SemanticsActions.OnClick) != null &&
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
                assertTrue(button.boundsInRoot.height >= 47.5f && button.boundsInRoot.right <= 360.5f, text)
            }
            capture(scene, "catalog-cover-actions-360")
            session.close(); settle(scene)
            assertEquals(1, dismissed)
            assertEquals(0, downloads)
        } finally { scene.close(); session.close(); images.close(); transport.close() }
    }

    @Test
    fun exportRequiresAVerifiedOriginalAndAFreshAuthorizedTapForEachPlatformAction() = runTest {
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val release = CompletableDeferred<Unit>()
        var downloads = 0
        val source = FakeSession("demo") { downloads++; release.await(); coverPng }
        val session = images.sessionImages(source)
        val request = checkNotNull(session.request(COVER_URL, emptyMap()))
        val actions = mutableListOf<ImageExportAction>()
        val exporter = object : ImageExportService {
            override val capabilities = ImageExportCapabilities(true, true, wallpaper = true)
            override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult {
                assertTrue(image.bytes.contentEquals(coverPng))
                assertEquals("evilo-cover.png", filename)
                actions += action
                return if (action == ImageExportAction.SAVE) ImageExportResult.COMPLETED else ImageExportResult.PRESENTED
            }
            override fun close() = Unit
        }
        val state = CoverExport(session, request, exporter, backgroundScope)
        try {
            assertEquals(0, downloads)
            val preparation = checkNotNull(state.perform(ImageExportAction.WALLPAPER))
            assertTrue(state.pending)
            assertEquals(null, state.perform(ImageExportAction.SAVE), "Do not queue a tap during preparation")
            release.complete(Unit); preparation.join()
            assertTrue(state.prepared)
            assertTrue(actions.isEmpty(), "Preparation is not consent to hand off the image")
            for (action in ImageExportAction.entries) {
                checkNotNull(state.perform(action)).join()
                assertEquals(if (action == ImageExportAction.SAVE) ImageExportResult.COMPLETED else ImageExportResult.PRESENTED,
                    state.result)
            }
            assertEquals(1, downloads)
            source.permitted = false
            checkNotNull(state.perform(ImageExportAction.SHARE)).join()
            assertEquals(ImageExportResult.FAILED, state.result)
            assertFalse(state.prepared)
            assertEquals(ImageExportAction.entries.toList(), actions)
            source.permitted = true
            session.close()
            assertEquals(null, state.perform(ImageExportAction.WALLPAPER))
        } finally { state.close(); session.close(); images.close(); transport.close() }
    }

    @Test
    fun dismissingTheCoverSheetReleasesTheTransferAndIgnoresLateTaps() = runTest {
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val started = CompletableDeferred<Unit>(); val cancelled = CompletableDeferred<Unit>()
        val session = images.sessionImages(FakeSession("demo") {
            try { started.complete(Unit); kotlinx.coroutines.awaitCancellation() } finally { cancelled.complete(Unit) }
        })
        val service = object : ImageExportService {
            override val capabilities = ImageExportCapabilities(true, false)
            override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult =
                error("A cancelled preparation cannot open a destination")
            override fun close() = Unit
        }
        val state = CoverExport(session, session.request(COVER_URL, emptyMap()), service, backgroundScope)
        try {
            assertEquals(null, state.perform(ImageExportAction.WALLPAPER))
            assertEquals(null, state.perform(ImageExportAction.SHARE))
            val pending = checkNotNull(state.perform(ImageExportAction.SAVE))
            started.await()
            state.close(); pending.join(); cancelled.await()
            assertFalse(state.prepared); assertFalse(state.pending)
            assertEquals(null, state.perform(ImageExportAction.SAVE))
        } finally { state.close(); session.close(); images.close(); transport.close() }
    }

    @Test
    fun wideLabelsCanWrapWithoutDisplacingAnotherValue() = runTest {
        val fields = listOf(MediaDetailMetadata(MediaDetailField.UPDATED, "2026-12-31"),
            MediaDetailMetadata(MediaDetailField.POPULARITY, "3241588"))
        val scene = ImageComposeScene(328, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) {
                androidx.compose.foundation.layout.Column {
                    MediaDetailFacts(fields, MediaKind.MANGA, "1 / 10", null)
                }
            }
        }
        try {
            settle(scene)
            val cells = listOf("2026-12-31", "3,241,588", "1 / 10").map { value ->
                scene.semantics().single { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == value } == true }.boundsInRoot
            }
            assertTrue(cells.zipWithNext().all { (a, b) -> a.right < b.left && a.bottom == b.bottom }, cells.toString())
            assertTrue(scene.hasText("Chapters read"))
        } finally { scene.close() }
    }

    @Test
    fun aliasesUseOneCompactEntryWithTheWholeSetAvailableOnDemand() = runTest {
        val aliases = List(24) { MediaDetailMetadata(MediaDetailField.ALIAS, "Name ${it + 1}") }
        val scene = ImageComposeScene(320, 480, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    MediaDetailFacts(aliases, MediaKind.MANGA, null, null)
                    androidx.compose.material3.Text("Following tags")
                }
            }
        }
        try {
            settle(scene)
            val after = scene.semantics().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Following tags" } == true }
            assertTrue(after.boundsInRoot.top <= 80f, "Aliases must not consume an entire viewport: ${after.boundsInRoot}")
            val all = scene.semantics().single { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show all names" }
            assertTrue(all.boundsInRoot.height >= 47.5f)
            assertTrue(all.config[SemanticsActions.OnClick].action!!.invoke()); settle(scene)
            assertTrue(scene.hasText("Name 24"))
        } finally { scene.close() }
    }

    @Test
    fun largeRtlCreditsKeepSourceAndWrappingAuthorsAlignedAndOmitMissingFields() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.ANIME, "credits"), "Spring", "https://example.invalid/work")
        val authors = "First Author, Another Author, Additional Creator"
        val source = "A very long library name that needs its own line"
        val credited = mutableStateOf(true)
        val scene = ImageComposeScene(260, 460, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.75f),
                androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                EviloTheme(darkTheme = true) {
                    DetailAuthorSourceLabels(item, if (credited.value) authors else "", if (credited.value) source else "",
                        if (credited.value) "zh" else null)
                }
            }
        }
        fun label(value: String) = scene.semantics().single { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
        }.boundsInRoot
        try {
            settle(scene)
            val byline = label("Author: $authors")
            val first = label("Source: $source")
            assertEquals(first.right, byline.right, 1f)
            assertTrue(byline.height > first.height)
            assertTrue(first.bottom <= byline.top && byline.bottom <= label("Chinese").top)
            assertTrue(label("Chinese").bottom <= label("Anime").top || label("Chinese").left >= label("Anime").right)
            assertTrue(label("Anime").left >= 0f && byline.bottom <= 460f)
            credited.value = false; settle(scene)
            assertFalse(scene.hasText("Chinese")); assertFalse(scene.hasText("Author: $authors"))
            assertEquals(first.right, label("Anime").right, 1f)
        } finally { scene.close() }
    }

    @Test
    fun compactChineseCreditsAndBorderlessChapterToolsShareTheirLeadingEdge() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "spring"), "星海漂流：月影之后",
            "https://example.invalid/work", coverUrl = COVER_URL, authors = listOf("林野", "秋白"),
            // Explicit lines keep this an overflowing synopsis even on hosts without CJK fonts.
            description = "月影掠过冰川。\n少年再次收到寄自群星的信。\n信里有一张熟悉的星图。\n这是跨越三年的约定。", tags = listOf("科幻", "冒险"),
            aliases = listOf("晨星", "Moonlit Tides", "星の海"),
            popularity = 148479, latestChapterTitle = "第 18 话 · 初雪", updatedAt = kotlin.time.Instant.parse("2027-01-01T02:00:00Z"))
        val chapters = (1..18).map { MediaChapter(item.id, "ch-$it", if (it == 18) "第 18 话 · 初雪" else "第 $it 话", item.url) }
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession("a".repeat(64))
        val sessionImages = images.sessionImages(session)
        val library = MemoryMediaLibraryStore()
        val work = crow.evilo.feature.library.MediaLibraryWorkSnapshot(
            crow.evilo.feature.library.MediaLibraryWorkKey("src", item.id, session.verifiedPublisherId), item.title, item.authors)
        val manager = crow.evilo.feature.downloads.OfflineDownloadManager(crow.evilo.storage.MemoryOfflineDownloadStore(), backgroundScope)
        val state = MediaBrowserState(kind = item.id.kind, page = MediaBrowserPage.DETAILS, selectedItem = item,
            detailsLoaded = true, chapterListComplete = true, chapters = chapters)
        val mode = mutableStateOf(DetailScrollMode.PAGE)
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.SIMPLIFIED_CHINESE)
            val scene = ImageComposeScene(376, 880, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SharedTransitionLayout {
                                MediaDetails(state, sessionImages, {}, 16.dp, null, {}, this, false,
                                    configuration = PluginConfiguration(), onAccess = {}, onAccessInteraction = { _, _ -> },
                                    onInteraction = {}, onResume = {}, library = library, work = work, scrollMode = mode.value,
                                    sourceName = "SampleShelf", sourceLanguage = "zh", downloadManager = manager, downloadSession = session)
                            }
                        }
                    }
                }
            }
            try {
                awaitCover(scene, sessionImages)
                fun bounds(label: String) = scene.semantics().single { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                }.boundsInRoot
                for (scroll in listOf(DetailScrollMode.PAGE, DetailScrollMode.PIN_TAGS)) {
                    mode.value = scroll; settle(scene, 36)
                    val source = bounds("来源：SampleShelf")
                    val author = bounds("作者：林野, 秋白")
                    val language = bounds("中文")
                    assertTrue(source.bottom <= author.top && author.bottom <= language.top)
                    assertEquals(language.center.y, bounds("漫画").center.y, 1f)
                    assertEquals(source.left, author.left, 1f)
                    assertEquals(author.left, language.left, 1f)
                    val left = scene.semantics().first { it.config.getOrNull(SemanticsProperties.Heading) != null &&
                        it.boundsInRoot.contains(bounds("章节").center) }.boundsInRoot.left
                    val track = scene.semantics().first { it.config.getOrNull(SemanticsProperties.SelectableGroup) != null }.boundsInRoot
                    assertEquals(16f, left, 1f); assertEquals(left, track.left, 1f)
                    if (scroll == DetailScrollMode.PAGE) {
                        // The bar may initially be clipped by the bottom fade. Bring it fully into
                        // view, with the cover title at the same height as the toolbar actions.
                        val list = scene.semantics().first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                        val scrollBy = list.config[SemanticsActions.ScrollBy].action!!
                        scrollBy(0f, 219f); settle(scene, 32)
                        val title = bounds(item.title)
                        assertTrue(title.top < 52f && title.bottom > 4f && title.left >= 56f && title.right <= 320f,
                            "The moving title must clear both fixed toolbar buttons: $title")
                        capture(scene, "details-compact-zh-376")
                        val visibleTrack = scene.semantics().first { it.config.getOrNull(SemanticsProperties.SelectableGroup) != null }.boundsInRoot
                        assertTrue(visibleTrack.height >= 47.5f)
                        val px = pixels(scene)
                        val y = visibleTrack.center.y.toInt()
                        // The outside and inside of the straight edge are one fill, not a stroke.
                        assertEquals(px[17, y], px[19, y])
                        assertEquals(px[16, y], px[19, y])
                        assertTrue(px[23, y] != px[19, y])
                        fun checkDescriptionGap(label: String) {
                            val toggle = scene.semantics().single { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
                            val toolbar = scene.semantics().first { it.config.getOrNull(SemanticsProperties.Heading) != null &&
                                it.boundsInRoot.contains(bounds("章节").center) }
                            assertEquals(12f, toolbar.boundsInRoot.top - toggle.boundsInRoot.bottom, 1f,
                                "Use the 8dp list gap and the centered 40dp heading's 4dp inset")
                            toggle.config[SemanticsActions.OnClick].action!!.invoke(); settle(scene, 30)
                        }
                        checkDescriptionGap("展开简介"); checkDescriptionGap("收起简介")
                        scrollBy(0f, -300f); settle(scene, 32)
                    }
                }
            } finally { scene.close() }
        } finally {
            java.util.Locale.setDefault(previous)
            manager.close(); sessionImages.close(); images.close(); transport.close()
        }
    }

    @Test
    fun detailFactsLineUpAndReorderingPreservesTheOriginalChapterTarget() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "night"), "星海漂流：月影之后",
            "https://example.invalid/work", coverUrl = COVER_URL, authors = listOf("林野", "秋白"),
            description = "月影掠过冰川，少年再次收到那封寄自群星的信。", tags = listOf("科幻", "冒险"),
            status = "连载中", region = "日本", popularity = 3241588, latestChapterTitle = "第 08 话",
            updatedAt = kotlin.time.Instant.parse("2026-12-31T02:00:00Z"))
        val chapters = (1..10).map { index ->
            MediaChapter(item.id, "ch-$index", "第 ${index.toString().padStart(2, '0')} 话", item.url,
                group = if (index <= 8) crow.evilo.model.MediaChapterGroup("main", "正篇")
                    else crow.evilo.model.MediaChapterGroup("extra", "番外"))
        }
        val transport = offlineTransport()
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession("a".repeat(64))
        val sessionImages = images.sessionImages(session)
        val library = MemoryMediaLibraryStore()
        val work = crow.evilo.feature.library.MediaLibraryWorkSnapshot(
            crow.evilo.feature.library.MediaLibraryWorkKey("src", item.id, "a".repeat(64)), item.title, item.authors)
        library.setChapterRead(work.key, "ch-1", true)
        val manager = crow.evilo.feature.downloads.OfflineDownloadManager(
            crow.evilo.storage.MemoryOfflineDownloadStore(), backgroundScope)
        val state = MediaBrowserState(kind = item.id.kind, page = MediaBrowserPage.DETAILS, selectedItem = item,
            detailsLoaded = true, chapterListComplete = true, chapters = chapters)
        val toasts = EviloToastState()
        val opened = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 960, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = true) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(state, sessionImages, { opened += it }, 16.dp, null, {}, this, false,
                                configuration = PluginConfiguration(), onAccess = {}, onAccessInteraction = { _, _ -> },
                                onInteraction = {}, onResume = {}, library = library, work = work,
                                sourceName = "Demo", sourceLanguage = "zh", downloadManager = manager, downloadSession = session)
                        }
                    }
                }
            }
        }
        fun textNode(text: String) = scene.semantics().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
        fun chapter() = scene.semantics().filter { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter" }
            .minBy { it.boundsInRoot.top }
        fun reverse(label: String) = scene.semantics().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true }
            .config[SemanticsActions.OnClick].action!!.invoke()
        try {
            awaitCover(scene, sessionImages)
            settle(scene)
            val strip = listOf("2026-12-31", "3,241,588", "1 / 10").map { textNode(it).boundsInRoot }
            assertTrue(strip.zipWithNext().all { (a, b) -> a.right < b.left && kotlin.math.abs(a.top - b.top) < 1f }, strip.toString())
            assertEquals(strip[1].center.x - strip[0].center.x, strip[2].center.x - strip[1].center.x, 1f,
                "All three value centers must be equally spaced")
            assertEquals(180f, strip[1].center.x, 1f)
            val source = textNode("Source: Demo").boundsInRoot
            val author = textNode("Author: 林野, 秋白").boundsInRoot
            assertTrue(source.bottom <= author.top)
            assertEquals(source.left, author.left, 1f, "First-line text must share the same inset as the byline")
            val language = textNode("Chinese").boundsInRoot
            assertTrue(author.bottom <= language.top)
            assertEquals(source.left, language.left, 1f)
            assertEquals(language.center.y, textNode("Manga").boundsInRoot.center.y, 1f,
                "The language and media type form a shared row below the byline")
            assertTrue(scene.semantics().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Source language: Chinese") == true })
            assertTrue(scene.hasText("连载中"))
            val editor = scene.semantics().single { it.config.getOrNull(SemanticsActions.SetText) != null }.boundsInRoot
            fun openLatest() {
                val latest = scene.semantics().singleOrNull { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open latest chapter" }
                assertTrue(latest != null, "An unambiguous latest chapter should open from its card")
                assertTrue(latest.boundsInRoot.height >= 47.5f)
                val point = latest.boundsInRoot.center
                scene.sendPointerEvent(PointerEventType.Press, point)
                advanceTimeBy(20); runCurrent()
                scene.sendPointerEvent(PointerEventType.Release, point)
                runCurrent()
            }
            capture(scene, "details-facts-360")
            openLatest()
            assertEquals(listOf(7), opened)
            opened.clear()
            reverse("Oldest first")
            settle(scene, 3)
            reverse("Newest first")
            settle(scene, 24)
            assertEquals("第 01 话", chapter().config[SemanticsProperties.ContentDescription].single())
            reverse("Oldest first")
            settle(scene, 24)
            assertEquals(editor, scene.semantics().single { it.config.getOrNull(SemanticsActions.SetText) != null }.boundsInRoot)
            assertEquals("第 08 话", chapter().config[SemanticsProperties.ContentDescription].single())
            chapter().config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals(listOf(7), opened)
            scene.semantics().single { n -> n.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Tab &&
                n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "番外 · 2" } == true }
                .config[SemanticsActions.OnClick].action!!.invoke()
            settle(scene, 30)
            assertEquals("第 10 话", chapter().config[SemanticsProperties.ContentDescription].single())
            openLatest()
            assertEquals(listOf(7, 7), opened, "Latest must not use the selected group or its reversed indices")
        } finally {
            scene.close(); manager.close(); sessionImages.close(); images.close(); transport.close()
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
        var permitted = true
        override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest {
            check(permitted)
            return SourceRequest(url, headers = headers)
        }
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = read()
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }
}
