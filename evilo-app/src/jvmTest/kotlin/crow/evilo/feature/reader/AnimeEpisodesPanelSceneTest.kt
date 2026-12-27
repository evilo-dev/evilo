package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import java.io.File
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

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimeEpisodesPanelSceneTest {
    @Test
    fun episodeItemsMeetTouchHeightAndSelectedSemantics() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.ANIME, "work-1")
        val entries = List(6) { index ->
            val chapter = MediaChapter(
                itemId,
                "ch-${index + 1}",
                "Episode ${index + 1}",
                "https://example.invalid/${index + 1}",
                number = (index + 1).toDouble(),
            )
            ChapterEntry(index, chapter, null, chapter.title)
        }
        var busy by mutableStateOf(false)
        val selected = mutableListOf<Int>()
        val currentState = mutableStateOf(1)
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AnimeEpisodesPanel(
                        projection = ChapterGroups(entries, emptyList()),
                        effectiveGroup = null,
                        entries = entries,
                        currentChapterIndex = currentState.value,
                        busy = busy,
                        streams = emptyList(),
                        activeStreamIndex = 0,
                        onSelectGroup = {},
                        onSelectEpisode = { selected += it; currentState.value = it },
                        onSelectStream = {},
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    )
                }
            }
        }
        try {
            settle(scene)
            val items = episodeItems(scene)
            assertEquals(6, items.size)
            items.forEach { item ->
                assertTrue(item.boundsInRoot.height >= 47.5f, "Episode item needs 48dp height: ${item.boundsInRoot}")
            }
            assertEquals(true, episode(scene, "Episode 2").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, episode(scene, "Episode 4").config.getOrNull(SemanticsProperties.Selected))
            capture(scene, "anime-episodes-360")

            tap(scene, episode(scene, "Episode 2").boundsInRoot.center)
            settle(scene)
            assertTrue(selected.isEmpty(), "Tapping the selected episode must not reselect it.")

            tap(scene, episode(scene, "Episode 4").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(3), selected)
            assertEquals(true, episode(scene, "Episode 4").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, episode(scene, "Episode 2").config.getOrNull(SemanticsProperties.Selected))

            busy = true
            settle(scene)
            val first = episode(scene, "Episode 1")
            assertNotNull(first.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, first.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(3), selected)
        } finally {
            scene.close()
        }
    }

    private fun episodeItems(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton
    }

    private fun episode(scene: ImageComposeScene, title: String): SemanticsNode =
        episodeItems(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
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
