package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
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
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimeEpisodeReadStateSceneTest {
    @Test
    fun episodesPanelShowsWatchedStateTogglesIndependentlyAndRefreshesOnStoreChanges() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.ANIME, "episodes-read")
        val workKey = MediaLibraryWorkKey("src", itemId, "f".repeat(64))
        val chapters = sampleChapters(itemId)
        val entries = chapters.mapIndexed { index, chapter -> ChapterEntry(index, chapter, null, chapter.title) }
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKey, "ch-2", true)
        val selected = mutableListOf<Int>()
        var failures = 0
        val scope = backgroundScope
        val scene = ImageComposeScene(360, 760, coroutineContext = scope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val stateScope = rememberCoroutineScope()
                        val readState = rememberChapterReadState(library, workKey, stateScope) { failures++ }
                        AnimeEpisodesPanel(
                            projection = ChapterGroups(entries, emptyList()),
                            effectiveGroup = null,
                            entries = entries,
                            currentChapterIndex = 0,
                            busy = false,
                            streams = emptyList(),
                            activeStreamIndex = 0,
                            onSelectGroup = {},
                            onSelectEpisode = { selected += it },
                            onSelectStream = {},
                            modifier = Modifier.fillMaxSize(),
                            readState = readState,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val items = episodeItems(scene)
            assertEquals(6, items.size)
            assertTrue(textCount(scene, "Watched") == 1, "Only the stored watched episode should show Watched.")
            assertTrue(textCount(scene, "Unwatched") == 5)
            val toggles = watchedToggles(scene)
            assertEquals(6, toggles.size)
            val firstToggle = watchedToggle(scene, "Mark Episode 1 as watched")
            val secondToggle = watchedToggle(scene, "Mark Episode 2 as unwatched")
            assertEquals(ToggleableState.Off, firstToggle.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unwatched", firstToggle.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(ToggleableState.On, secondToggle.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Watched", secondToggle.config.getOrNull(SemanticsProperties.StateDescription))
            assertTouchTargets(items + toggles)
            for (index in items.indices) {
                val item = items[index]
                val toggle = toggles.firstOrNull { candidate ->
                    val a = candidate.boundsInRoot
                    val b = item.boundsInRoot
                    a.left >= b.left - 0.5f && a.right <= b.right + 0.5f &&
                        a.top >= b.top - 0.5f && a.bottom <= b.bottom + 0.5f
                }
                assertNotNull(toggle, "Each episode grid cell must contain its watched toggle: ${item.boundsInRoot}")
            }
            assertDisjoint(toggles, "Episode watched toggles")
            capture(scene, "anime-episodes-watched-360")

            tap(scene, firstToggle.boundsInRoot.center)
            settle(scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(workKey).first())
            assertTrue(selected.isEmpty(), "Toggling watched state must not select the episode.")
            assertTrue(textCount(scene, "Watched") == 2)
            assertTrue(textCount(scene, "Unwatched") == 4)
            val firstNow = watchedToggle(scene, "Mark Episode 1 as unwatched")
            assertEquals(ToggleableState.On, firstNow.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Watched", firstNow.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals("Mark Episode 2 as unwatched",
                watchedToggle(scene, "Mark Episode 2 as unwatched").config.getOrNull(SemanticsProperties.ContentDescription)?.single())

            // Playback completion (or another surface) writing read state refreshes the grid immediately.
            library.setChapterRead(workKey, "ch-3", true)
            settle(scene)
            assertTrue(textCount(scene, "Watched") == 3)
            assertTrue(textCount(scene, "Unwatched") == 3)
            assertNotNull(watchedToggle(scene, "Mark Episode 3 as unwatched"))

            val otherId = MediaId("demo.plugin", MediaKind.ANIME, "other-work")
            val otherKey = MediaLibraryWorkKey("src", otherId, "f".repeat(64))
            library.setChapterRead(otherKey, "ch-4", true)
            settle(scene)
            assertTrue(textCount(scene, "Watched") == 3,
                "Writing another work's watched state must not change this panel.")
            assertNotNull(watchedToggle(scene, "Mark Episode 4 as watched"))

            val episode4 = episode(scene, "Episode 4")
            tap(scene, episode4.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(3), selected)
            assertEquals(setOf("ch-1", "ch-2", "ch-3"), library.chapterReads(workKey).first(),
                "Selecting an episode must not change watched state.")
            assertEquals(0, failures)
        } finally {
            scene.close()
        }
    }

    @Test
    fun episodeWatchedToggleFailureRollsBackAndShowsError() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.ANIME, "episodes-failure")
        val workKey = MediaLibraryWorkKey("src", itemId, "f".repeat(64))
        val chapters = sampleChapters(itemId)
        val entries = chapters.mapIndexed { index, chapter -> ChapterEntry(index, chapter, null, chapter.title) }
        val delegate = MemoryMediaLibraryStore()
        val store = FailingEpisodeReadStore(delegate)
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 760, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, 1.6f),
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val stateScope = rememberCoroutineScope()
                        val readState = rememberChapterReadState(store, workKey, stateScope) {
                            toasts.show("Episode watched status could not be changed. Try again.", error = true)
                        }
                        AnimeEpisodesPanel(
                            projection = ChapterGroups(entries, emptyList()),
                            effectiveGroup = null,
                            entries = entries,
                            currentChapterIndex = 0,
                            busy = false,
                            streams = emptyList(),
                            activeStreamIndex = 0,
                            onSelectGroup = {},
                            onSelectEpisode = {},
                            onSelectStream = {},
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            readState = readState,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val toggle = watchedToggle(scene, "Mark Episode 1 as watched")
            tap(scene, toggle.boundsInRoot.center)
            settle(scene)
            assertFalse(delegate.chapterRead(workKey, "ch-1").first())
            val reverted = watchedToggle(scene, "Mark Episode 1 as watched")
            assertEquals(ToggleableState.Off, reverted.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unwatched", reverted.config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(textCount(scene, "Unwatched") == 6)
            assertNotNull(toasts.current?.takeIf { it.error })
            assertEquals("Episode watched status could not be changed. Try again.", toasts.current?.message)
            assertEquals(null, reverted.config.getOrNull(SemanticsProperties.Disabled),
                "A failed watched toggle must become enabled again for retry.")

            store.fail = false
            tap(scene, reverted.boundsInRoot.center)
            settle(scene)
            assertTrue(delegate.chapterRead(workKey, "ch-1").first())
            assertNotNull(watchedToggle(scene, "Mark Episode 1 as unwatched"))
            assertTrue(textCount(scene, "Watched") == 1)
        } finally {
            scene.close()
        }
    }

    private class FailingEpisodeReadStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        var fail = true
        override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
            if (fail) error("Simulated episode read write failure.")
            delegate.setChapterRead(key, chapterId, read)
        }
    }

    private fun sampleChapters(itemId: MediaId): List<MediaChapter> =
        (1..6).map { index ->
            MediaChapter(itemId, "ch-$index", "Episode $index", "https://example.invalid/$index", number = index.toDouble())
        }

    private fun episodeItems(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("Episode ") } == true
    }

    private fun episode(scene: ImageComposeScene, title: String): SemanticsNode =
        episodeItems(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }

    private fun watchedToggles(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any {
                it.startsWith("Mark Episode ") && (it.endsWith(" as watched") || it.endsWith(" as unwatched"))
            } == true
    }

    private fun watchedToggle(scene: ImageComposeScene, description: String): SemanticsNode =
        watchedToggles(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun textCount(scene: ImageComposeScene, text: String): Int = episodeItems(scene).count { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(nodes: List<SemanticsNode>) {
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Episode control needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Episode control must stay inside 360dp: $bounds")
        }
    }

    private fun assertDisjoint(nodes: List<SemanticsNode>, label: String) {
        for (i in nodes.indices) for (j in i + 1 until nodes.size) {
            val a = nodes[i].boundsInRoot
            val b = nodes[j].boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "$label must not overlap: $a / $b",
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
