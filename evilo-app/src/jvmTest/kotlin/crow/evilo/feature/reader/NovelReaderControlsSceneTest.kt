package crow.evilo.feature.reader

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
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
