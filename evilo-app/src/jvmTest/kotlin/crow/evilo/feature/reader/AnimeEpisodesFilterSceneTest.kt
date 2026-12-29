@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaChapterGroup
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

class AnimeEpisodesFilterSceneTest {
    @Test
    fun searchAndWatchedFiltersCombineWithoutChangingPlaybackIndicesOrStoredStates() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            settle(fixture.scene)
            assertNotNull(search(fixture.scene), "The episode panel needs a real search field.")
            assertTrue(episode(fixture.scene, "Sky garden").config.getOrNull(SemanticsProperties.Selected) == true)
            setSearch(fixture.scene, "  SKY ")
            settle(fixture.scene)
            assertEquals(listOf("Skyward", "Sky garden"), episodeTitles(fixture.scene))
            tap(fixture.scene, filter(fixture.scene, "Watched"))
            settle(fixture.scene)
            assertEquals(listOf("Skyward"), episodeTitles(fixture.scene))
            tap(fixture.scene, episode(fixture.scene, "Skyward"))
            settle(fixture.scene)
            assertEquals(listOf(0), fixture.selected)
            assertEquals(setOf("ep-0", "ep-3"), fixture.delegate.chapterReads(fixture.work).first())

            tap(fixture.scene, filter(fixture.scene, "Unwatched"))
            settle(fixture.scene)
            assertEquals(listOf("Sky garden"), episodeTitles(fixture.scene))
            assertTrue(episode(fixture.scene, "Sky garden").config.getOrNull(SemanticsProperties.Selected) == true)
            tap(fixture.scene, action(fixture.scene, "Mirror"))
            settle(fixture.scene)
            assertEquals(1, fixture.stream)
            assertEquals("  SKY ", search(fixture.scene)!!.config[SemanticsProperties.EditableText].text)
            assertTrue(filter(fixture.scene, "Unwatched").config[SemanticsProperties.Selected])
            tap(fixture.scene, action(fixture.scene, "Season two", role = Role.Tab, prefix = true))
            settle(fixture.scene)
            assertEquals(listOf("Skyward second", "After the sky"), episodeTitles(fixture.scene))
            tap(fixture.scene, episode(fixture.scene, "After the sky"))
            settle(fixture.scene)
            assertEquals(listOf(0, 5), fixture.selected)

            setSearch(fixture.scene, "42")
            tap(fixture.scene, filter(fixture.scene, "Watched"))
            settle(fixture.scene)
            assertEquals(listOf("Final light"), episodeTitles(fixture.scene))
            tap(fixture.scene, episode(fixture.scene, "Final light"))
            settle(fixture.scene)
            assertEquals(listOf(0, 5, 3), fixture.selected, "A single filtered row must still open its original source index.")
            setSearch(fixture.scene, "nothing matches")
            settle(fixture.scene)
            assertTrue(episodeTitles(fixture.scene).isEmpty())
            assertTrue(nodes(fixture.scene).any { it.texts().any { text -> text.contains("No episodes match") } })
            capture(fixture.scene, "anime-filter-empty-360")
            tap(fixture.scene, action(fixture.scene, "Clear filters"))
            settle(fixture.scene)
            assertEquals("", search(fixture.scene)!!.config[SemanticsProperties.EditableText].text)
            assertTrue(filter(fixture.scene, "All").config[SemanticsProperties.Selected])
            assertEquals(listOf("Skyward second", "Final light", "After the sky"), episodeTitles(fixture.scene))
            assertEquals(fixture.projection.groups.last().id, fixture.group)
            assertEquals(1, fixture.stream)
            assertTrue(fixture.store.writes.isEmpty(), "Filtering must never write watched state.")
            capture(fixture.scene, "anime-filter-restored-360")
        } finally { fixture.scene.close() }
    }

    @Test
    fun unwatchedFilterTracksOptimisticChangesAndRestoresAFailedWrite() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            settle(fixture.scene)
            tap(fixture.scene, filter(fixture.scene, "Unwatched"))
            settle(fixture.scene)
            fixture.store.waitForWrite = CompletableDeferred()
            fixture.store.fail = true
            tap(fixture.scene, action(fixture.scene, "Mark Sky garden as watched", description = true))
            settle(fixture.scene)
            assertFalse(episodeTitles(fixture.scene).contains("Sky garden"), "Pending watched state must update the filter immediately.")
            assertTrue(fixture.selected.isEmpty())
            fixture.store.waitForWrite!!.complete(Unit)
            settle(fixture.scene)
            assertTrue(episodeTitles(fixture.scene).contains("Sky garden"), "A failed write must restore the filtered episode.")
            assertEquals(setOf("ep-0", "ep-3"), fixture.delegate.chapterReads(fixture.work).first())
            assertEquals(1, fixture.failures)
            assertFalse(action(fixture.scene, "Mark Sky garden as watched", description = true).config.contains(SemanticsProperties.Disabled))
            fixture.store.fail = false
            fixture.store.waitForWrite = null
            tap(fixture.scene, action(fixture.scene, "Mark Sky garden as watched", description = true))
            settle(fixture.scene)
            assertFalse(episodeTitles(fixture.scene).contains("Sky garden"))
            assertEquals(setOf("ep-0", "ep-3", "ep-4"), fixture.delegate.chapterReads(fixture.work).first())
            assertTrue(fixture.selected.isEmpty())
            capture(fixture.scene, "anime-filter-watched-change-360")
        } finally { fixture.scene.close() }
    }

    @Test
    fun searchFocusBlocksShortcutsAndIsReleasedWhenThePanelLeaves() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            settle(fixture.scene)
            tap(fixture.scene, assertNotNull(search(fixture.scene)))
            settle(fixture.scene)
            assertTrue(fixture.searchFocused)
            assertEquals(null, resolveAnimePlayerKeyAction(androidx.compose.ui.input.key.Key.K, active = true,
                overlayOpen = false, fullscreen = false, textInputFocused = fixture.searchFocused))
            setSearch(fixture.scene, "sky")
            settle(fixture.scene)
            assertEquals("sky", search(fixture.scene)!!.config[SemanticsProperties.EditableText].text)
        } finally { fixture.scene.close() }
        assertFalse(fixture.searchFocused, "A disposed editor must not keep playback shortcuts disabled.")
    }

    @Test
    fun distantCurrentEpisodeKeepsSearchAndWatchedChoicesVisibleAtLargeFont() = runTest {
        val id = MediaId("demo.plugin", MediaKind.ANIME, "long-work")
        val chapters = (1..30).map { MediaChapter(id, "episode-$it", "Episode $it", "https://example.invalid/$it") }
        val projection = chapterGroups(chapters)
        val read = ChapterReadState({ setOf("episode-2") }, { emptyMap() }, { true }, {})
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = true) {
                    AnimeEpisodesPanel(projection, null, projection.entries, 29, false, emptyList(), 0, {}, {}, {},
                        modifier = Modifier.fillMaxSize(), readState = read)
                }
            }
        }
        try {
            settle(scene)
            val field = assertNotNull(search(scene))
            assertTrue(field.boundsInRoot.height >= 47.5f && field.boundsInRoot.top >= 0f && field.boundsInRoot.bottom <= 420f)
            for (label in listOf("All", "Unwatched", "Watched")) {
                val bounds = filter(scene, label).boundsInRoot
                assertTrue(bounds.height >= 47.5f && bounds.left >= 0f && bounds.right <= 360.5f && bounds.bottom <= 420f,
                    "The fixed watched choice must remain reachable: $label $bounds")
            }
            val current = nodes(scene).single { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
                it.config.getOrNull(SemanticsProperties.Selected) == true && "Episode 30" in it.texts() }
            assertTrue(current.boundsInRoot.height >= 47.5f && current.boundsInRoot.top >= field.boundsInRoot.bottom && current.boundsInRoot.bottom <= 420f)
            capture(scene, "anime-fixed-filter-current-360-large-dark")
        } finally { scene.close() }
    }

    @Test
    fun unvalidatedEpisodesAllowLocalSearchWithoutWatchedChoices() = runTest {
        val id = MediaId("demo.plugin", MediaKind.ANIME, "unvalidated")
        val projection = chapterGroups(listOf(MediaChapter(id, "a", "Morning light", "https://example.invalid/a"),
            MediaChapter(id, "b", "Evening sky", "https://example.invalid/b")))
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) { AnimeEpisodesPanel(projection, null, projection.entries, 0, false,
                emptyList(), 0, {}, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        try {
            settle(scene)
            assertNotNull(search(scene))
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && it.texts() == listOf("Watched") })
            setSearch(scene, "evening")
            settle(scene)
            assertTrue(nodes(scene).none { "Morning light" in it.texts() })
            assertTrue(nodes(scene).any { "Evening sky" in it.texts() })
            capture(scene, "anime-unvalidated-search-360")
        } finally { scene.close() }
    }

    private class Fixture(scope: TestScope) {
        val id = MediaId("demo.plugin", MediaKind.ANIME, "filter-work")
        val work = MediaLibraryWorkKey("source", id, "f".repeat(64))
        private val titles = listOf("Skyward", "Skyward second", "Dusk return", "Final light", "Sky garden", "After the sky")
        val chapters = titles.mapIndexed { index, title -> MediaChapter(id, "ep-$index", title,
            "https://example.invalid/$index", number = if (index == 3) 42.0 else (index + 1).toDouble(),
            group = MediaChapterGroup(if (index % 2 == 0) "one" else "two", if (index % 2 == 0) "Season one" else "Season two")) }
        val projection = chapterGroups(chapters)
        val delegate = MemoryMediaLibraryStore()
        val store = TrackingStore(delegate)
        val selected = mutableListOf<Int>()
        var group by mutableStateOf<ChapterGroupId?>(projection.groups.first().id)
        var stream by mutableStateOf(0)
        var failures = 0
        var searchFocused = false
        private val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val read = rememberChapterReadState(store, work, rememberCoroutineScope()) { failures++ }
                        AnimeEpisodesPanel(projection, group, projection.entriesFor(group), 4, false,
                            listOf(MediaStream(title = "Primary", url = "https://example.invalid/a"), MediaStream(title = "Mirror", url = "https://example.invalid/b")), stream,
                            onSelectGroup = { group = it }, onSelectEpisode = { selected += it }, onSelectStream = { stream = it },
                            modifier = Modifier.fillMaxSize(), readState = read, onSearchFocusChange = { searchFocused = it })
                    }
                }
            }
        }
        suspend fun initialize() {
            delegate.setChapterRead(work, "ep-0", true)
            delegate.setChapterRead(work, "ep-3", true)
        }
    }

    private class TrackingStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        val writes = mutableListOf<Pair<String, Boolean>>()
        var waitForWrite: CompletableDeferred<Unit>? = null
        var fail = false
        override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
            writes += chapterId to read
            waitForWrite?.await()
            if (fail) error("Simulated watched-state failure")
            delegate.setChapterRead(key, chapterId, read)
        }
    }

    private fun search(scene: ImageComposeScene) = nodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }
    private fun setSearch(scene: ImageComposeScene, value: String) {
        assertTrue(assertNotNull(search(scene)).config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))
    }
    private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun episodes(scene: ImageComposeScene) = nodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null &&
        it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && it.texts().any { text ->
            text in setOf("Skyward", "Skyward second", "Dusk return", "Final light", "Sky garden", "After the sky") } }
    private fun episodeTitles(scene: ImageComposeScene) = episodes(scene).sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
        .map { node -> node.texts().first { it !in setOf("Watched", "Unwatched") } }
    private fun episode(scene: ImageComposeScene, title: String) = episodes(scene).single { title in it.texts() }
    private fun filter(scene: ImageComposeScene, label: String) = nodes(scene).single {
        it.config.getOrNull(SemanticsActions.OnClick) != null && it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
            it.texts() == listOf(label)
    }
    private fun action(scene: ImageComposeScene, label: String, role: Role? = null, description: Boolean = false, prefix: Boolean = false) =
        nodes(scene).first { node -> node.config.getOrNull(SemanticsActions.OnClick) != null &&
            (role == null || node.config.getOrNull(SemanticsProperties.Role) == role) &&
            (if (description) node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() else node.texts())
                .any { if (prefix) it.startsWith(label) else it == label } }
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height >= 47.5f, "The action must be visible with a 48dp target: ${node.boundsInRoot}")
        val point: Offset = node.boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20); runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }
    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
            File(directory, "$name.png").writeBytes(data.bytes) } }
    }
}
