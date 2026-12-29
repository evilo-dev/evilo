@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import crow.evilo.app.EviloImages
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.font.EviloFont
import crow.evilo.font.FontFiles
import crow.evilo.font.FontLoader
import crow.evilo.font.FontSettingsStore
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
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ReaderPageJumpScreenSceneTest {
    @Test
    fun mangaReaderJumpsToPageInPagedAndContinuousModesAndDismissalsKeepPosition() = runTest {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val imageSettings = ImageSettingsStore(preferences, backgroundScope)
        val fontTransport = transport()
        val fonts = FontSettingsStore(preferences, NoFontFiles, NoFontLoader, fontTransport, backgroundScope)
        val experience = ReaderExperienceStore(preferences, backgroundScope, library = MemoryMediaLibraryStore())
        val imageTransport = transport()
        val eviloImages = EviloImages(coil3.PlatformContext.INSTANCE, imageTransport)
        val publisher = "c".repeat(64)
        val session = FakeMangaSession(publisher)
        val sessionImages = eviloImages.sessionImages(session)
        val itemId = MediaId("manga.plugin", MediaKind.MANGA, "screen-jump")
        val item = MediaItem(itemId, "Jump Manga", "https://example.invalid/screen-jump")
        val chapter = MediaChapter(itemId, "ch-1", "Chapter 1", "https://example.invalid/screen-jump/1")
        val content = MediaContent(images = List(12) { index -> Page(index, "https://example.invalid/p$index.png") })
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = listOf(chapter),
            chapterIndex = 0,
            content = content,
        )
        val container = koinApplication {
            modules(module {
                single { imageSettings }
                single { fonts }
            })
        }
        try {
            for (layout in listOf(ReaderLayout.PAGED, ReaderLayout.CONTINUOUS)) {
                val settings = ReaderSettings(
                    layout = layout,
                    direction = ReaderDirection.LEFT_TO_RIGHT,
                    fit = ReaderFit.PAGE,
                    pageGapDp = 0,
                )
                val toasts = EviloToastState()
                val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
                    KoinIsolatedContext(container) {
                        CompositionLocalProvider(
                            LocalEviloToastState provides toasts,
                            LocalDensity provides Density(1f, 1.6f),
                        ) {
                            EviloTheme(darkTheme = false) {
                                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                    ReaderScreen(
                                        state = state,
                                        session = session,
                                        images = sessionImages,
                                        settings = settings,
                                        onChapter = {},
                                        onBack = {},
                                        onClose = {},
                                        onSettings = {},
                                        onPluginDetails = null,
                                        onRetry = {},
                                        verifiedWork = null,
                                        experienceStore = experience,
                                        guideEnabled = false,
                                    )
                                }
                            }
                        }
                    }
                }
                try {
                    settle(scene)
                    clickDescription(scene, "Show reader controls")
                    settle(scene)
                    assertTrue(hasText(scene, "Page 1 / 12"), "$layout should start on page 1.")
                    clickDescription(scene, "Jump to page")
                    settle(scene)
                    assertTrue(hasText(scene, "Current page 1 of 12"), "$layout dialog must show current/total pages.")
                    setInput(scene, "9")
                    settle(scene)
                    clickText(scene, "Jump")
                    settle(scene)
                    assertTrue(hasText(scene, "Page 9 / 12"), "$layout jump should land on page 9.")
                    capture(scene, "reader-page-jump-screen-${layout.name.lowercase()}-360")

                    clickDescription(scene, "Jump to page")
                    settle(scene)
                    setInput(scene, "4")
                    settle(scene)
                    clickText(scene, "Cancel")
                    settle(scene)
                    assertTrue(hasText(scene, "Page 9 / 12"), "$layout cancel must keep position.")
                    assertTrue(!hasText(scene, "Current page 9 of 12"))

                    clickDescription(scene, "Jump to page")
                    settle(scene)
                    setInput(scene, "4")
                    settle(scene)
                    scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
                    settle(scene)
                    assertTrue(hasText(scene, "Page 9 / 12"), "$layout Escape must keep position.")
                    assertTrue(!hasText(scene, "Current page 9 of 12"))

                    clickDescription(scene, "Jump to page")
                    settle(scene)
                    setInput(scene, "2")
                    settle(scene)
                    clickText(scene, "Jump")
                    settle(scene)
                    assertTrue(hasText(scene, "Page 2 / 12"), "$layout second jump should land on page 2.")
                    clickDescription(scene, "Jump to page")
                    settle(scene)
                    setInput(scene, "12")
                    settle(scene)
                    clickText(scene, "Jump")
                    settle(scene)
                    assertTrue(hasText(scene, "Page 12 / 12"), "$layout jump should reach the last page.")
                } finally {
                    scene.close()
                }
            }
        } finally {
            eviloImages.close()
            fonts.close()
            experience.close()
            imageSettings.close()
            imageTransport.close()
            fontTransport.close()
            container.close()
        }
    }

    private fun TestScope.transport(): BoundedHttpTransport {
        val engine = MockEngine { error("This scene must not use the network.") }
        engine.config.dispatcher = backgroundScope.coroutineContext[kotlin.coroutines.ContinuationInterceptor]
            as? kotlinx.coroutines.CoroutineDispatcher ?: error("No test dispatcher.")
        return BoundedHttpTransport(HttpClient(engine), requestTimeoutMillis = 0)
    }

    private class FakeMangaSession(private val publisher: String) : MediaSourceSession {
        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("manga.plugin", "Manga", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }

    private object NoFontFiles : FontFiles {
        override suspend fun read(font: EviloFont): ByteArray? = null
        override suspend fun write(font: EviloFont, bytes: ByteArray) = Unit
    }

    private object NoFontLoader : FontLoader {
        override suspend fun prepare(font: EviloFont, bytes: ByteArray) = Unit
    }

    private fun TestScope.clickDescription(scene: ImageComposeScene, description: String) {
        val node = nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }
        node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        settle(scene)
    }

    private fun TestScope.clickText(scene: ImageComposeScene, label: String) {
        val node = nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }
        node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        settle(scene)
    }

    private fun setInput(scene: ImageComposeScene, value: String) {
        val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
        field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(value))
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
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
