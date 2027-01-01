@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import coil3.PlatformContext
import crow.evilo.app.AppPluginController
import crow.evilo.app.EviloImages
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.PreviewFontFiles
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.di.eviloCoreModule
import crow.evilo.di.eviloUiModule
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeScreen
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.font.FontSettingsStore
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.HttpStatusException
import crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.PLUGIN_CATALOG_SCHEMA_VERSION
import crow.evilo.plugin.catalog.PluginAuthor
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.CatalogWrite
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloThemeRevealState
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.LocalEviloThemeReveal
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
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
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import crow.wasmline.loader.WasmlineTrustedKeys

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class MediaBrowserNavigationSceneTest {
    @Test
    fun offlineDetailsRemainInteractiveAndOneBackFromReaderReturnsToDetails() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            val scene = fixture.scene()
            try {
                settle(scene)
                val back = nodes(scene).first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Back") == true }
                assertFalse(back.config.contains(SemanticsProperties.Disabled), "Offline details must own their input and Back action.")
                val chapter = nodes(scene).first {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("First trail") == true &&
                        it.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertFalse(chapter.config.contains(SemanticsProperties.Disabled))
                val search = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
                scene.sendPointerEvent(PointerEventType.Press, search.boundsInRoot.center)
                advanceTimeBy(20); runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close()
                scene.sendPointerEvent(PointerEventType.Release, search.boundsInRoot.center)
                settle(scene)
                val hides = fixture.keyboardHides
                assertTrue(chapter.config[SemanticsActions.OnClick].action!!.invoke())
                assertTrue(fixture.keyboardHides > hides, "Opening a chapter must explicitly close the previous search IME.")
                settle(scene)
                assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Show reader controls") == true })
                back(scene)
                settle(scene)
                assertEquals(0, fixture.homeReturns, "The nested reader must not pop the home/downloads route.")
                assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter" })
                capture(scene, "offline-reader-one-back-details-360")
                back(scene)
                settle(scene)
                assertEquals(1, fixture.homeReturns)
                assertEquals(HomePage.Downloads, fixture.home.page)
            } finally { scene.close() }
        } finally { fixture.close() }
    }

    @Test
    fun directDetailsBackPublishesDownloadsBeforeRemovingTheOutgoingBody() = runTest {
        for (toolbar in listOf(true, false)) {
            val fixture = Fixture(this)
            try {
                fixture.initialize()
                val scene = fixture.scene()
                try {
                    settle(scene)
                    assertTrue(hasOpenChapter(scene))
                    val before = bodyPixels(scene)
                    if (toolbar) {
                        val back = nodes(scene).single {
                            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Back") == true &&
                                it.config.getOrNull(SemanticsActions.OnClick) != null
                        }
                        assertTrue(back.config[SemanticsActions.OnClick].action!!.invoke())
                    } else back(scene)
                    runCurrent()
                    assertEquals(HomePage.Downloads, fixture.home.page, "Back must not wait for a frame or a session close.")
                    assertEquals(1, fixture.homeReturns)
                    settle(scene, frames = 6)
                    assertFalse(hasOpenChapter(scene), "Retained details must already be inert.")
                    val middle = bodyPixels(scene)
                    settle(scene)
                    val after = bodyPixels(scene)
                    assertFalse(before.contentEquals(after), "The body samples must distinguish details from Downloads.")
                    assertFalse(middle.contentEquals(before), "The outgoing body must move during Back.")
                    assertFalse(middle.contentEquals(after), "The destination must not replace details in one frame.")
                    assertFalse(hasOpenChapter(scene))
                    assertEquals(1, fixture.homeReturns)
                } finally { scene.close() }
            } finally { fixture.close() }
        }
    }

    private enum class ListEntry { CATALOG, TYPED_SEARCH, HISTORY }

    // Software-rendered scenes take wall-clock time even when animations use virtual time.
    // Keep each entry/artwork scenario inside its own timeout, without weakening assertions.
    @Test
    fun coverlessCatalogReturnsThroughTheManagedBrowser() = runTest {
        verifyReturn(Artwork.ABSENT, DetailHeaderMode.COMPACT, ListEntry.CATALOG, toolbar = true)
    }

    @Test
    fun failedCoverCatalogReturnsThroughTheManagedBrowser() = runTest {
        verifyReturn(Artwork.FORBIDDEN, DetailHeaderMode.COMPACT, ListEntry.CATALOG, toolbar = true)
    }

    @Test
    fun fullWidthArtworkCatalogReturnsThroughTheManagedBrowser() = runTest {
        verifyReturn(Artwork.PNG, DetailHeaderMode.FULL_WIDTH, ListEntry.CATALOG, toolbar = false)
    }

    @Test
    fun submittedSearchReturnsThroughTheManagedBrowser() = runTest {
        verifyReturn(Artwork.DAMAGED, DetailHeaderMode.COMPACT, ListEntry.TYPED_SEARCH, toolbar = false)
    }

    @Test
    fun historySearchReturnsThroughTheManagedBrowser() = runTest {
        verifyReturn(Artwork.PNG, DetailHeaderMode.FULL_WIDTH, ListEntry.HISTORY, toolbar = true)
    }

    private data class Viewport(val width: Int = 360, val height: Int = 900, val dark: Boolean = false)

    @Test
    fun darkPhoneRestoresTheLoadedListWithVisibleBodyTravel() = runTest {
        verifyReturn(Artwork.FORBIDDEN, DetailHeaderMode.COMPACT, ListEntry.CATALOG, toolbar = false,
            viewport = Viewport(height = 800, dark = true))
    }

    @Test
    fun lightWideLayoutRestoresTheLoadedListWithVisibleBodyTravel() = runTest {
        verifyReturn(Artwork.PNG, DetailHeaderMode.COMPACT, ListEntry.HISTORY, toolbar = true,
            viewport = Viewport(width = 1024, dark = false))
    }

    @Test
    fun darkWideLayoutRestoresTheLoadedListWithVisibleBodyTravel() = runTest {
        verifyReturn(Artwork.PNG, DetailHeaderMode.COMPACT, ListEntry.HISTORY, toolbar = true,
            viewport = Viewport(width = 1024, dark = true))
    }

    @Test
    fun pageMotionOffRestoresTheLoadedListWithoutResidualTravel() = runTest {
        verifyReturn(Artwork.ABSENT, DetailHeaderMode.COMPACT, ListEntry.CATALOG, toolbar = true,
            appearance = AppearanceSettings(pageTransition = PageTransitionStyle.NONE))
    }

    @Test
    fun motionPaceOffRestoresTheLoadedListWithoutResidualTravel() = runTest {
        verifyReturn(Artwork.ABSENT, DetailHeaderMode.COMPACT, ListEntry.CATALOG, toolbar = true,
            appearance = AppearanceSettings(motionPace = MotionPace.OFF))
    }

    private suspend fun TestScope.verifyReturn(artwork: Artwork, header: DetailHeaderMode, entry: ListEntry,
        toolbar: Boolean, appearance: AppearanceSettings = AppearanceSettings(), viewport: Viewport = Viewport()) {
        val search = entry != ListEntry.CATALOG
        val session = CatalogSession(artwork)
        val fixture = Fixture(this, catalogSession = session)
        try {
            fixture.initialize()
            fixture.openCatalog(header)
            val scene = fixture.scene(appearance, viewport)
            try {
                settle(scene, 50)
                val controller = fixture.controller
                assertEquals(listOf(PluginOperationKind.SEARCH), session.calls)
                if (search) {
                    val key = (fixture.home.page as HomePage.PluginBrowser).key
                    val scope = SearchHistoryScope.MediaSource(key)
                    if (entry == ListEntry.HISTORY) fixture.history.record(scope, "Summit")
                    fixture.history.record(scope, "Valley")
                    val initialShows = fixture.keyboardShows
                    click(scene, "Search")
                    settle(scene)
                    assertTrue(fixture.keyboardShows > initialShows, "Opening a fresh search must focus the field.")
                    assertTrue(hasHistory(scene, "Valley"))
                    val hides = fixture.keyboardHides
                    if (entry == ListEntry.HISTORY) {
                        assertEquals(listOf("Valley", "Summit"), fixture.history.queries(scope))
                        val history = nodes(scene).single { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Search for Summit" }
                        assertTrue(history.config[SemanticsActions.OnClick].action!!.invoke())
                    } else {
                        val editor = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
                        assertTrue(editor.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("Summit")))
                        settle(scene)
                        assertFalse(hasHistory(scene, "Valley"))
                        click(scene, "Search")
                    }
                    settle(scene, 50)
                    assertTrue(fixture.keyboardHides > hides, "Both submission paths must dismiss the IME.")
                    assertEquals(listOf(PluginOperationKind.SEARCH, PluginOperationKind.SEARCH), session.calls,
                        "Only the initial catalog and the submitted search may reach the provider.")
                    assertTrue(controller.state.value.searchSubmitted)
                    assertEquals("Summit", controller.state.value.query)
                    assertEquals(listOf("Summit", "Valley"), fixture.history.queries(scope))
                    assertFalse(hasHistory(scene, "Summit"))
                }
                val list = controller.state.value
                assertEquals(if (search) MediaBrowserPage.SEARCH else MediaBrowserPage.CATALOG, list.page)
                val grid = generateSequence(works(scene).first().parent) { it.parent }
                    .first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                // A two-column grid has taller covers on wide windows.
                assertTrue(grid.config[SemanticsActions.ScrollBy].action!!.invoke(0f, maxOf(650f, viewport.width * 1.5f)))
                settle(scene, 48)
                val anchors = workPositions(scene)
                assertTrue(anchors.isNotEmpty() && "Summit 0" !in anchors, "Start below the first loaded row.")
                val open = works(scene).first { it.boundsInRoot.center.y in 180f..520f && it.boundsInRoot.height > 45f }
                assertTrue(open.config[SemanticsActions.OnClick].action!!.invoke())
                settle(scene, 50)
                assertEquals(MediaBrowserPage.DETAILS, controller.state.value.page)
                assertEquals(24, controller.state.value.chapters.size)
                awaitDetailCover(scene, artwork, checkNotNull(controller.state.value.selectedItem).title)
                val chapter = nodes(scene).first {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter" && it.boundsInRoot.height > 0f
                }
                val chapterX = chapter.positionInRoot.x
                val before = chapterPixels(scene)
                val shows = fixture.keyboardShows
                val requests = session.calls.toList()
                assertEquals(listOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS), requests.takeLast(2))
                if (toolbar) click(scene, "Back") else back(scene)
                runCurrent()
                assertEquals(list.page, controller.state.value.page, "Back must publish before the first render.")
                assertEquals(list.items, controller.state.value.items)
                assertEquals(list.query, controller.state.value.query)
                assertEquals(0, fixture.homeReturns)
                val motionOff = appearance.pageTransition == PageTransitionStyle.NONE || appearance.motionPace == MotionPace.OFF
                settle(scene, frames = 8)
                assertFalse(hasOpenChapter(scene), "Outgoing chapters must not receive input.")
                val middle = chapterPixels(scene)
                val moving = workPositions(scene)
                if (!motionOff) {
                    // The saved node is still painted even though it has left the accessibility tree.
                    assertTrue(chapter.positionInRoot.x > chapterX + 4f, "The outgoing chapter row itself must slide right.")
                }
                settle(scene, frames = 40)
                val after = chapterPixels(scene)
                val restored = workPositions(scene)
                assertEquals(anchors, restored, "Restore the same work keys at the same offsets.")
                if (motionOff) {
                    assertEquals(restored, moving, "Off must not leave a translated list.")
                } else {
                    assertTrue(moving.any { (key, point) -> restored[key]?.let { point.x < it.x - 4f } == true },
                        "Actual catalog text must move in from the leading edge, not just the shared cover.")
                    assertFalse(middle.contentEquals(before), "The chapter body must have started to exit.")
                    assertFalse(middle.contentEquals(after), "Back cannot replace the body in one frame.")
                }
                assertEquals(shows, fixture.keyboardShows, "Restoring submitted results must not reopen the IME.")
                if (search) assertFalse(hasHistory(scene, "Summit"))
                assertEquals(requests, session.calls, "Back reuses the loaded pages.")
                assertFalse(session.closed)
                assertTrue(fixture.controller === controller)
            } finally { scene.close() }
        } finally { fixture.close() }
        assertTrue(session.closed, "The connection owner must release the provider on teardown.")
    }

    private fun hasHistory(scene: ImageComposeScene, term: String) = nodes(scene).any {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Search for $term"
    }

    // Coil decodes off the virtual clock. Observe the actual detail painter, not a second image session.
    private fun TestScope.awaitDetailCover(scene: ImageComposeScene, artwork: Artwork, title: String) {
        val expected = when (artwork) {
            Artwork.FORBIDDEN -> "Image request failed (HTTP 403)"
            Artwork.DAMAGED -> "Unsupported or damaged image"
            Artwork.ABSENT, Artwork.PNG -> null
        }
        var observed: String? = null
        repeat(120) {
            val tree = nodes(scene)
            val cover = tree.singleOrNull {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Preview cover" && it.boundsInRoot.height > 0f
            }
            val hasTitle = tree.any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
            }
            if (artwork == Artwork.ABSENT) {
                assertTrue(cover == null && hasTitle)
                return
            }
            observed = cover?.config?.getOrNull(SemanticsProperties.StateDescription)
            // A full-width caption alone is insufficient: a failed cover can also show the title.
            if (cover != null && observed == expected && hasTitle) {
                settle(scene, 12)
                return
            }
            settle(scene, 1)
        }
        error("Detail artwork $artwork did not settle for $title; last image state: $observed")
    }

    private fun click(scene: ImageComposeScene, description: String) {
        val button = nodes(scene).single {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true &&
                it.config.getOrNull(SemanticsActions.OnClick) != null
        }
        assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke(), description)
    }

    private fun works(scene: ImageComposeScene) = nodes(scene).filter {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open work" && it.boundsInRoot.height > 0f
    }

    private fun workPositions(scene: ImageComposeScene) = nodes(scene).mapNotNull { node ->
        val title = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull { it.text.startsWith("Summit ") }?.text
        if (title == null || node.boundsInRoot.height <= 0f) null else title to node.positionInRoot
    }.toMap()

    private fun TestScope.chapterPixels(scene: ImageComposeScene): IntArray {
        val pixels = scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }
        // Exclude the AppBar, shared header art and the bottom action row.
        val columns = (pixels.width - 40) / 4
        return IntArray(columns * 80) { i -> pixels[20 + i % columns * 4, pixels.height - 440 + i / columns * 4].value.hashCode() }
    }

    private fun hasOpenChapter(scene: ImageComposeScene) = nodes(scene).any {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter"
    }

    private fun TestScope.bodyPixels(scene: ImageComposeScene): IntArray {
        val pixels = scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }
        // Exclude the independently animated AppBar; compare the actual work and list bodies.
        return IntArray(80 * 160) { i -> pixels[20 + i % 80 * 4, 128 + i / 80 * 4].value.hashCode() }
    }

    @Test
    fun pendingCatalogBackIsAvailableDuringThemeCaptureWithoutWaitingForConnection() = runTest {
        val fixture = Fixture(this, pending = true)
        try {
            fixture.initialize()
            fixture.reveal.running = true
            var capturesFinished = 0
            fixture.reveal.finishRequest = { capturesFinished++; fixture.reveal.running = false }
            val scene = fixture.scene()
            try {
                settle(scene)
                back(scene)
                settle(scene)
                assertEquals(1, fixture.homeReturns, "A pending catalog may return while theme presentation is active.")
                assertEquals(1, capturesFinished)
                assertEquals(HomePage.Downloads, fixture.home.page)
            } finally { scene.close() }
        } finally { fixture.close() }
    }

    @Test
    fun favoriteKeepsItsApprovedCoverAfterThePluginCloses() = runTest {
        val session = CatalogSession(Artwork.PNG)
        val fixture = Fixture(this, catalogSession = session)
        try {
            fixture.initialize()
            fixture.openCatalog(DetailHeaderMode.COMPACT)
            val scene = fixture.scene()
            try {
                settle(scene, 46)
                works(scene).first().config[SemanticsActions.OnClick].action!!.invoke()
                settle(scene, 46)
                val title = checkNotNull(fixture.controller.state.value.selectedItem).title
                awaitDetailCover(scene, Artwork.PNG, title)
                capture(scene, "compact-credits")
                click(scene, "Add to favorites")
                settle(scene, 48)
                val saved = fixture.library.favorites().first().single().work
                assertEquals("Summits", saved.pluginName)
                assertTrue(fixture.library.workCover(saved.key)?.isNotEmpty() == true)
                fixture.disconnect()
                assertTrue(session.closed)
                val bytes = checkNotNull(fixture.library.workCover(saved.key))
                val result = fixture.images.loader.execute(fixture.images.savedCoverRequest(saved.key, bytes))
                assertTrue(result is coil3.request.SuccessResult, "A stored cover must decode without a live session: $result")
                fixture.home = fixture.home.copy(pages = emptyList(), destination = crow.evilo.feature.browse.HomeDestination.FAVORITES)
                settle(scene, 50)
                assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == title } == true })
                capture(scene, "favorite-stored-cover")
            } finally { scene.close() }
        } finally { fixture.close() }
    }

    @Test
    fun searchRevealsHistoryBeforeTheTopAndReturnsToTheSavedGridOffset() = runTest {
        val fixture = Fixture(this, catalogSession = CatalogSession(Artwork.ABSENT))
        try {
            fixture.initialize()
            fixture.openCatalog(DetailHeaderMode.COMPACT)
            val scene = fixture.scene()
            try {
                settle(scene, 46)
                val key = (fixture.home.page as HomePage.PluginBrowser).key
                fixture.history.record(SearchHistoryScope.MediaSource(key), "Valley")
                click(scene, "Search"); settle(scene, 46)
                val query = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
                query.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("Summit"))
                settle(scene); click(scene, "Search"); settle(scene, 46)
                fun scroll(by: Float) {
                    val grid = generateSequence(works(scene).first().parent) { it.parent }
                        .first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                    assertTrue(grid.config[SemanticsActions.ScrollBy].action!!.invoke(0f, by))
                    settle(scene, 55)
                }
                scroll(1250f)
                assertFalse(hasHistory(scene, "Valley"))
                scroll(-170f)
                assertTrue(hasHistory(scene, "Valley"))
                assertFalse("Summit 0" in workPositions(scene))
                scroll(120f)
                assertFalse(hasHistory(scene, "Valley"))
                val positions = workPositions(scene)
                capture(scene, "search-jumps")
                click(scene, "Go to top"); settle(scene, 85)
                assertTrue("Summit 0" in workPositions(scene))
                click(scene, "Return to saved position"); settle(scene, 85)
                assertEquals(positions, workPositions(scene))
            } finally { scene.close() }
        } finally { fixture.close() }
    }

    private enum class Artwork { ABSENT, FORBIDDEN, DAMAGED, PNG }

    /** Only the connector and provider are fixtures. The browser owns its usual lease and opens via SEARCH. */
    private class CatalogSession(private val artwork: Artwork) : MediaSourceSession {
        override val verifiedManifestSha256 = "d".repeat(64)
        override val verifiedPublisherId = "b".repeat(64)
        val calls = mutableListOf<PluginOperationKind>()
        var closed = false
        val works = List(32) { index ->
            MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "work-$index"), "Summit $index",
                "https://example.invalid/work/$index", authors = listOf("Field notes"),
                coverUrl = if (artwork == Artwork.ABSENT) null else "https://example.invalid/cover/$index.png")
        }
        override val source = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Summits", "1.0.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult {
                check(!closed)
                calls += operation.operation
                return when (operation.operation) {
                    PluginOperationKind.SEARCH -> PluginResult(items = works)
                    PluginOperationKind.DETAILS -> PluginResult(details = checkNotNull(operation.item).copy(
                        status = "Ongoing", description = "A high ridge separates the two valleys."))
                    PluginOperationKind.CHAPTERS -> PluginResult(chapters = List(24) { index ->
                        MediaChapter(checkNotNull(operation.item).id, "chapter-$index", "Trail $index",
                            "https://example.invalid/trail/$index")
                    })
                    else -> error("Unexpected operation: ${operation.operation}")
                }
            }
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = when (artwork) {
            Artwork.ABSENT -> error("Coverless entries must not request an image")
            Artwork.FORBIDDEN -> throw HttpStatusException(403)
            Artwork.DAMAGED -> byteArrayOf()
            Artwork.PNG -> coverPng
        }
        private val coverPng by lazy {
            val info = ImageInfo(32, 40, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            val color = byteArrayOf(112, 177.toByte(), 48, -1)
            Image.makeRaster(info, ByteArray(32 * 40 * 4) { color[it % 4] }, 32 * 4).use { image ->
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
            }
        }
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() { closed = true }

        fun catalogDocument(): PluginCatalog {
            val descriptor = source.descriptor
            val release = PluginRelease(descriptor.version, descriptor.versionCode, descriptor.kinds, descriptor.languages,
                manifestUrl = "https://plugins.example.invalid/manifest.wlm", sourceUrl = "https://code.example.invalid/tree/${"a".repeat(40)}",
                sourceRevision = "a".repeat(40), sourceArchiveUrl = "https://plugins.example.invalid/sources.zip",
                sourceArchiveSha256 = "b".repeat(64), publishedAt = "2026-11-09T00:00:00Z", protocol = descriptor.protocol)
            val plugin = CatalogPlugin(descriptor.id, descriptor.name, listOf(PluginAuthor("Fixture author")), overseas = false,
                languages = release.languages, kinds = release.kinds, nsfw = false, description = "Navigation scene fixture.",
                sourceUrl = "https://code.example.invalid/plugin", iconUrl = "", version = release.version,
                createdAt = release.publishedAt, updatedAt = release.publishedAt, availableVersions = listOf(release))
            return PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, "scene.catalog", "Local source", "In-memory test catalog.",
                release.publishedAt, listOf(plugin))
        }
    }

    private class Fixture(private val scope: TestScope, pending: Boolean = false, private val catalogSession: CatalogSession? = null) {
        private val id = MediaId("demo.plugin", MediaKind.MANGA, "clouds")
        private val item = MediaItem(id, "Above the mountains", "https://example.invalid/clouds")
        private val chapter = MediaChapter(id, "first", "First trail", "https://example.invalid/clouds/1")
        private val key = MediaLibraryWorkKey("local", id, "b".repeat(64))
        private val offline = MemoryOfflineDownloadStore()
        private val host = HostDescriptor("1.0.0", 1, capabilities = setOf(HOST_MEDIA_CAPABILITY))
        private val records = MemoryPluginCatalogStore()
        private val connector = PluginSessionConnector { plugin, release, _, _ ->
            val session = checkNotNull(catalogSession)
            check(plugin.id == session.source.descriptor.id && release.version == session.source.descriptor.version)
            session
        }
        var keyboardHides = 0
        var keyboardShows = 0
        lateinit var controller: MediaBrowserController
        private val keyboard = object : androidx.compose.ui.platform.SoftwareKeyboardController {
            override fun show() { keyboardShows++ }
            override fun hide() { keyboardHides++ }
        }
        val reveal = EviloThemeRevealState()
        private val toasts = EviloToastState()
        private val engine = MockEngine { error("Navigation scenes must not send a network request.") }
        private val container = koinApplication {
            modules(
                eviloCoreModule(host, WasmlineTrustedKeys { _, _ -> null }, MemoryDataStore(EviloPreferencesCodec.fresh()),
                    records, scope.backgroundScope, mediaLibrary = MemoryMediaLibraryStore(), offlineDownloads = offline),
                eviloUiModule(PlatformContext.INSTANCE, PreviewFontFiles(), scope.backgroundScope),
                module {
                    single<HttpClient> { HttpClient(engine) }
                    single { AppPluginController(get(), connector, scope.backgroundScope) }
                    factory { (session: MediaSourceSession, kind: MediaKind, installation: String) ->
                        MediaBrowserController(session, kind, scope.backgroundScope,
                            loadSavedPosition = get<ReaderExperienceStore>()::loadLibraryPosition,
                            installationKey = installation).also { controller = it }
                    }
                },
            )
        }
        var home by mutableStateOf(PluginHomeState(pages = listOf(HomePage.Downloads,
            if (pending) HomePage.PluginBrowser("local:demo.plugin") else HomePage.OfflineBrowser(key))))
        var homeReturns = 0
        val images = container.koin.get<EviloImages>()
        val library = container.koin.get<crow.evilo.feature.library.MediaLibraryStore>()
        private val connections = container.koin.get<AppPluginController>()
        val history = container.koin.get<SearchHistoryStore>()
        suspend fun initialize() {
            history.initialize()
            if (catalogSession == null) repeat(3) { index -> offline.saveChapter(key, "Test library", item,
                chapter.copy(id = "trail-$index", title = if (index == 0) chapter.title else "Trail ${index + 1}"),
                index, "A trail through the clouds.", emptyList()) }
            container.koin.get<ReaderSettingsStore>().initialize()
            container.koin.get<CatalogDisplaySettingsStore>().initialize()
            container.koin.get<ImageSettingsStore>().initialize()
            container.koin.get<ReaderExperienceStore>().initialize()
            container.koin.get<FontSettingsStore>().initialize()
        }
        suspend fun openCatalog(header: DetailHeaderMode) {
            val session = checkNotNull(catalogSession)
            val catalog = container.koin.get<PluginCatalogRepository>()
            val source = CatalogSubscription("local", "https://catalog.example.invalid/scene")
            records.write(CatalogWrite(subscriptions = listOf(source),
                cachedCatalogs = mapOf(source.id to PluginJson.encodeToString(session.catalogDocument()))))
            catalog.initialize()
            val listing = catalog.state.value.listings.single()
            catalog.recordInstallation(listing, listing.plugin.latestRelease, session.source.descriptor, session.verifiedManifestSha256)
            val installation = catalog.state.value.installed.single()
            connections.open(installation, targetKind = MediaKind.MANGA)
            connections.awaitIdle()
            val connection = connections.state.value
            assertTrue(connection.active?.session === session, connection.error)
            home = PluginHomeState(catalog = catalog.state.value, connection = connection,
                pages = listOf(HomePage.PluginBrowser(installation.key)))
            container.koin.get<CatalogDisplaySettingsStore>().dispatch(CatalogDisplaySettingsIntent.Update(
                installation.key, CatalogDisplaySettings(columns = 2, detailHeaderMode = header,
                    cardTitleLayout = CatalogCardTitleLayout.BELOW)))
            scope.runCurrent()
        }
        fun scene(appearance: AppearanceSettings = AppearanceSettings(), viewport: Viewport = Viewport()) = ImageComposeScene(
            viewport.width, viewport.height, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                EviloTheme(darkTheme = viewport.dark, appearance = appearance) {
                    CompositionLocalProvider(crow.evilo.ui.LocalSavedArtwork provides crow.evilo.ui.SavedArtwork(images, library),
                        LocalEviloToastState provides toasts, LocalEviloThemeReveal provides reveal,
                        LocalEviloSearchHistory provides history, LocalSoftwareKeyboardController provides keyboard) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            PluginHomeScreen(home, images, host) { intent ->
                                if (intent == PluginHomeIntent.Back || intent == PluginHomeIntent.ClosePlugin) {
                                    homeReturns++
                                    home = home.copy(pages = home.pages.dropLast(1), overlay = null)
                                }
                            }
                        }
                    }
                }
            }
        }
        suspend fun disconnect() = connections.close()
        suspend fun close() {
            connections.close()
            history.close()
            container.koin.get<OfflineDownloadManager>().close()
            container.koin.get<ReaderSettingsStore>().close()
            container.koin.get<CatalogDisplaySettingsStore>().close()
            container.koin.get<ImageSettingsStore>().close()
            container.koin.get<ReaderExperienceStore>().close()
            container.koin.get<FontSettingsStore>().close()
            images.close()
            container.koin.get<BoundedHttpTransport>().close()
            container.close()
        }
    }
    private fun back(scene: ImageComposeScene) {
        scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
    }
    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 30) {
        repeat(frames) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
