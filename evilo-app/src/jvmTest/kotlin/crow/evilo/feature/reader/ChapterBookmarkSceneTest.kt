package crow.evilo.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import crow.evilo.feature.library.MediaLibraryBookmark
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.libraryBookmarkFor
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ChapterBookmarkSceneTest {
    @Test
    fun bookmarkTargetRequiresValidatedMangaOrNovelWork() {
        val mangaId = MediaId("demo.plugin", MediaKind.MANGA, "bookmark-target")
        val chapter = MediaChapter(mangaId, "ch-1", "First", "https://example.invalid/1")
        val workKey = MediaLibraryWorkKey("src", mangaId, "f".repeat(64))
        val work = MediaLibraryWorkSnapshot(workKey, "Target Manga", listOf("Hana Sato"))
        val mangaState = MediaBrowserState(kind = MediaKind.MANGA, page = MediaBrowserPage.READER,
            selectedItem = MediaItem(mangaId, "Target Manga", "https://example.invalid/work"),
            chapters = listOf(chapter), chapterIndex = 0)
        assertEquals(work to MediaLibraryChapter("ch-1", "First"), chapterBookmarkTarget(mangaState, work, chapter))
        assertEquals(work to MediaLibraryChapter("ch-1", "First"),
            chapterBookmarkTarget(mangaState.copy(kind = MediaKind.NOVEL), work, chapter))
        assertNull(chapterBookmarkTarget(mangaState, null, chapter))
        assertNull(chapterBookmarkTarget(mangaState.copy(kind = MediaKind.ANIME), work, chapter))

        val otherId = MediaId("demo.plugin", MediaKind.MANGA, "other-work")
        val otherChapter = MediaChapter(otherId, "ch-1", "First", "https://example.invalid/other")
        assertNull(chapterBookmarkTarget(mangaState, work, otherChapter))
    }

    @Test
    fun readerToolbarBookmarkOptimisticallySyncsShelfRollsBackAndPreventsDuplicates() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "bookmark-toolbar")
        val workKey = MediaLibraryWorkKey("src", itemId, "f".repeat(64))
        val work = MediaLibraryWorkSnapshot(workKey, "Bookmark Manga", listOf("Hana Sato"))
        val chapter = MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1", number = 1.0)
        val store = GatedBookmarkStore(MemoryMediaLibraryStore())
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val scope = rememberCoroutineScope()
                        val state = rememberChapterBookmarkState(
                            library = store,
                            work = work,
                            chapter = chapter.libraryBookmarkFor(workKey),
                            chapterTitle = chapter.title,
                            scope = scope,
                            onFailure = { toasts.show("Chapter bookmarks could not be changed. Try again.", error = true) },
                        )
                        ReaderToolbar("Bookmark Manga", chapter.title, true, {}, {}, {}, {},
                            WindowInsets(0, 0, 0, 0), bookmarkState = state)
                    }
                }
            }
        }
        try {
            settle(scene)
            val initial = control(scene, "Bookmark First")
            assertEquals(ToggleableState.Off, initial.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Not bookmarked", initial.config.getOrNull(SemanticsProperties.StateDescription))
            assertNull(store.bookmark(workKey, chapter.id).first())

            val gate = CompletableDeferred<Unit>()
            store.gate = gate
            tap(scene, initial.boundsInRoot.center)
            frame(scene)
            val pending = control(scene, "Remove bookmark for First")
            assertEquals(ToggleableState.On, pending.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Bookmarked", pending.config.getOrNull(SemanticsProperties.StateDescription))
            assertNotNull(pending.config.getOrNull(SemanticsProperties.Disabled),
                "A pending bookmark write must block duplicate taps.")
            assertNull(store.bookmark(workKey, chapter.id).first(),
                "The optimistic state must appear before the store write completes.")
            tap(scene, pending.boundsInRoot.center)
            frame(scene)
            assertEquals(1, store.writes, "Saving must prevent duplicate bookmark writes.")

            gate.complete(Unit)
            settle(scene)
            assertNotNull(store.bookmark(workKey, chapter.id).first(),
                "Completing the bookmark write must persist the chapter bookmark.")
            val saved = control(scene, "Remove bookmark for First")
            assertEquals(ToggleableState.On, saved.config.getOrNull(SemanticsProperties.ToggleableState))
            assertNull(saved.config.getOrNull(SemanticsProperties.Disabled))
            val shelf = store.bookmarks(MediaKind.MANGA, 10, 0).first()
            assertEquals(listOf("ch-1"), shelf.map { it.chapter.id })
            assertEquals("First", shelf.single().chapter.title)

            val failureGate = CompletableDeferred<Unit>()
            store.fail = true
            store.gate = failureGate
            tap(scene, saved.boundsInRoot.center)
            frame(scene)
            assertEquals(ToggleableState.Off,
                control(scene, "Bookmark First").config.getOrNull(SemanticsProperties.ToggleableState),
                "Removal must appear optimistically before the failed write returns.")
            failureGate.complete(Unit)
            settle(scene)
            store.gate = null
            val rolledBack = control(scene, "Remove bookmark for First")
            assertEquals(ToggleableState.On, rolledBack.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Bookmarked", rolledBack.config.getOrNull(SemanticsProperties.StateDescription))
            assertNotNull(store.bookmark(workKey, chapter.id).first(),
                "A failed removal must keep the existing bookmark.")
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter bookmarks could not be changed. Try again.", toast.message)
            assertEquals(2, store.writes)
            assertEquals(listOf("ch-1"), store.bookmarks(MediaKind.MANGA, 10, 0).first().map { it.chapter.id })
        } finally {
            scene.close()
        }
    }

    @Test
    fun chapterSwitchKeepsReaderBookmarkStateIsolated() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "bookmark-switch")
        val workKey = MediaLibraryWorkKey("src", itemId, "f".repeat(64))
        val work = MediaLibraryWorkSnapshot(workKey, "Switch Novel", listOf("Hana Sato"))
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1", number = 1.0),
            MediaChapter(itemId, "ch-2", "Second", "https://example.invalid/2", number = 2.0),
        )
        val store = MemoryMediaLibraryStore()
        var index by mutableStateOf(0)
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val current = chapters[index]
                        val scope = rememberCoroutineScope()
                        val state = rememberChapterBookmarkState(
                            library = store,
                            work = work,
                            chapter = remember(current.id) { current.libraryBookmarkFor(workKey) },
                            chapterTitle = current.title,
                            scope = scope,
                            onFailure = {},
                        )
                        ReaderToolbar("Switch Novel", current.title, true, {}, {}, {}, {},
                            WindowInsets(0, 0, 0, 0), bookmarkState = state)
                    }
                }
            }
        }
        try {
            settle(scene)
            tap(scene, control(scene, "Bookmark First").boundsInRoot.center)
            settle(scene)
            assertNotNull(store.bookmark(workKey, "ch-1").first())
            assertNull(store.bookmark(workKey, "ch-2").first())

            index = 1
            settle(scene)
            val second = control(scene, "Bookmark Second")
            assertEquals(ToggleableState.Off, second.config.getOrNull(SemanticsProperties.ToggleableState),
                "Switching chapters must open the new chapter's own bookmark state.")
            tap(scene, second.boundsInRoot.center)
            settle(scene)
            assertNotNull(store.bookmark(workKey, "ch-2").first())
            assertEquals(setOf("ch-1", "ch-2"),
                store.bookmarks(MediaKind.NOVEL, 10, 0).first().map { it.chapter.id }.toSet())

            index = 0
            settle(scene)
            val firstAgain = control(scene, "Remove bookmark for First")
            assertEquals(ToggleableState.On, firstAgain.config.getOrNull(SemanticsProperties.ToggleableState),
                "Returning to the first chapter must restore its bookmarked state.")
            assertEquals("Bookmarked", firstAgain.config.getOrNull(SemanticsProperties.StateDescription))
        } finally {
            scene.close()
        }
    }

    @Test
    fun readerToolbarBookmarkMeets360TouchLayoutAndRetriesReadFailure() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "bookmark-layout")
        val workKey = MediaLibraryWorkKey("src", itemId, "f".repeat(64))
        val work = MediaLibraryWorkSnapshot(workKey, "Layout Novel", listOf("Hana Sato"))
        val chapter = MediaChapter(itemId, "ch-1", "A Very Long Chapter Title", "https://example.invalid/1")
        val store = FlakyBookmarkReadStore(MemoryMediaLibraryStore())
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val scope = rememberCoroutineScope()
                        val state = rememberChapterBookmarkState(
                            library = store,
                            work = work,
                            chapter = chapter.libraryBookmarkFor(workKey),
                            chapterTitle = chapter.title,
                            scope = scope,
                            onFailure = {},
                        )
                        ReaderToolbar(
                            title = "A Very Long Novel Title That Should Truncate",
                            chapter = chapter.title,
                            visible = true,
                            onBack = {}, onClose = {}, onSettings = {}, onChapters = {},
                            insets = WindowInsets(0, 0, 0, 0),
                            bookmarkState = state,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val retry = control(scene, "Could not load chapter bookmark. Retry")
            assertTouchTarget(retry)
            tap(scene, retry.boundsInRoot.center)
            settle(scene)
            val labels = listOf("Back", "Chapters", "Bookmark A Very Long Chapter Title", "Reader settings", "Close Plugin")
            val controls = labels.map { it to control(scene, it) }
            controls.forEach { (_, node) -> assertTouchTarget(node) }
            for (i in controls.indices) for (j in i + 1 until controls.size) {
                val a = controls[i].second.boundsInRoot
                val b = controls[j].second.boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Toolbar actions must not overlap: ${controls[i].first} $a / ${controls[j].first} $b",
                )
            }
            val title = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any {
                    it.text.startsWith("A Very Long Novel Title")
                } == true
            }
            val back = controls.first { it.first == "Back" }.second.boundsInRoot
            val firstAction = controls.filter { it.first != "Back" }.minOf { it.second.boundsInRoot.left }
            assertTrue(title.boundsInRoot.left >= back.right - 0.5f,
                "The title must stay after the Back control: ${title.boundsInRoot} vs $back")
            assertTrue(title.boundsInRoot.right <= firstAction + 0.5f,
                "The title must not overlap toolbar actions: ${title.boundsInRoot} vs $firstAction")
            capture(scene, "reader-toolbar-bookmark-360")
        } finally {
            scene.close()
        }
    }

    private class GatedBookmarkStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        var writes = 0
        override suspend fun setBookmark(work: MediaLibraryWorkSnapshot, chapter: MediaLibraryChapter, bookmarked: Boolean) {
            writes++
            gate?.await()
            if (fail) error("Simulated chapter bookmark write failure.")
            delegate.setBookmark(work, chapter, bookmarked)
        }
    }

    private class FlakyBookmarkReadStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        var failReads = 1
        override fun bookmark(key: MediaLibraryWorkKey, chapterId: String): Flow<MediaLibraryBookmark?> =
            if (failReads > 0) {
                failReads--
                flow { error("Simulated chapter bookmark read failure.") }
            } else delegate.bookmark(key, chapterId)
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun assertTouchTarget(node: SemanticsNode) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
            "Reader toolbar control needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
            "Reader toolbar control must stay inside 360dp: $bounds")
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
