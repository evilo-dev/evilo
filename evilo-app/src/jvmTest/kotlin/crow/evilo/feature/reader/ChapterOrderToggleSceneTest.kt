package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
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
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class ChapterOrderToggleSceneTest {
    @Test
    fun chapterPickerToggleMatchesCompactActionHeightAndReversesChapters() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "book-1")
        val item = MediaItem(itemId, "Starlight Novel", "https://example.invalid/book-1")
        val chapters = sampleChapters(itemId)
        val state = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 0,
        )
        var dismissed = 0
        val scene = ImageComposeScene(360, 820, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ReaderChapterPicker(state, onSelect = {}, onDismiss = { dismissed++ })
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton },
                "Read-status filter must stay hidden without a validated work and library.")
            val toggle = button(scene, "Oldest first")
            val cancel = button(scene, "Cancel")
            assertTrue(toggle.boundsInRoot.width >= 47.5f && toggle.boundsInRoot.height >= 47.5f,
                "The compact sort action keeps a 48dp touch target: ${toggle.boundsInRoot}")
            assertTrue(cancel.boundsInRoot.height >= 47.5f, "Cancel needs a 48dp touch target: ${cancel.boundsInRoot}")
            assertTrue(cancel.boundsInRoot.left >= -0.5f && cancel.boundsInRoot.right <= 360.5f)
            assertTrue(hasText(scene, "First") && hasText(scene, "Third"))
            assertTrue(textTop(scene, "First") < textTop(scene, "Third"))
            val firstRow = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "First" } == true
            }
            assertEquals(Role.Button, firstRow.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Open chapter", firstRow.config.getOrNull(SemanticsActions.OnClick)?.label)
            capture(scene, "chapter-picker-asc-360")

            tap(scene, toggle)
            settle(scene)
            assertNotNull(buttonOrNull(scene, "Newest first"))
            assertTrue(textTop(scene, "Third") < textTop(scene, "First"),
                "Reversing order must reverse the visible chapter list.")
            capture(scene, "chapter-picker-desc-360")
            tap(scene, button(scene, "Cancel"))
            settle(scene)
            assertEquals(1, dismissed, "Cancel must dismiss once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun chapterPickerFilterEmptyClearSharesCompactPillAndRestoresChapters() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "book-filter")
        val item = MediaItem(itemId, "Filter Novel", "https://example.invalid/book-filter")
        val state = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = sampleChapters(itemId),
            chapterIndex = 0,
        )
        val scene = ImageComposeScene(360, 820, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ReaderChapterPicker(state, onSelect = {}, onDismiss = {})
                }
            }
        }
        try {
            settle(scene)
            val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(field.config.getOrNull(SemanticsActions.SetText)?.action
                ?.invoke(androidx.compose.ui.text.AnnotatedString("no-such-chapter")) == true)
            settle(scene)
            assertTrue(hasText(scene, "No matching chapters"))
            val clear = button(scene, "Clear filters")
            assertTrue(clear.boundsInRoot.height >= 39.5f,
                "Chapter filter clear must share the compact 40dp action height: ${clear.boundsInRoot}")
            assertTrue(clear.boundsInRoot.left >= -0.5f && clear.boundsInRoot.right <= 360.5f,
                "Chapter filter clear outside 360dp: ${clear.boundsInRoot}")
            capture(scene, "chapter-picker-filter-empty-360")
            tap(scene, clear)
            settle(scene)
            assertTrue(hasText(scene, "First") && hasText(scene, "Third"),
                "Clearing the chapter filter must restore the chapter list once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun mediaDetailsToggleAlignsWithDownloadActionAndDisablesWhileBusy() = checkDetailHeader(360)

    @Test
    fun chapterHeadingAndBothActionsShareTheSameVerticalCenter() = checkDetailHeader(420)

    @Test
    fun wideChapterLabelsKeepThePairBesideTheHeading() = checkDetailHeader(360, FontFamily.Monospace)

    private fun checkDetailHeader(width: Int, fontFamily: FontFamily = FontFamily.Default) = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "work-1")
        val item = MediaItem(itemId, "Starlight Manga", "https://example.invalid/work-1")
        val chapters = sampleChapters(itemId)
        val pub = "a".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Starlight Manga", listOf("Hana Sato"))
        val store = MemoryMediaLibraryStore()
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession(pub)
        val sessionImages = images.sessionImages(session)
        val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), backgroundScope)
        val toasts = EviloToastState()
        var state by mutableStateOf(
            MediaBrowserState(
                kind = MediaKind.MANGA,
                page = MediaBrowserPage.DETAILS,
                selectedItem = item,
                chapters = chapters,
                chapterIndex = 0,
                detailsLoaded = true,
            )
        )
        val scene = ImageComposeScene(width, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false, fontFamily = fontFamily) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = state,
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = {},
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = store,
                                work = work,
                                sourceName = "Demo source",
                                downloadSession = session,
                                downloadManager = downloadManager,
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val toggle = button(scene, "Oldest first")
            val downloadAll = button(scene, "Download all")
            val selectChapters = button(scene, "Select chapters")
            assertTrue(toggle.boundsInRoot.height >= 47.5f && toggle.boundsInRoot.height <= 49f)
            assertTrue(downloadAll.boundsInRoot.height >= 39f)
            assertTrue(selectChapters.boundsInRoot.height >= 39f)
            val search = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(kotlin.math.abs(toggle.boundsInRoot.top - search.boundsInRoot.top) <= 1.5f,
                "Sort must align with its search field, not occupy another tool row.")
            assertTrue(kotlin.math.abs(selectChapters.boundsInRoot.top - downloadAll.boundsInRoot.top) <= 1.5f,
                "The compact selection and download tools must share one row.")
            val heading = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Chapters" } == true
            }.boundsInRoot
            assertTrue(heading.right < downloadAll.boundsInRoot.left, "Header and buttons should fit at ${width}dp")
            val headingSurface = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Heading) != null && node.boundsInRoot.contains(heading.center)
            }.boundsInRoot
            assertEquals(search.boundsInRoot.left, headingSurface.left, 1f, "The heading surface and chapter tools must share a leading edge")
            assertTrue(headingSurface.left < heading.left, "The leading icon belongs inside the heading")
            assertEquals(heading.center.y, selectChapters.boundsInRoot.center.y, 1f)
            assertEquals(heading.center.y, downloadAll.boundsInRoot.center.y, 1f,
                "The chapter heading must center vertically with the actions")
            assertTrue(textTop(scene, "First") < textTop(scene, "Third"))
            if (width == 360) capture(scene, "detail-order-asc-360")

            tap(scene, toggle)
            settle(scene)
            assertNotNull(buttonOrNull(scene, "Newest first"))
            assertTrue(textTop(scene, "Third") < textTop(scene, "First"))
            if (width == 360) capture(scene, "detail-order-desc-360")

            state = state.copy(busy = true)
            settle(scene)
            val disabledToggle = button(scene, "Newest first")
            assertTrue(disabledToggle.config.getOrNull(SemanticsProperties.Disabled) != null)
            assertTrue(button(scene, "Download all").config.getOrNull(SemanticsProperties.Disabled) != null)
            tap(scene, disabledToggle)
            settle(scene)
            assertNotNull(buttonOrNull(scene, "Newest first"))
            assertTrue(textTop(scene, "Third") < textTop(scene, "First"),
                "Disabled busy toggle must not reverse back.")
            if (width == 360) capture(scene, "detail-order-disabled-360")
        } finally {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun downloadSelectionModeUsesSingleCheckboxRowTarget() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "work-select")
        val item = MediaItem(itemId, "Selectable Manga", "https://example.invalid/work-select")
        val chapters = sampleChapters(itemId)
        val pub = "b".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Selectable Manga", listOf("Hana Sato"))
        val opened = mutableListOf<Int>()
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val session = FakeSession(pub)
        val sessionImages = images.sessionImages(session)
        val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), backgroundScope)
        var state by mutableStateOf(
            MediaBrowserState(
                kind = MediaKind.MANGA,
                page = MediaBrowserPage.DETAILS,
                selectedItem = item,
                chapters = chapters,
                chapterIndex = 0,
                detailsLoaded = true,
            )
        )
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = state,
                                images = sessionImages,
                                onChapter = { opened += it },
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = {},
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = work,
                                sourceName = "Demo source",
                                downloadSession = session,
                                downloadManager = downloadManager,
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            tap(scene, button(scene, "Select chapters"))
            settle(scene)
            val rows = chapterSelectionRows(scene)
            assertEquals(3, rows.size, "Each chapter must expose one checkbox row in selection mode.")
            rows.forEach { row ->
                assertEquals(Role.Checkbox, row.config.getOrNull(SemanticsProperties.Role))
                assertEquals(ToggleableState.Off, row.config.getOrNull(SemanticsProperties.ToggleableState))
                assertNoClickableAncestor(row)
            }
            assertTrue(opened.isEmpty())
            capture(scene, "detail-download-selection-360")

            val first = chapterToggle(scene, "First")
            tapAt(scene, Offset(first.boundsInRoot.left + 24f, first.boundsInRoot.center.y))
            settle(scene)
            assertEquals(ToggleableState.On, chapterToggle(scene, "First").config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(ToggleableState.Off, chapterToggle(scene, "Second").config.getOrNull(SemanticsProperties.ToggleableState))

            tap(scene, chapterToggle(scene, "Second"))
            settle(scene)
            assertEquals(ToggleableState.On, chapterToggle(scene, "Second").config.getOrNull(SemanticsProperties.ToggleableState))

            state = state.copy(busy = true)
            settle(scene)
            val busyFirst = chapterToggle(scene, "First")
            assertNotNull(busyFirst.config.getOrNull(SemanticsProperties.Disabled))
            tapAt(scene, Offset(busyFirst.boundsInRoot.left + 24f, busyFirst.boundsInRoot.center.y))
            settle(scene)
            assertEquals(ToggleableState.On, chapterToggle(scene, "First").config.getOrNull(SemanticsProperties.ToggleableState))

            state = state.copy(busy = false)
            settle(scene)
            val firstAgain = chapterToggle(scene, "First")
            tapAt(scene, Offset(firstAgain.boundsInRoot.left + 24f, firstAgain.boundsInRoot.center.y))
            settle(scene)
            assertEquals(ToggleableState.Off, chapterToggle(scene, "First").config.getOrNull(SemanticsProperties.ToggleableState))

            tap(scene, button(scene, "Done"))
            settle(scene)
            assertTrue(chapterSelectionRows(scene).isEmpty(), "Normal mode must not expose chapter selection checkboxes.")
            val normalFirst = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "First" } == true
            }
            assertEquals("Open chapter", normalFirst.config.getOrNull(SemanticsActions.OnClick)?.label)
            tap(scene, normalFirst)
            settle(scene)
            assertEquals(listOf(0), opened, "Normal mode row must still open the chapter.")
        } finally {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun normalChapterRowActionLabelFollowsLocale() = runTest {
        for ((locale, expected) in listOf(
            Locale.US to "Open chapter",
            Locale.SIMPLIFIED_CHINESE to "打开章节",
        )) {
            val previousLocale = Locale.getDefault()
            Locale.setDefault(locale)
            val itemId = MediaId("demo.plugin", MediaKind.MANGA, "work-locale")
            val item = MediaItem(itemId, "Starlight Manga", "https://example.invalid/work-locale")
            val chapters = sampleChapters(itemId)
            val pub = "c".repeat(64)
            val transport = BoundedHttpTransport(HttpClient(MockEngine {
                error("This scene must not request images or network.")
            }) { followRedirects = false }, requestTimeoutMillis = 0)
            val images = EviloImages(PlatformContext.INSTANCE, transport)
            val session = FakeSession(pub)
            val sessionImages = images.sessionImages(session)
            val state = MediaBrowserState(
                kind = MediaKind.MANGA,
                page = MediaBrowserPage.DETAILS,
                selectedItem = item,
                chapters = chapters,
                chapterIndex = 0,
                detailsLoaded = true,
            )
            val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SharedTransitionLayout {
                                MediaDetails(
                                    state = state,
                                    images = sessionImages,
                                    onChapter = {},
                                    pagePadding = 16.dp,
                                    onPluginDetails = null,
                                    onRetry = {},
                                    coverTransitions = this,
                                    shareCovers = false,
                                    configuration = PluginConfiguration(),
                                    onAccess = {},
                                    onAccessInteraction = { _, _ -> },
                                    onInteraction = {},
                                    onResume = {},
                                    library = MemoryMediaLibraryStore(),
                                    work = null,
                                    sourceName = "Demo source",
                                )
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                val row = nodes(scene).single { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "First" } == true
                }
                assertEquals(expected, row.config.getOrNull(SemanticsActions.OnClick)?.label)
                assertEquals(listOf("First"), row.config.getOrNull(SemanticsProperties.ContentDescription))
            } finally {
                scene.close()
                sessionImages.close()
                images.close()
                transport.close()
                Locale.setDefault(previousLocale)
            }
        }
    }

    private fun selectionRows(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox
    }

    private fun chapterSelectionRows(scene: ImageComposeScene): List<SemanticsNode> =
        selectionRows(scene).filter { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it in setOf("First", "Second", "Third") } == true
        }

    private fun chapterToggle(scene: ImageComposeScene, title: String): SemanticsNode =
        chapterSelectionRows(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == title } == true
        }

    private fun assertNoClickableAncestor(node: SemanticsNode) {
        var parent = node.parent
        while (parent != null) {
            assertTrue(parent.config.getOrNull(SemanticsActions.OnClick) == null,
                "Chapter selection checkbox must not be nested in another clickable node.")
            parent = parent.parent
        }
    }

    private fun TestScope.tapAt(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun sampleChapters(itemId: MediaId) = listOf(
        MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1", number = 1.0),
        MediaChapter(itemId, "ch-2", "Second", "https://example.invalid/2", number = 2.0),
        MediaChapter(itemId, "ch-3", "Third", "https://example.invalid/3", number = 3.0),
    )

    private class FakeSession(private val pub: String) : MediaSourceSession {
        override val verifiedPublisherId: String = pub
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA, MediaKind.NOVEL), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun buttonOrNull(scene: ImageComposeScene, label: String): SemanticsNode? = nodes(scene).firstOrNull { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null && (
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(label) } == true ||
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(label) } == true
            )
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        assertNotNull(buttonOrNull(scene, label), "Expected button containing \"$label\".")

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun textTop(scene: ImageComposeScene, text: String): Float =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }.boundsInRoot.top

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
