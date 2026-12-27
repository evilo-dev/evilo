package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.MotionPace
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimeEpisodesPanelMotionSceneTest {
    @Test
    fun zeroMotionScrollsToCurrentEpisodeImmediately() = runTest {
        val scene = panelScene(entries(30), currentIndex = 29, motionPace = MotionPace.OFF)
        try {
            repeat(4) { frame(scene) }
            val immediate = requireEpisode(scene, "Episode 30").boundsInRoot
            assertTrue(immediate.left >= 0f && immediate.right <= 360f && immediate.top >= 0f && immediate.bottom <= 240f,
                "Zero motion must reveal the current episode immediately: $immediate")
            settle(scene)
            val settled = requireEpisode(scene, "Episode 30").boundsInRoot
            assertEquals(immediate.center.x, settled.center.x, 0.75f)
            assertEquals(immediate.center.y, settled.center.y, 0.75f)
        } finally {
            scene.close()
        }
    }

    @Test
    fun normalMotionStillAnimatesDistantEpisode() = runTest {
        val scene = panelScene(entries(30), currentIndex = 29, motionPace = MotionPace.STANDARD)
        try {
            repeat(2) { frame(scene) }
            val early = optionalEpisode(scene, "Episode 30")
            assertTrue(early == null || early.boundsInRoot.bottom > 240f || early.boundsInRoot.top < 0f,
                "Normal motion should animate toward a distant episode instead of jumping instantly.")
            settle(scene)
            val target = requireEpisode(scene, "Episode 30").boundsInRoot
            assertTrue(target.left >= 0f && target.right <= 360f && target.top >= 0f && target.bottom <= 240f)
        } finally {
            scene.close()
        }
    }

    @Test
    fun visibleCurrentEpisodeDoesNotMoveWhenEntriesGrow() = runTest {
        var list by mutableStateOf(entries(6))
        val scene = panelScene(listProvider = { list }, currentIndex = 1, motionPace = MotionPace.STANDARD)
        try {
            settle(scene)
            val before = requireEpisode(scene, "Episode 2").boundsInRoot.center
            list = entries(7)
            settle(scene)
            val after = requireEpisode(scene, "Episode 2").boundsInRoot.center
            assertEquals(before.x, after.x, 0.75f)
            assertEquals(before.y, after.y, 0.75f)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.panelScene(
        entries: List<ChapterEntry>? = null,
        listProvider: () -> List<ChapterEntry> = { entries.orEmpty() },
        currentIndex: Int,
        motionPace: MotionPace,
    ): ImageComposeScene = ImageComposeScene(360, 260, coroutineContext = backgroundScope.coroutineContext) {
        EviloTheme(darkTheme = false, appearance = AppearanceSettings(motionPace = motionPace)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                val list = listProvider()
                AnimeEpisodesPanel(
                    projection = ChapterGroups(list, emptyList()),
                    effectiveGroup = null,
                    entries = list,
                    currentChapterIndex = currentIndex,
                    busy = false,
                    streams = emptyList(),
                    activeStreamIndex = 0,
                    onSelectGroup = {},
                    onSelectEpisode = {},
                    onSelectStream = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun entries(count: Int): List<ChapterEntry> {
        val itemId = MediaId("demo.plugin", MediaKind.ANIME, "work-1")
        return List(count) { index ->
            val chapter = MediaChapter(
                itemId,
                "ch-${index + 1}",
                "Episode ${index + 1}",
                "https://example.invalid/${index + 1}",
                number = (index + 1).toDouble(),
            )
            ChapterEntry(index, chapter, null, chapter.title)
        }
    }

    private fun optionalEpisode(scene: ImageComposeScene, title: String): SemanticsNode? =
        nodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }

    private fun requireEpisode(scene: ImageComposeScene, title: String): SemanticsNode =
        optionalEpisode(scene, title) ?: error("Episode $title must be present.")

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        advanceTimeBy(16)
        runCurrent()
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
