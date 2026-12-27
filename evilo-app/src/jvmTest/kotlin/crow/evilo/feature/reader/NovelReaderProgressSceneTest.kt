package crow.evilo.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class NovelReaderProgressSceneTest {
    @Test
    fun novelProgressSliderExposesLabelAndTracksPagePosition() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "book-progress")
        val item = MediaItem(itemId, "Starlight Novel", "https://example.invalid/book-progress")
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
        var enabled by mutableStateOf(true)
        val requestedPages = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 260, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                val position = remember { mutableIntStateOf(3) }
                NovelReaderControls(
                    state = browserState,
                    chapterTitle = chapters[2].title,
                    position = position,
                    count = 12,
                    enabled = enabled,
                    onPage = { requestedPages += it; position.intValue = it },
                    onChapter = {},
                    onChapters = {},
                    onSettings = {},
                )
            }
        }
        try {
            settle(scene)
            val slider = progressSlider(scene)
            assertEquals("Reading position", slider.config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            assertEquals("Page 4 / 12 · 33%", slider.config.getOrNull(SemanticsProperties.StateDescription))
            val info = slider.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            assertNotNull(info)
            assertEquals(3f, info.current)
            assertEquals(11f, info.range.endInclusive)
            capture(scene, "novel-progress-slider-360")

            val setProgress = slider.config.getOrNull(SemanticsActions.SetProgress)
            assertNotNull(setProgress)
            setProgress.action?.invoke(6f)
            settle(scene)
            assertEquals(listOf(6), requestedPages)
            assertEquals("Page 7 / 12 · 58%", progressSlider(scene).config.getOrNull(SemanticsProperties.StateDescription))

            enabled = false
            settle(scene)
            val disabled = progressSlider(scene)
            assertNotNull(disabled.config.getOrNull(SemanticsProperties.Disabled))
            disabled.config.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(9f)
            settle(scene)
            assertEquals(listOf(6), requestedPages)
            assertEquals("Page 7 / 12 · 58%", progressSlider(scene).config.getOrNull(SemanticsProperties.StateDescription))
        } finally {
            scene.close()
        }
    }

    private fun progressSlider(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reading position" } == true &&
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(20) {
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
