package crow.evilo.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.Density
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderControlsTouchSceneTest {
    @Test
    fun readerToolbarIconButtonsMeetTouchTargetsAndActOnce() = runTest {
        val actions = mutableMapOf<String, Int>()
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderToolbar(
                            title = "A Very Long Novel Title That Should Truncate",
                            chapter = "Chapter 12: A Long Chapter Title",
                            visible = true,
                            onBack = { actions["Back"] = (actions["Back"] ?: 0) + 1 },
                            onClose = { actions["Close Plugin"] = (actions["Close Plugin"] ?: 0) + 1 },
                            onSettings = { actions["Reader settings"] = (actions["Reader settings"] ?: 0) + 1 },
                            onChapters = { actions["Chapters"] = (actions["Chapters"] ?: 0) + 1 },
                            insets = WindowInsets(0, 0, 0, 0),
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val controls = listOf("Back", "Chapters", "Reader settings", "Close Plugin")
                .map { it to control(scene, it) }
            assertTouchTargets(controls, 360f)
            capture(scene, "reader-toolbar-touch-360")
            controls.forEach { (label, node) ->
                tap(scene, node.boundsInRoot.center)
                settle(scene)
                assertEquals(1, actions[label], "$label must fire once per tap.")
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun novelReaderPanelIconButtonsMeetTouchTargetsAndActOnce() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "book-1")
        val item = MediaItem(itemId, "Starlight Novel", "https://example.invalid/book-1")
        val chapters = List(5) { index ->
            MediaChapter(itemId, "ch-${index + 1}", "Chapter ${index + 1}: Long Title Example", "https://example.invalid/${index + 1}")
        }
        val browserState = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 2,
        )
        var chaptersOpened = 0
        var settingsOpened = 0
        var ttsToggles = 0
        var jumps = 0
        val pageCalls = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val position = remember { mutableIntStateOf(3) }
                        NovelReaderControls(
                            state = browserState,
                            chapterTitle = chapters[2].title,
                            position = position,
                            count = 12,
                            enabled = true,
                            onPage = {},
                            onChapter = { pageCalls += it },
                            onChapters = { chaptersOpened++ },
                            onSettings = { settingsOpened++ },
                            ttsSupported = true,
                            ttsActive = true,
                            onToggleTts = { ttsToggles++ },
                            onJump = { jumps++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val controls = listOf("Previous", "Jump to page", "Chapters", "Read aloud", "Appearance", "Next")
                .map { it to control(scene, it) }
            assertTouchTargets(controls, 360f)
            capture(scene, "novel-panel-touch-360")

            controls.forEach { (_, node) ->
                tap(scene, node.boundsInRoot.center)
                settle(scene)
            }
            assertEquals(1, chaptersOpened, "Chapters button must fire once.")
            assertEquals(1, settingsOpened, "Appearance button must fire once.")
            assertEquals(1, ttsToggles, "Read aloud button must fire once.")
            assertEquals(1, jumps, "Jump to page button must fire once.")
            assertEquals(listOf(1, 3), pageCalls, "Previous and Next must each fire once.")
        } finally {
            scene.close()
        }
    }

    private fun assertTouchTargets(controls: List<Pair<String, SemanticsNode>>, width: Float) {
        controls.forEach { (label, node) ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "$label needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= width + 0.5f,
                "$label must stay inside ${width.toInt()}dp: $bounds")
        }
        for (first in controls.indices) for (second in first + 1 until controls.size) {
            val a = controls[first].second.boundsInRoot
            val b = controls[second].second.boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "${controls[first].first} and ${controls[second].first} must not overlap: $a / $b",
            )
        }
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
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
