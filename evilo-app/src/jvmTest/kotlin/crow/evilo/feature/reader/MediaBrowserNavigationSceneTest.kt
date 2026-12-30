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
import crow.evilo.app.EviloImages
import crow.evilo.app.PreviewFontFiles
import crow.evilo.di.eviloCoreModule
import crow.evilo.di.eviloUiModule
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeScreen
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.font.FontSettingsStore
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloThemeRevealState
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloThemeReveal
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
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

    private class Fixture(private val scope: TestScope, pending: Boolean = false) {
        private val id = MediaId("demo.plugin", MediaKind.MANGA, "clouds")
        private val item = MediaItem(id, "Above the mountains", "https://example.invalid/clouds")
        private val chapter = MediaChapter(id, "first", "First trail", "https://example.invalid/clouds/1")
        private val key = MediaLibraryWorkKey("local", id, "b".repeat(64))
        private val offline = MemoryOfflineDownloadStore()
        private val host = HostDescriptor("1.0", 1, capabilities = emptySet())
        var keyboardHides = 0
        private val keyboard = object : androidx.compose.ui.platform.SoftwareKeyboardController {
            override fun show() = Unit
            override fun hide() { keyboardHides++ }
        }
        val reveal = EviloThemeRevealState()
        private val toasts = EviloToastState()
        private val engine = MockEngine { error("Navigation scenes must not send a network request.") }
        private val container = koinApplication {
            modules(
                eviloCoreModule(host, WasmlineTrustedKeys { _, _ -> null }, MemoryDataStore(EviloPreferencesCodec.fresh()),
                    MemoryPluginCatalogStore(), scope.backgroundScope, mediaLibrary = MemoryMediaLibraryStore(), offlineDownloads = offline),
                eviloUiModule(PlatformContext.INSTANCE, PreviewFontFiles(), scope.backgroundScope),
                module { single<HttpClient> { HttpClient(engine) } },
            )
        }
        var home by mutableStateOf(PluginHomeState(pages = listOf(HomePage.Downloads,
            if (pending) HomePage.PluginBrowser("local:demo.plugin") else HomePage.OfflineBrowser(key))))
        var homeReturns = 0
        private val images = container.koin.get<EviloImages>()
        suspend fun initialize() {
            repeat(3) { index -> offline.saveChapter(key, "Test library", item,
                chapter.copy(id = "trail-$index", title = if (index == 0) chapter.title else "Trail ${index + 1}"),
                index, "A trail through the clouds.", emptyList()) }
            container.koin.get<ReaderSettingsStore>().initialize()
            container.koin.get<CatalogDisplaySettingsStore>().initialize()
            container.koin.get<ImageSettingsStore>().initialize()
            container.koin.get<ReaderExperienceStore>().initialize()
            container.koin.get<FontSettingsStore>().initialize()
        }
        fun scene() = ImageComposeScene(360, 900, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                EviloTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalEviloToastState provides toasts, LocalEviloThemeReveal provides reveal, LocalSoftwareKeyboardController provides keyboard) {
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
        suspend fun close() {
            container.koin.get<OfflineDownloadManager>().close()
            container.koin.get<ReaderSettingsStore>().close()
            container.koin.get<CatalogDisplaySettingsStore>().close()
            container.koin.get<ImageSettingsStore>().close()
            container.koin.get<ReaderExperienceStore>().close()
            container.koin.get<FontSettingsStore>().close()
            images.close()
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
