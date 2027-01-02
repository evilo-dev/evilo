package crow.evilo.feature.reader

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.assertEquals
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class NovelReaderControlsSceneTest {
    @Test
    fun novelReaderControlsAdaptCleanlyAcrossNarrowAndWideWidths() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "book-1")
        val item = MediaItem(itemId, "Starlight Novel", "https://example.invalid/book-1")
        val chapters = List(5) { idx ->
            MediaChapter(itemId, "ch-${idx + 1}", "Chapter ${idx + 1}: Long Title Example", "https://example.invalid/${idx + 1}")
        }
        val browserState = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 2,
        )

        val narrow = ImageComposeScene(360, 220, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                val pos = remember { mutableIntStateOf(3) }
                NovelReaderControls(
                    state = browserState,
                    chapterTitle = chapters[2].title,
                    position = pos,
                    count = 12,
                    enabled = true,
                    onPage = {},
                    onChapter = {},
                    onChapters = {},
                    onSettings = {},
                    ttsSupported = true,
                    ttsActive = true,
                    onToggleTts = {},
                )
            }
        }
        val wide = ImageComposeScene(640, 220, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                val pos = remember { mutableIntStateOf(3) }
                NovelReaderControls(
                    state = browserState,
                    chapterTitle = chapters[2].title,
                    position = pos,
                    count = 12,
                    enabled = true,
                    onPage = {},
                    onChapter = {},
                    onChapters = {},
                    onSettings = {},
                    ttsSupported = true,
                    ttsActive = false,
                    onToggleTts = {},
                )
            }
        }
        try {
            val narrowSig = renderSignature(narrow)
            val wideSig = renderSignature(wide)
            assertTrue(narrowSig != 0L)
            assertTrue(wideSig != 0L)
            assertNotEquals(narrowSig, wideSig)
        } finally {
            narrow.close()
            wide.close()
        }
    }

    @Test
    fun wideChapterNavigationButtonsMeet48dpAndActOnce() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "book-2")
        val item = MediaItem(itemId, "Wide Novel", "https://example.invalid/book-2")
        val chapters = List(5) { idx ->
            MediaChapter(itemId, "ch-${idx + 1}", "Chapter ${idx + 1}", "https://example.invalid/${idx + 1}")
        }
        val browserState = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 2,
        )
        val selected = mutableListOf<Int>()
        var jumps = 0
        var translations = 0
        val scene = ImageComposeScene(640, 220, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                val pos = remember { mutableIntStateOf(3) }
                NovelReaderControls(
                    state = browserState,
                    chapterTitle = chapters[2].title,
                    position = pos,
                    count = 12,
                    enabled = true,
                    onPage = {},
                    onChapter = { selected += it },
                    onChapters = {},
                    onSettings = {},
                    ttsSupported = true,
                    ttsActive = false,
                    onToggleTts = {},
                    onJump = { jumps++ },
                    searchAvailable = true,
                    onTranslate = { translations++ },
                )
            }
        }
        try {
            settle(scene)
            val prev = textAction(scene, "Previous")
            val next = textAction(scene, "Next")
            listOf("Previous" to prev, "Next" to next).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 640.5f, "$label outside width: $bounds")
            }
            val iconActions = nodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it in setOf("Chapters", "Read aloud", "Appearance", "Jump to page",
                            "Search in chapter", "Translation options") } == true
            }
            assertEquals(6, iconActions.size)
            val rowActions = listOf(prev, next) + iconActions
            for (i in rowActions.indices) for (j in i + 1 until rowActions.size) {
                val a = rowActions[i].boundsInRoot
                val b = rowActions[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Chapter navigation actions must not overlap: $a / $b",
                )
            }
            capture(scene, "novel-reader-wide-chapter-actions-640")
            prev.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            next.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            iconActions.first { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Jump to page" } == true
            }.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            iconActions.first { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Translation options" } == true
            }.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, translations)
            assertEquals(listOf(1, 3), selected, "Previous and Next must each fire once.")
            assertEquals(1, jumps, "Jump to page must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun textAction(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            list += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return list
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(8) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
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

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(6) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 12) {
                for (x in 0 until pixels.width step 12) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
