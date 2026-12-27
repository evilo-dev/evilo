package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryFilterWindowSceneTest {
    private class MutableClock(var time: Long = 1_000L) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(time)
    }

    private fun work(index: Int) = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("src", MediaId("demo.plugin", MediaKind.MANGA, "work-$index"), "a".repeat(64)),
        "Work ${index.toString().padStart(2, '0')}",
        listOf("Author ${index.toString().padStart(2, '0')}"),
    )

    private suspend fun populatedStore(): MemoryMediaLibraryStore {
        val clock = MutableClock()
        val library = MemoryMediaLibraryStore(clock)
        for (index in 0 until 36) {
            val entry = work(index)
            clock.time = 10_000L + index * 1_000L
            library.setFavorite(entry, true)
            val generation = library.favorite(entry.key).first()!!.generation
            library.setBookmark(entry, MediaLibraryChapter("ch-bm", "Bookmark ${index.toString().padStart(2, '0')}"), true)
            library.writeReading(
                entry,
                MediaLibraryPosition("ch-read", updatedAtEpochMillis = clock.time),
                readAtEpochMillis = clock.time,
            )
            library.applyChapterList(entry.key, generation, listOf(MediaLibraryChapter("ch-base", "Base")))
            clock.time += 1_000L
            library.applyChapterList(
                entry.key,
                generation,
                listOf(
                    MediaLibraryChapter("ch-base", "Base"),
                    MediaLibraryChapter("ch-new", "New Chapter ${index.toString().padStart(2, '0')}"),
                ),
            )
        }
        return library
    }

    @Test
    fun libraryScreensSearchRecordsBeyondTheLoadedWindowAndShowExactCounts() = runTest {
        val library = populatedStore()
        for (section in listOf(MyLibrarySection.HISTORY, MyLibrarySection.FAVORITES, MyLibrarySection.UPDATES)) {
            val scene = ImageComposeScene(360, 1_000, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MyLibraryScreen(
                            section = section,
                            kind = MediaKind.MANGA,
                            library = library,
                            onOpen = { _, _ -> },
                        )
                    }
                }
            }
            try {
                settle(scene)
                assertFalse(hasRowTitle(scene, "Work 01"), "Old records start outside the loaded prefix.")
                setSearch(scene, "Work 01")
                settle(scene)
                settleUntil(scene) { hasRowTitle(scene, "Work 01") }
                settle(scene)
                assertTrue(hasRowTitle(scene, "Work 01"), "Search must find records beyond the loaded prefix.")
                assertFalse(hasRowTitle(scene, "Work 35"), "Old unfiltered rows must leave after the query settles.")
                assertTrue(hasText(scene, "1"), "Filtered count must show the exact matching total.")
                capture(scene, "library-search-older-${section.name.lowercase()}")

                setSearch(scene, "no-such-work")
                settle(scene)
                settleUntil(scene) { hasText(scene, "No matching titles") }
                settle(scene)
                assertTrue(hasText(scene, "No matching titles"))
                assertTrue(searchField(scene) != null, "The filter field must stay available to clear the query.")
                setSearch(scene, "")
                settle(scene)
                allNodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
                    ?.config?.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(0)
                settle(scene)
                settleUntil(scene) { hasRowTitle(scene, "Work 35") || hasRowTitle(scene, "Work 11") }
                settle(scene)
                allNodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
                    ?.config?.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(0)
                settle(scene)
                assertTrue(hasRowTitle(scene, "Work 35"), "Clearing filters must restore the complete list.")
                assertFalse(hasRowTitle(scene, "Work 01"), "Filtered rows must leave after clearing the query.")
            } finally {
                scene.close()
            }
        }
    }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = allNodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun hasRowTitle(scene: ImageComposeScene, title: String): Boolean = allNodes(scene).any { node ->
        node.config.getOrNull(SemanticsActions.SetText) == null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
    }

    private fun searchField(scene: ImageComposeScene): SemanticsNode? =
        allNodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }

    private fun setSearch(scene: ImageComposeScene, text: String) {
        val field = searchField(scene)
        assertTrue(field != null, "Expected a visible search field.")
        field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text))
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 24) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.settleUntil(scene: ImageComposeScene, ready: () -> Boolean) {
        repeat(200) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(16)
            if (ready()) return
            Thread.sleep(5)
        }
        assertTrue(ready(), "Timed out waiting for library query.")
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
