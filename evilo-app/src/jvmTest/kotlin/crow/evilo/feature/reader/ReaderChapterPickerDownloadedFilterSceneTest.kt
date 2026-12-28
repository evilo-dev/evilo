package crow.evilo.feature.reader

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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import crow.evilo.feature.library.MediaLibraryWorkKey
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderChapterPickerDownloadedFilterSceneTest {
    @Test
    fun downloadedOnlyFilterCombinesWithReadSearchClearsAndPreservesSourceIndices() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "downloaded-filter")
        val item = MediaItem(itemId, "Filtered Novel", "https://example.invalid/filtered")
        val chapters = (1..5).map { index ->
            MediaChapter(itemId, "ch-$index", "Chapter $index", "https://example.invalid/$index", number = index.toDouble())
        }
        val publisher = "f".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, publisher)
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKey, "ch-2", true)
        val selected = mutableListOf<Int>()
        val dismissed = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 1.6f),
                LocalEviloToastState provides EviloToastState(),
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = item,
                                chapters = chapters,
                                chapterIndex = 2,
                                detailsLoaded = true,
                            ),
                            onSelect = { selected += it },
                            onDismiss = { dismissed += 1 },
                            downloadedChapterIds = setOf("ch-1", "ch-3"),
                            library = library,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val chip = downloadedChip(scene)
            assertTrue(chip.boundsInRoot.width >= 47.5f && chip.boundsInRoot.height >= 47.5f,
                "Downloaded filter must keep a 48dp touch target: ${chip.boundsInRoot}")
            assertTrue(chip.boundsInRoot.left >= -0.5f && chip.boundsInRoot.right <= 360.5f)
            assertFalse(chip.config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(hasText(scene, "Chapter 1") && hasText(scene, "Chapter 3"))
            assertTrue(hasText(scene, "Now reading: Chapter 3"))
            tap(scene, chip.boundsInRoot.center)
            settle(scene)
            assertEquals(true, downloadedChip(scene).config.getOrNull(SemanticsProperties.Selected))
            assertTrue(hasText(scene, "Chapter 1") && hasText(scene, "Chapter 3"))
            assertFalse(hasText(scene, "Chapter 2") && hasText(scene, "Chapter 4") && hasText(scene, "Chapter 5"))

            setSearch(scene, "3")
            settle(scene)
            assertTrue(hasText(scene, "Chapter 3"))
            assertFalse(hasText(scene, "Chapter 1"), "Downloaded-only rows must also obey the search query.")
            setSearch(scene, "")
            settle(scene)
            assertTrue(hasText(scene, "Chapter 1") && hasText(scene, "Chapter 3"))

            tap(scene, readFilter(scene, "Read").boundsInRoot.center)
            settle(scene)
            assertTrue(hasTextContaining(scene, "No downloaded chapters match the current filters"))
            tap(scene, clearFilters(scene).boundsInRoot.center)
            settle(scene)
            assertFalse(downloadedChip(scene).config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(hasText(scene, "Chapter 2") && hasText(scene, "Chapter 4") && hasText(scene, "Chapter 5"),
                "Clearing filters restores the full group list.")
            capture(scene, "reader-picker-downloaded-filter-360")

            tap(scene, rowNode(scene, "Chapter 1").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(0), selected, "Filtered rows must dispatch the original sourceIndex.")
            assertEquals(listOf(1), dismissed)
        } finally {
            scene.close()
        }
    }

    private fun downloadedChip(scene: ImageComposeScene): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Downloaded only" } == true
        }

    private fun readFilter(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun rowNode(scene: ImageComposeScene, title: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }

    private fun clearFilters(scene: ImageComposeScene): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear filters" } == true
        }

    private fun setSearch(scene: ImageComposeScene, value: String) {
        val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
        field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(value))
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun hasTextContaining(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(text, ignoreCase = true) } == true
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
