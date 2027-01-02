@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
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
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class)
class ReaderPageJumpNovelScreenSceneTest {
    @Test
    fun novelReaderJumpsToPageInPagedAndContinuousModes() = runTest {
        withNovelScreens { scene, layout, _ ->
            jumpToMiddle(scene, layout)
            capture(scene, "reader-page-jump-novel-screen-${layout.name.lowercase()}-360")
        }
    }

    @Test
    fun translatingAndTogglingReflowWithoutChangingTheSavedSourcePoint() = runTest {
        val device = TestDevice()
        val script = mutableStateOf(ChineseScript.ORIGINAL)
        withNovelScreens(device, { script.value }) { scene, layout, savedPosition ->
            val original = jumpToMiddle(scene, layout)
            val sourceOffset = checkNotNull(savedPosition())
            assertTrue(sourceOffset > 0)
            val prefix = "novel-${layout.name.lowercase()}-360"
            capture(scene, "$prefix-controls")
            val opened = device.opened
            clickDescription(scene, "Translation options")
            assertEquals(opened, device.opened, "Opening the dialog is not consent to translate")
            capture(scene, "$prefix-dialog")
            device.pause = true
            clickText(scene, "Translate chapter")
            assertTrue(hasText(scene, "Translating · 0 / 24"))
            capture(scene, "$prefix-cancel")
            clickText(scene, "Stop translation")
            assertEquals(opened + 1, device.closed)
            assertEquals(original, positionLabel(scene))
            assertEquals(sourceOffset, savedPosition())

            device.pause = false
            clickDescription(scene, "Translation options")
            clickText(scene, "Translate chapter")
            assertEquals(opened + 2, device.closed)
            clickDescription(scene, "Show reader controls")
            val translated = positionLabel(scene)
            assertTrue(!translated.startsWith("Page 1 / ") && translated != original, "$original -> $translated")
            assertTrue(hasText(scene, "Translation"))
            // A script switch can leave non-Chinese text byte-identical. Controls must still have a page count.
            script.value = if (script.value == ChineseScript.ORIGINAL) ChineseScript.TRADITIONAL else ChineseScript.ORIGINAL
            settle(scene)
            assertEquals(translated, positionLabel(scene))
            assertEquals(sourceOffset, savedPosition(), "Translation page indices must not overwrite source offsets")
            capture(scene, "$prefix-translated")

            clickDescription(scene, "Translation options")
            clickText(scene, "Show original")
            clickDescription(scene, "Show reader controls")
            assertEquals(original, positionLabel(scene))
            assertEquals(sourceOffset, savedPosition())
            clickDescription(scene, "Translation options")
            clickText(scene, "Show translation")
            clickDescription(scene, "Show reader controls")
            assertEquals(translated, positionLabel(scene))
            assertEquals(opened + 2, device.opened, "Switching should reuse the result, not send the chapter again")
            clickDescription(scene, "Jump to page")
            setInput(scene, "1")
            settle(scene)
            clickText(scene, "Jump")
            assertTrue(positionLabel(scene).startsWith("Page 1 / "))
            assertEquals(0, savedPosition(), "Moving through translated text should save an original character")
        }
    }

    @Test
    fun onlyChapterChangesInTheSameSessionRetainProviderOptions() = runTest {
        val id = MediaId("novel.plugin", MediaKind.NOVEL, "work")
        val book = MediaItem(id, "Book", "https://example.invalid/work")
        val session = FakeNovelSession()
        val state = mutableStateOf(MediaBrowserState(kind = MediaKind.NOVEL, page = MediaBrowserPage.READER,
            selectedItem = book, chapters = List(2) { MediaChapter(id, "$it", "Part $it", "https://example.invalid/$it") },
            chapterIndex = 0))
        var options: TranslationOptions? = null
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            options = rememberTranslationOptions(state.value, session, "installation")
        }
        try {
            settle(scene)
            val original = checkNotNull(options)
            original.editEndpoint("https://example.invalid/translate")
            original.key = "test-only"
            state.value = state.value.copy(chapterIndex = 1)
            settle(scene)
            assertTrue(options === original)
            state.value = state.value.copy(accountGeneration = 2L)
            settle(scene)
            assertEquals("", checkNotNull(options).key)
            assertEquals("", checkNotNull(options).endpoint)
            state.value = state.value.copy(page = MediaBrowserPage.DETAILS)
            settle(scene)
            assertEquals(null, options)
        } finally { scene.close() }
    }

    @Test
    fun manualTranslationRequiresConsentAndRetainsOnlyCurrentEndpointAndResult() = runTest {
        val options = TranslationOptions("Português (Brasil)", useDevice = false)
        assertEquals("pt", options.source)
        assertEquals("ru", TranslationOptions("Russian", false).source)
        assertEquals("ja", TranslationOptions("ja-JP", false).source)
        assertEquals("auto", TranslationOptions("Unknown", false).source)
        val serviceAddress = "https://example.invalid/translate"
        var sent = 0
        val service = TranslationService { endpoint, source, target, key ->
            assertEquals(serviceAddress, endpoint)
            assertEquals("pt-BR", source)
            assertEquals("zh", target)
            assertEquals("", key, "Editing an endpoint must clear the old key")
            TextTranslator { batch ->
                assertEquals(listOf("Sample"), batch)
                if (++sent == 1) throw TranslationException(TranslationFailure.ACCESS)
                listOf("Example output")
            }
        }
        val visible = mutableStateOf(true)
        var result: TranslatedChapter? = null
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalTranslationService provides service, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    if (visible.value) NovelTranslationDialog(options, "Sample", false, false,
                        onDismiss = { visible.value = false }, onSwitch = { error("No previous translation") },
                        onTranslated = { result = it; visible.value = false })
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "novel-custom-360")
            setInput(scene, "http://example.invalid/translate")
            settle(scene)
            val action = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Translate chapter" } == true
            }
            assertTrue(action.config.getOrNull(SemanticsProperties.Disabled) != null)
            assertEquals(0, sent)
            options.editEndpoint("https://another.invalid/translate")
            options.key = "test-only"
            settle(scene)
            setInput(scene, serviceAddress)
            settle(scene)
            assertEquals("", options.key)
            clickDescription(scene, "From")
            clickText(scene, "Other language code")
            setInput(scene, "pt")
            settle(scene)
            setInput(scene, "pt-BR")
            settle(scene)
            assertEquals("pt-BR", options.source)
            assertEquals(0, sent)
            clickText(scene, "Translate chapter")
            assertTrue(hasText(scene, "The service rejected this request. Check the key and permissions."))
            assertEquals(null, result)
            capture(scene, "novel-custom-rejected-360")
            clickText(scene, "Retry translation")
            assertEquals(2, sent)
            assertEquals("Example output", result?.text)
        } finally { scene.close() }
    }

    private class TestDevice : DeviceTranslation {
        var opened = 0
        var closed = 0
        var pause = false
        override fun create(source: String, target: String): LocalTextTranslator {
            assertEquals("en", source)
            assertEquals("zh", target)
            opened++
            return object : LocalTextTranslator {
                override suspend fun translate(paragraphs: List<String>): List<String> {
                    if (pause) awaitCancellation()
                    return paragraphs.map { it.substringBefore(':') + ": A much shorter line for the translated text." }
                }
                override fun close() { closed++ }
            }
        }
    }

    private fun TestScope.jumpToMiddle(scene: ImageComposeScene, layout: ReaderLayout): String {
        clickDescription(scene, "Show reader controls")
        val initial = positionLabel(scene)
        val total = Regex("Page \\d+ / (\\d+)").find(initial)!!.groupValues[1].toInt()
        assertTrue(total >= 4, "$layout needs multiple text pages; got $total: $initial")
        val target = (total / 2).coerceAtLeast(2)
        clickDescription(scene, "Jump to page")
        assertTrue(hasText(scene, "Current page 1 of $total"))
        setInput(scene, target.toString())
        settle(scene)
        clickText(scene, "Jump")
        val jumped = positionLabel(scene)
        assertTrue(jumped.startsWith("Page $target / $total · "),
            "$layout jump must report page $target of $total; got $jumped")
        return jumped
    }

    private suspend fun TestScope.withNovelScreens(
        device: DeviceTranslation? = null,
        script: () -> ChineseScript = { ChineseScript.ORIGINAL },
        checkScene: suspend TestScope.(ImageComposeScene, ReaderLayout, suspend () -> Int?) -> Unit,
    ) {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences(readerGuide = ReaderGuideState(READER_GUIDE_VERSION))))
        val imageSettings = ImageSettingsStore(preferences, backgroundScope)
        val fontTransport = transport()
        val fonts = FontSettingsStore(preferences, NoFontFiles, NoFontLoader, fontTransport, backgroundScope)
        val experience = ReaderExperienceStore(preferences, backgroundScope, library = MemoryMediaLibraryStore())
        val imageTransport = transport()
        val eviloImages = EviloImages(PlatformContext.INSTANCE, imageTransport)
        val session = FakeNovelSession()
        val sessionImages = eviloImages.sessionImages(session)
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "screen-novel-jump")
        val item = MediaItem(itemId, "Jump Novel", "https://example.invalid/screen-novel-jump")
        val chapter = MediaChapter(itemId, "ch-1", "Chapter 1", "https://example.invalid/screen-novel-jump/1")
        val text = buildString {
            repeat(24) { index ->
                append("Paragraph $index: The reader can jump directly to a measured page in either layout. ".repeat(if (device == null) 6 else 4))
                append("\n\n")
            }
        }
        val state = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = listOf(chapter),
            chapterIndex = 0,
            content = MediaContent(text = text),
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
                    direction = ReaderDirection.VERTICAL,
                    textSizeSp = 18,
                    textMarginDp = 16,
                    paragraphSpacingDp = 8,
                )
                val toasts = EviloToastState()
                val key = MediaLibraryWorkKey("source-${layout.name.lowercase()}", itemId, session.verifiedPublisherId)
                val work = MediaLibraryWorkSnapshot(key, item.title, emptyList())
                val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
                    KoinIsolatedContext(container) {
                        CompositionLocalProvider(
                            LocalDeviceTranslation provides device,
                            LocalEviloToastState provides toasts,
                            LocalDensity provides Density(1f, 1.6f),
                        ) {
                            EviloTheme(darkTheme = device != null && layout == ReaderLayout.CONTINUOUS,
                                appearance = crow.evilo.appearance.AppearanceSettings(chineseScript = script())) {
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
                                        verifiedWork = work.takeIf { device != null },
                                        experienceStore = experience,
                                        guideEnabled = device != null,
                                        translationOptions = rememberTranslationOptions(state, session, ""),
                                    )
                                }
                            }
                        }
                    }
                }
                try {
                    settle(scene)
                    checkScene(scene, layout) { experience.loadLibraryPosition(key)?.textCharacter }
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

    private fun positionLabel(scene: ImageComposeScene): String =
        nodes(scene).mapNotNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull { it.text.startsWith("Page ") }?.text
        }.firstOrNull { Regex("Page \\d+ / \\d+ · \\d+%").matches(it) }
            ?: error("Missing page position label: ${nodes(scene).flatMap { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            }}")

    private fun TestScope.transport(): BoundedHttpTransport {
        val engine = MockEngine { error("This scene must not use the network.") }
        engine.config.dispatcher = backgroundScope.coroutineContext[kotlin.coroutines.ContinuationInterceptor]
            as? kotlinx.coroutines.CoroutineDispatcher ?: error("No test dispatcher.")
        return BoundedHttpTransport(HttpClient(engine), requestTimeoutMillis = 0)
    }

    private class FakeNovelSession : MediaSourceSession {
        override val verifiedPublisherId: String = "d".repeat(64)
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
        repeat(40) {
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
