package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryStore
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class ChapterReadUiSceneTest {
    @Test
    fun detailsReadStateIsVisibleAccessibleAndTogglesOnlyTheChosenChapter() = runTest {
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKeyFor("details-work"), "ch-2", true)
        val fixture = DetailsFixture(this, library, workId = "details-work")
        try {
            settle(fixture.scene)
            val first = toggle(fixture.scene, "Mark First as read")
            val second = toggle(fixture.scene, "Mark Second as unread")
            val third = toggle(fixture.scene, "Mark Third as read")
            assertEquals(ToggleableState.Off, first.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unread", first.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(ToggleableState.On, second.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Read", second.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(1, textCount(fixture.scene, "Read"), "Only the read chapter displays the Read label.")
            assertTouchTargets(listOf(first, second, third), 360f)

            val actions = fixture.scene.let { scene ->
                nodes(scene).filter { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { description ->
                            description == "Delete chapter" || description == "Download chapter" ||
                                description.startsWith("Bookmark ") || description.startsWith("Mark ")
                        } == true
                }
            }
            assertTrue(actions.size >= 9, "Each chapter shows download/bookmark/read actions; got ${actions.size}.")
            actions.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "Chapter action needs a 48dp touch target at large text: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "Chapter action must stay inside 360dp: $bounds")
            }
            for (i in actions.indices) for (j in i + 1 until actions.size) {
                val a = actions[i].boundsInRoot
                val b = actions[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Chapter actions must not overlap at 360dp large text: $a / $b",
                )
            }
            capture(fixture.scene, "media-details-read-state-360")

            tap(fixture.scene, first.boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(fixture.workKey).first())
            assertEquals(ToggleableState.On, toggle(fixture.scene, "Mark First as unread")
                .config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(2, textCount(fixture.scene, "Read"))
            assertTrue(fixture.opened.isEmpty(), "Toggling read state must not open the chapter.")

            tap(fixture.scene, toggle(fixture.scene, "Mark Second as unread").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(setOf("ch-1"), library.chapterReads(fixture.workKey).first())
            assertEquals("Mark Second as read",
                toggle(fixture.scene, "Mark Second as read").config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            assertEquals(ToggleableState.Off, toggle(fixture.scene, "Mark Second as read")
                .config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(1, textCount(fixture.scene, "Read"))
            assertFalse(library.chapterRead(fixture.workKey, "ch-3").first())

            val thirdRow = nodes(fixture.scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Third" } == true
            }
            tap(fixture.scene, thirdRow.boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf(2), fixture.opened, "Normal chapter rows still open the selected chapter once.")
            assertEquals(setOf("ch-1"), library.chapterReads(fixture.workKey).first(),
                "Opening a chapter must not mark it read.")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun detailsReadToggleFailureRollsBackAndShowsError() = runTest {
        val delegate = MemoryMediaLibraryStore()
        val store = FailingReadStore(delegate)
        val fixture = DetailsFixture(this, store, workId = "details-failure", chapterCount = 2)
        try {
            settle(fixture.scene)
            val before = toggle(fixture.scene, "Mark First as read")
            tap(fixture.scene, before.boundsInRoot.center)
            settle(fixture.scene)
            assertFalse(delegate.chapterRead(fixture.workKey, "ch-1").first())
            val reverted = toggle(fixture.scene, "Mark First as read")
            assertEquals(ToggleableState.Off, reverted.config.getOrNull(SemanticsProperties.ToggleableState))
            assertNull(reverted.config.getOrNull(SemanticsProperties.Disabled),
                "A failed toggle must become enabled again for retry.")
            val toast = assertNotNull(fixture.toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter read status could not be changed. Try again.", toast.message)

            store.fail = false
            tap(fixture.scene, reverted.boundsInRoot.center)
            settle(fixture.scene)
            assertTrue(delegate.chapterRead(fixture.workKey, "ch-1").first())
            assertEquals(ToggleableState.On, toggle(fixture.scene, "Mark First as unread")
                .config.getOrNull(SemanticsProperties.ToggleableState))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun chapterPickerShowsReadStateAndTogglesWithoutSelectingTheChapter() = runTest {
        val chapters = sampleChapters(MediaId("demo.plugin", MediaKind.NOVEL, "picker-read"), "picker-read")
        val workKey = workKeyFor("picker-read", MediaKind.NOVEL)
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKey, "ch-2", true)
        val selected = mutableListOf<Int>()
        var dismissed = 0
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState(), LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(MediaId("demo.plugin", MediaKind.NOVEL, "picker-read"),
                                    "Picker Novel", "https://example.invalid/picker-read"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = { selected += it },
                            onDismiss = { dismissed++ },
                            library = library,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "Chapter 1 · Unread"))
            assertTrue(hasText(scene, "Chapter 2 · Read"))
            assertTrue(hasText(scene, "Chapter 3 · Unread"))
            val first = toggle(scene, "Mark First as read")
            val second = toggle(scene, "Mark Second as unread")
            val third = toggle(scene, "Mark Third as read")
            assertEquals(ToggleableState.Off, first.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unread", first.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(ToggleableState.On, second.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Read", second.config.getOrNull(SemanticsProperties.StateDescription))
            assertTouchTargets(listOf(first, second, third), 360f)
            capture(scene, "chapter-picker-read-state-360")

            tap(scene, first.boundsInRoot.center)
            settle(scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(workKey).first())
            assertTrue(selected.isEmpty(), "Toggling read state must not select or dismiss the chapter sheet.")
            assertEquals(0, dismissed)
            assertTrue(hasText(scene, "Chapter 1 · Read"))
            assertFalse(hasText(scene, "Chapter 1 · Unread"))
            assertEquals("Mark First as unread",
                toggle(scene, "Mark First as unread").config.getOrNull(SemanticsProperties.ContentDescription)?.single())

            val thirdRow = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Third" } == true
            }
            tap(scene, thirdRow.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(2), selected)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(workKey).first(),
                "Selecting a chapter must not mark it read.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun chapterPickerReadToggleFailureRollsBackAndShowsError() = runTest {
        val chapters = sampleChapters(MediaId("demo.plugin", MediaKind.NOVEL, "picker-failure"), "picker-failure")
        val workKey = workKeyFor("picker-failure", MediaKind.NOVEL)
        val delegate = MemoryMediaLibraryStore()
        val store = FailingReadStore(delegate)
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(MediaId("demo.plugin", MediaKind.NOVEL, "picker-failure"),
                                    "Picker Failure", "https://example.invalid/picker-failure"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = {},
                            onDismiss = {},
                            library = store,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val first = toggle(scene, "Mark First as read")
            tap(scene, first.boundsInRoot.center)
            settle(scene)
            assertFalse(delegate.chapterRead(workKey, "ch-1").first())
            val reverted = toggle(scene, "Mark First as read")
            assertEquals(ToggleableState.Off, reverted.config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(hasText(scene, "Chapter 1 · Unread"))
            assertNull(reverted.config.getOrNull(SemanticsProperties.Disabled))
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter read status could not be changed. Try again.", toast.message)

            store.fail = false
            tap(scene, reverted.boundsInRoot.center)
            settle(scene)
            assertTrue(delegate.chapterRead(workKey, "ch-1").first())
            assertTrue(hasText(scene, "Chapter 1 · Read"))
        } finally {
            scene.close()
        }
    }

    private class FailingReadStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        var fail = true
        override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
            if (fail) error("Simulated chapter read write failure.")
            delegate.setChapterRead(key, chapterId, read)
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    private class DetailsFixture(
        scope: TestScope,
        private val library: MediaLibraryStore,
        workId: String,
        chapterCount: Int = 3,
    ) {
        private val itemId = MediaId("demo.plugin", MediaKind.MANGA, workId)
        private val item = MediaItem(itemId, "Read Manga", "https://example.invalid/$workId")
        val chapters = sampleChapters(itemId, workId, chapterCount)
        private val publisher = "f".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, publisher)
        private val work = MediaLibraryWorkSnapshot(workKey, "Read Manga", listOf("Hana Sato"))
        val opened = mutableListOf<Int>()
        val toasts = EviloToastState()
        private val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), scope.backgroundScope)
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        private val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val session = PickerSession(publisher)
        private val sessionImages = images.sessionImages(session)
        val scene = ImageComposeScene(360, 1100, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = MediaBrowserState(
                                    kind = MediaKind.MANGA,
                                    page = MediaBrowserPage.DETAILS,
                                    selectedItem = item,
                                    chapters = chapters,
                                    chapterIndex = 0,
                                    detailsLoaded = true,
                                ),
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
                                library = library,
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

        suspend fun close() {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private class PickerSession(private val pub: String) : MediaSourceSession {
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

    private fun toggle(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun textCount(scene: ImageComposeScene, text: String): Int = nodes(scene).count { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(controls: List<SemanticsNode>, width: Float) {
        controls.forEach { node ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Read toggle needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= width + 0.5f,
                "Read toggle must stay inside ${width.toInt()}dp: $bounds")
        }
        for (i in controls.indices) for (j in i + 1 until controls.size) {
            val a = controls[i].boundsInRoot
            val b = controls[j].boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "Read toggles must not overlap: $a / $b",
            )
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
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

private fun workKeyFor(id: String, kind: MediaKind = MediaKind.MANGA): MediaLibraryWorkKey =
    MediaLibraryWorkKey("src", MediaId("demo.plugin", kind, id), "f".repeat(64))

private fun sampleChapters(itemId: MediaId, workId: String, count: Int = 3): List<MediaChapter> {
    val titles = listOf("First", "Second", "Third")
    return List(count) { index ->
        MediaChapter(itemId, "ch-${index + 1}", titles.getOrElse(index) { "Chapter ${index + 1}" },
            "https://example.invalid/$workId/${index + 1}", number = (index + 1).toDouble())
    }
}
