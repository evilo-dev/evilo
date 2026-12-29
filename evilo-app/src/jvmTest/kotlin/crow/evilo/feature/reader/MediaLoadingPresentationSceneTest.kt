package crow.evilo.feature.reader

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloColorScheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaStream
import crow.evilo.app.ActivePlugin
import crow.evilo.app.PluginConnectionState
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.SourceRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit

@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class,
    kotlin.time.ExperimentalTime::class)
class MediaLoadingPresentationSceneTest {
    @Test
    fun quickErrorAndSuccessRemainLoadingForAtLeastFourHundredMilliseconds() = runTest {
        val observed = mutableStateOf(MediaBrowserState(MediaKind.MANGA, busy = true))
        var presented = observed.value
        val clock = object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
            override fun read(): Long = testScheduler.currentTime
        }
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            presented = rememberMediaLoadingPresentation(observed.value, "session", clock)
        }
        try {
            frame(scene)
            advanceTimeBy(40)
            observed.value = observed.value.copy(busy = false, error = "Request failed")
            frame(scene)
            assertTrue(presented.busy)
            assertNull(presented.error)
            advanceTimeBy(359)
            frame(scene)
            assertTrue(presented.busy)
            advanceTimeBy(1)
            frame(scene)
            assertFalse(presented.busy)
            assertEquals("Request failed", presented.error)

            observed.value = observed.value.copy(busy = true, error = null)
            frame(scene)
            advanceTimeBy(20)
            observed.value = observed.value.copy(busy = false, searchPage = 1)
            frame(scene)
            advanceTimeBy(379)
            frame(scene)
            assertTrue(presented.busy)
            advanceTimeBy(1)
            frame(scene)
            assertFalse(presented.busy)
            assertEquals(1, presented.searchPage)
        } finally {
            scene.close()
        }
    }

    @Test
    fun replacedDestinationAndSessionDoNotRetainAnOldDelayedFailure() = runTest {
        val observed = mutableStateOf(MediaBrowserState(MediaKind.MANGA, busy = true))
        val owner = mutableStateOf("first")
        var presented = observed.value
        val clock = object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
            override fun read(): Long = testScheduler.currentTime
        }
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            presented = rememberMediaLoadingPresentation(observed.value, owner.value, clock)
        }
        try {
            frame(scene)
            advanceTimeBy(20)
            observed.value = observed.value.copy(busy = false, error = "Old error")
            frame(scene)
            observed.value = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.DETAILS)
            frame(scene)
            assertFalse(presented.busy)
            assertNull(presented.error)
            assertEquals(MediaBrowserPage.DETAILS, presented.page)
            owner.value = "second"
            observed.value = MediaBrowserState(MediaKind.NOVEL, searchPage = 1)
            frame(scene)
            advanceTimeBy(500)
            frame(scene)
            assertFalse(presented.busy)
            assertNull(presented.error)
            assertEquals(MediaKind.NOVEL, presented.kind)
        } finally {
            scene.close()
        }
    }

    @Test
    fun readerPaletteCoversPageContentAndSheetModeThenRestoresAppScope() = runTest {
        val background = mutableStateOf(ReaderBackground.DARK)
        var readerDark = false
        var outerDark = true
        var foreground = eviloColorScheme(false).onBackground
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                ReaderPageSurface(background.value) {
                    readerDark = LocalEviloDarkTheme.current
                    foreground = LocalContentColor.current
                    assertEquals(eviloColorScheme(readerDark).surfaceContainer, MaterialTheme.colorScheme.surfaceContainer)
                    assertEquals(eviloColorScheme(readerDark).onSurface, MaterialTheme.colorScheme.onSurface)
                }
                outerDark = LocalEviloDarkTheme.current
            }
        }
        try {
            frame(scene)
            assertTrue(readerDark)
            assertEquals(eviloColorScheme(true).onBackground, foreground)
            assertFalse(outerDark)
            background.value = ReaderBackground.LIGHT
            frame(scene)
            assertFalse(readerDark)
            assertEquals(eviloColorScheme(false).onBackground, foreground)
            background.value = ReaderBackground.THEME
            frame(scene)
            assertFalse(readerDark)
            assertFalse(outerDark)
        } finally { scene.close() }
    }

    @Test
    fun rootModeFollowsExistingActiveReaderFlowAndIgnoresOutgoingRegistrations() = runTest {
        fun session() = object : MediaSourceSession {
            override val source: MediaSource get() = error("Not used by theme ownership")
            override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest = error("Not used")
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("Not used")
            override fun externalStreamUrl(stream: MediaStream): String = error("Not used")
            override suspend fun close() = Unit
        }
        val activeSession = session()
        val chapter = MediaChapter(MediaId("test.plugin", MediaKind.MANGA, "work"), "chapter", "Chapter", "https://media.example/chapter")
        val reader = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.READER,
            chapters = listOf(chapter), chapterIndex = 0)
        val flow = MutableStateFlow(reader)
        val connected = MutableStateFlow(true)
        val active = ReaderThemeRegistration("source:plugin", activeSession, MediaKind.MANGA, flow, connected)
        val stale = ReaderThemeRegistration(active.installationKey, session(), MediaKind.MANGA,
            MutableStateFlow(reader), MutableStateFlow(true))
        val owner = ReaderThemeOwner()
        owner.register(active)
        owner.register(stale)
        val home = mutableStateOf(PluginHomeState(pages = listOf(HomePage.PluginBrowser(active.installationKey)),
            connection = PluginConnectionState(active = ActivePlugin(active.installationKey, activeSession))))
        var dark = false
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            dark = readerSystemBarsDark(owner, home.value, ReaderBackground.DARK, appDark = false)
        }
        try {
            frame(scene)
            assertTrue(dark)
            flow.value = reader.copy(page = MediaBrowserPage.DETAILS)
            frame(scene)
            assertFalse(dark)
            flow.value = reader
            frame(scene)
            assertTrue(dark)
            connected.value = false
            frame(scene)
            assertFalse(dark)
            connected.value = true
            home.value = home.value.copy(pages = emptyList())
            frame(scene)
            assertFalse(dark)
            home.value = home.value.copy(pages = listOf(HomePage.PluginBrowser(active.installationKey)))
            frame(scene)
            assertTrue(dark)
            owner.unregister(active)
            frame(scene)
            assertFalse(dark)
        } finally { scene.close() }
    }

    @Test
    fun offlineThemeOwnerMatchesTheWorkAndRestoresAppModeOnReturn() = runTest {
        val id = MediaId("test.plugin", MediaKind.MANGA, "offline-work")
        val key = crow.evilo.feature.library.MediaLibraryWorkKey("local", id, "b".repeat(64))
        val session = object : MediaSourceSession {
            override val verifiedPublisherId = key.publisherId
            override val source: MediaSource get() = error("Theme ownership must not load a plugin")
            override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest = error("Not used")
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("Not used")
            override fun externalStreamUrl(stream: MediaStream): String = error("Not used")
            override suspend fun close() = Unit
        }
        val state = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.READER,
            selectedItem = crow.evilo.model.MediaItem(id, "Offline", "https://example.invalid/work"),
            chapters = listOf(MediaChapter(id, "first", "First", "https://example.invalid/first")), chapterIndex = 0)
        val connected = MutableStateFlow(true)
        val registration = ReaderThemeRegistration("local:test.plugin", session, MediaKind.MANGA, MutableStateFlow(state), connected)
        val owner = ReaderThemeOwner()
        owner.register(registration)
        owner.register(ReaderThemeRegistration(registration.installationKey, session, MediaKind.MANGA,
            MutableStateFlow(state.copy(selectedItem = state.selectedItem!!.copy(id = id.copy(value = "another-work")))), MutableStateFlow(true)))
        val home = mutableStateOf(PluginHomeState(pages = listOf(HomePage.Downloads, HomePage.OfflineBrowser(key))))
        var dark = false
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            dark = readerSystemBarsDark(owner, home.value, ReaderBackground.DARK, appDark = false)
        }
        try {
            frame(scene)
            kotlin.test.assertSame(registration, owner.current(home.value))
            assertTrue(dark)
            connected.value = false
            frame(scene)
            assertFalse(dark)
            connected.value = true
            home.value = home.value.copy(pages = listOf(HomePage.Downloads))
            frame(scene)
            assertFalse(dark)
        } finally { scene.close() }
    }

    @Test
    fun readerFooterAvoidsSafeBottomOnceAndShrinksAfterParentConsumesIme() = runTest {
        val keyboard = mutableStateOf(false)
        val bottom = WindowInsets(bottom = 24)
        var barHeight = -1
        var parentHeight = -1
        val scene = ImageComposeScene(100, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                EviloTheme(darkTheme = false) {
                    // Measure the parent including its IME padding, not its padded content.
                    Box(Modifier.onGloballyPositioned { parentHeight = it.size.height }
                        .windowInsetsPadding(WindowInsets(bottom = if (keyboard.value) 100 else 0))) {
                        ReaderBottomBar(!keyboard.value,
                            modifier = Modifier.onGloballyPositioned { barHeight = it.size.height }, insets = bottom) {
                            Box(Modifier.fillMaxWidth().height(48.dp))
                        }
                    }
                }
            }
        }
        try {
            frame(scene)
            assertEquals(72, barHeight)
            assertEquals(72, parentHeight)
            keyboard.value = true
            repeat(40) { advanceTimeBy(16); frame(scene) }
            assertEquals(0, barHeight)
            assertEquals(100, parentHeight)
            keyboard.value = false
            repeat(40) { advanceTimeBy(16); frame(scene) }
            assertEquals(72, barHeight)
            assertEquals(72, parentHeight)
        } finally { scene.close() }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
    }
}
