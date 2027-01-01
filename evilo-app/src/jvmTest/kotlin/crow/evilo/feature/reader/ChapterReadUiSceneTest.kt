package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaChapterGroup
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class ChapterReadUiSceneTest {
    @Test
    fun detailsReadStateIsVisibleAccessibleAndTogglesOnlyTheChosenChapter() = runTest {
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKeyFor("details-work"), "ch-2", true)
        val fixture = DetailsFixture(this, library, workId = "details-work")
        try {
            settle(fixture.scene)
            val first = toggle(fixture.scene, "Mark First as read")
            val second = toggle(fixture.scene, "Mark Second as unread")
            val third = toggle(fixture.scene, "Mark Third as read")
            assertEquals(ToggleableState.Off, first.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unread", first.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(ToggleableState.On, second.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Read", second.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(1, textCount(fixture.scene, "Read"), "Only the read chapter displays the Read label.")
            assertTouchTargets(listOf(first, second, third), 360f)

            val actions = fixture.scene.let { scene ->
                nodes(scene).filter { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { description ->
                            description == "Delete chapter" || description == "Download chapter" ||
                                description.startsWith("Bookmark ") || description.startsWith("Mark ")
                        } == true
                }
            }
            assertTrue(actions.size >= 9, "Each chapter shows download/bookmark/read actions; got ${actions.size}.")
            actions.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "Chapter action needs a 48dp touch target at large text: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "Chapter action must stay inside 360dp: $bounds")
            }
            for (i in actions.indices) for (j in i + 1 until actions.size) {
                val a = actions[i].boundsInRoot
                val b = actions[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Chapter actions must not overlap at 360dp large text: $a / $b",
                )
            }
            capture(fixture.scene, "media-details-read-state-360")

            tap(fixture.scene, first.boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(fixture.workKey).first())
            assertEquals(ToggleableState.On, toggle(fixture.scene, "Mark First as unread")
                .config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(2, textCount(fixture.scene, "Read"))
            assertTrue(fixture.opened.isEmpty(), "Toggling read state must not open the chapter.")

            tap(fixture.scene, toggle(fixture.scene, "Mark Second as unread").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(setOf("ch-1"), library.chapterReads(fixture.workKey).first())
            assertEquals("Mark Second as read",
                toggle(fixture.scene, "Mark Second as read").config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            assertEquals(ToggleableState.Off, toggle(fixture.scene, "Mark Second as read")
                .config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(1, textCount(fixture.scene, "Read"))
            assertFalse(library.chapterRead(fixture.workKey, "ch-3").first())

            val thirdRow = nodes(fixture.scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Third" } == true
            }
            tap(fixture.scene, thirdRow.boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf(2), fixture.opened, "Normal chapter rows still open the selected chapter once.")
            assertEquals(setOf("ch-1"), library.chapterReads(fixture.workKey).first(),
                "Opening a chapter must not mark it read.")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun detailsReadToggleFailureRollsBackAndShowsError() = runTest {
        val delegate = MemoryMediaLibraryStore()
        val store = FailingReadStore(delegate)
        val fixture = DetailsFixture(this, store, workId = "details-failure", chapterCount = 2)
        try {
            settle(fixture.scene)
            val before = toggle(fixture.scene, "Mark First as read")
            tap(fixture.scene, before.boundsInRoot.center)
            settle(fixture.scene)
            assertFalse(delegate.chapterRead(fixture.workKey, "ch-1").first())
            val reverted = toggle(fixture.scene, "Mark First as read")
            assertEquals(ToggleableState.Off, reverted.config.getOrNull(SemanticsProperties.ToggleableState))
            assertNull(reverted.config.getOrNull(SemanticsProperties.Disabled),
                "A failed toggle must become enabled again for retry.")
            val toast = assertNotNull(fixture.toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter read status could not be changed. Try again.", toast.message)

            store.fail = false
            tap(fixture.scene, reverted.boundsInRoot.center)
            settle(fixture.scene)
            assertTrue(delegate.chapterRead(fixture.workKey, "ch-1").first())
            assertEquals(ToggleableState.On, toggle(fixture.scene, "Mark First as unread")
                .config.getOrNull(SemanticsProperties.ToggleableState))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun chapterPickerShowsReadStateAndTogglesWithoutSelectingTheChapter() = runTest {
        val chapters = sampleChapters(MediaId("demo.plugin", MediaKind.NOVEL, "picker-read"), "picker-read")
        val workKey = workKeyFor("picker-read", MediaKind.NOVEL)
        val library = MemoryMediaLibraryStore()
        library.setChapterRead(workKey, "ch-2", true)
        val selected = mutableListOf<Int>()
        var dismissed = 0
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState(), LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(MediaId("demo.plugin", MediaKind.NOVEL, "picker-read"),
                                    "Picker Novel", "https://example.invalid/picker-read"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = { selected += it },
                            onDismiss = { dismissed++ },
                            library = library,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "Chapters"))
            assertTrue(hasText(scene, "Now reading: First"))
            assertTrue(hasText(scene, "Current chapter"))
            assertTrue(pickerRowHasText(scene, "First", "Unread"))
            assertTrue(pickerRowHasText(scene, "Second", "Read"))
            assertTrue(pickerRowHasText(scene, "Third", "Unread"))
            val first = toggle(scene, "Mark First as read")
            val second = toggle(scene, "Mark Second as unread")
            val third = toggle(scene, "Mark Third as read")
            assertEquals(ToggleableState.Off, first.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Unread", first.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(ToggleableState.On, second.config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals("Read", second.config.getOrNull(SemanticsProperties.StateDescription))
            assertTouchTargets(listOf(first, second, third), 360f)
            capture(scene, "chapter-picker-read-state-360")

            tap(scene, first.boundsInRoot.center)
            settle(scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(workKey).first())
            assertTrue(selected.isEmpty(), "Toggling read state must not select or dismiss the chapter sheet.")
            assertEquals(0, dismissed)
            assertTrue(pickerRowHasText(scene, "First", "Read"))
            assertFalse(pickerRowHasText(scene, "First", "Unread"))
            assertEquals("Mark First as unread",
                toggle(scene, "Mark First as unread").config.getOrNull(SemanticsProperties.ContentDescription)?.single())

            val thirdRow = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Third" } == true
            }
            tap(scene, thirdRow.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(2), selected)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(workKey).first(),
                "Selecting a chapter must not mark it read.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun chapterPickerReadToggleFailureRollsBackAndShowsError() = runTest {
        val chapters = sampleChapters(MediaId("demo.plugin", MediaKind.NOVEL, "picker-failure"), "picker-failure")
        val workKey = workKeyFor("picker-failure", MediaKind.NOVEL)
        val delegate = MemoryMediaLibraryStore()
        val store = FailingReadStore(delegate)
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(MediaId("demo.plugin", MediaKind.NOVEL, "picker-failure"),
                                    "Picker Failure", "https://example.invalid/picker-failure"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = {},
                            onDismiss = {},
                            library = store,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val first = toggle(scene, "Mark First as read")
            tap(scene, first.boundsInRoot.center)
            settle(scene)
            assertFalse(delegate.chapterRead(workKey, "ch-1").first())
            val reverted = toggle(scene, "Mark First as read")
            assertEquals(ToggleableState.Off, reverted.config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(pickerRowHasText(scene, "First", "Unread"))
            assertNull(reverted.config.getOrNull(SemanticsProperties.Disabled))
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter read status could not be changed. Try again.", toast.message)

            store.fail = false
            tap(scene, reverted.boundsInRoot.center)
            settle(scene)
            assertTrue(delegate.chapterRead(workKey, "ch-1").first())
            assertTrue(pickerRowHasText(scene, "First", "Read"))
        } finally {
            scene.close()
        }
    }

    @Test
    fun readFilterWaitsForValidatedWorkAndFirstReadStateEmission() = runTest {
        val unvalidated = DetailsFixture(this, MemoryMediaLibraryStore(), workId = "unvalidated", useWork = false)
        try {
            settle(unvalidated.scene)
            assertTrue(filterOptions(unvalidated.scene).isEmpty(),
                "Read filter must stay hidden without a validated work.")
        } finally {
            unvalidated.close()
        }

        val delegate = MemoryMediaLibraryStore()
        val controlled = ControlledReadStore(delegate)
        val fixture = DetailsFixture(this, controlled, workId = "controlled")
        try {
            settle(fixture.scene)
            assertTrue(filterOptions(fixture.scene).isEmpty(),
                "Read filter must wait for the first read-state emission.")
            controlled.reads.tryEmit(emptySet())
            settle(fixture.scene)
            assertReadFilterOptions(fixture.scene, selectedLabel = "All")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun detailStatusesStayEqualAndFullyClickableAtLargeFontScale() = runTest {
        var selected = ChapterReadFilter.ALL
        val scene = ImageComposeScene(320, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.8f)) {
                EviloTheme(darkTheme = true) {
                    ChapterReadFilterSelector(ChapterReadFilter.ALL, { selected = it })
                }
            }
        }
        try {
            settle(scene)
            assertReadFilterOptions(scene, "All")
            val bounds = filterOptions(scene).map { it.boundsInRoot }
            assertTrue(bounds.all { it.width == 96f && it.height == bounds.first().height }, "$bounds")
            tap(scene, bounds.last().center)
            assertEquals(ChapterReadFilter.READ, selected)
        } finally { scene.close() }
    }

    @Test
    fun detailsReadFilterCombinesGroupSearchOrderAndUpdatesWhenToggled() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "details-filter")
        val vol1 = MediaChapterGroup("v1", "Vol 1")
        val vol2 = MediaChapterGroup("v2", "Vol 2")
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "Dawn", "https://example.invalid/1", number = 1.0, group = vol1),
            MediaChapter(itemId, "ch-2", "Forest", "https://example.invalid/2", number = 2.0, group = vol1),
            MediaChapter(itemId, "ch-3", "Final Forest", "https://example.invalid/3", number = 3.0, group = vol1),
            MediaChapter(itemId, "ch-4", "Dusk", "https://example.invalid/4", number = 4.0, group = vol1),
            MediaChapter(itemId, "ch-5", "River", "https://example.invalid/5", number = 5.0, group = vol1),
            MediaChapter(itemId, "ch-6", "Meadow", "https://example.invalid/6", number = 6.0, group = vol1),
            MediaChapter(itemId, "ch-7", "Mountain", "https://example.invalid/7", number = 7.0, group = vol1),
            MediaChapter(itemId, "ch-8", "Valley", "https://example.invalid/8", number = 8.0, group = vol1),
            MediaChapter(itemId, "ch-9", "Harbor", "https://example.invalid/9", number = 9.0, group = vol1),
            MediaChapter(itemId, "ch-10", "Orbit", "https://example.invalid/10", number = 10.0, group = vol2),
            MediaChapter(itemId, "ch-11", "Comet", "https://example.invalid/11", number = 11.0, group = vol2),
        )
        val library = MemoryMediaLibraryStore()
        val workKey = workKeyFor("details-filter")
        library.setChapterRead(workKey, "ch-2", true)
        library.setChapterRead(workKey, "ch-4", true)
        library.setChapterRead(workKey, "ch-10", true)
        val fixture = DetailsFixture(this, library, workId = "details-filter", customChapters = chapters, height = 1400)
        try {
            settle(fixture.scene)
            assertTrue(hasText(fixture.scene, "Chapters"))
            assertReadFilterOptions(fixture.scene, selectedLabel = "All")
            val segments = filterOptions(fixture.scene).map { it.boundsInRoot }
            assertTrue(segments.all { kotlin.math.abs(it.width - segments.first().width) <= 1f },
                "Read statuses must share the row equally: $segments")
            assertTrue(segments.first().left <= 16.5f && segments.last().right >= 343.5f,
                "Read statuses must fill the chapter column: $segments")
            assertTrue(hasText(fixture.scene, "3 / 11"), "Reading progress counts all groups, not just the first tab.")
            assertEquals("Vol 1 · 9", tab(fixture.scene, "Vol 1 · 9").textLabel())
            assertEquals("Vol 2 · 2", tab(fixture.scene, "Vol 2 · 2").textLabel())
            capture(fixture.scene, "media-details-read-filter-360")

            tap(fixture.scene, actionNode(fixture.scene, "Oldest first").boundsInRoot.center)
            settle(fixture.scene)
            assertNotNull(actionNodeOrNull(fixture.scene, "Newest first")) {
                "Order toggle must report the reversed state."
            }

            tap(fixture.scene, filterOption(fixture.scene, "Read").boundsInRoot.center)
            settle(fixture.scene)
            assertTrue(filterOption(fixture.scene, "Read").isSelected())
            assertEquals(listOf("Dusk", "Forest"), detailRowTitles(fixture.scene))

            tap(fixture.scene, tab(fixture.scene, "Vol 2 · 2").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf("Orbit"), detailRowTitles(fixture.scene))
            tap(fixture.scene, tab(fixture.scene, "Vol 1 · 9").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf("Dusk", "Forest"), detailRowTitles(fixture.scene))

            setSearch(fixture.scene, "Forest")
            settle(fixture.scene)
            assertEquals(listOf("Forest"), detailRowTitles(fixture.scene))

            tap(fixture.scene, filterOption(fixture.scene, "Unread").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf("Final Forest"), detailRowTitles(fixture.scene),
                "Search and read status must combine with the selected group and reverse order.")

            tap(fixture.scene, filterOption(fixture.scene, "Read").boundsInRoot.center)
            settle(fixture.scene)
            assertEquals(listOf("Forest"), detailRowTitles(fixture.scene))

            tap(fixture.scene, toggle(fixture.scene, "Mark Forest as unread").boundsInRoot.center)
            settle(fixture.scene)
            assertTrue(detailRowTitles(fixture.scene).isEmpty(),
                "Marking the only visible read match unread must empty the filtered list immediately.")
            assertEquals(setOf("ch-4", "ch-10"), library.chapterReads(fixture.workKey).first())
            assertTrue(hasText(fixture.scene, "2 / 11"), "The count follows marks, not filtered row count.")
            assertTrue(hasText(fixture.scene, "No matching chapters"))
            assertTrue(hasText(fixture.scene, "No chapters match the search and read status."))
            capture(fixture.scene, "media-details-read-filter-empty-360")

            tap(fixture.scene, actionNode(fixture.scene, "Clear filters").boundsInRoot.center)
            settle(fixture.scene)
            assertTrue(filterOption(fixture.scene, "All").isSelected())
            assertEquals("", searchFieldText(fixture.scene))
            assertEquals("Harbor", detailRowTitles(fixture.scene).firstOrNull())
            assertTrue(tab(fixture.scene, "Vol 1 · 9").isSelected())
            assertNotNull(actionNodeOrNull(fixture.scene, "Newest first"),
                "Clearing chapter filters must keep the selected order.")
            assertFalse(hasText(fixture.scene, "No matching chapters"))
            assertTrue(fixture.opened.isEmpty(), "Filtering and toggling read state must not open chapters.")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun chapterPickerReadFilterCombinesOrderGroupSearchAndClears() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "picker-filter")
        val vol1 = MediaChapterGroup("v1", "Vol 1")
        val vol2 = MediaChapterGroup("v2", "Vol 2")
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1", number = 1.0, group = vol1),
            MediaChapter(itemId, "ch-2", "Second", "https://example.invalid/2", number = 2.0, group = vol1),
            MediaChapter(itemId, "ch-3", "Third", "https://example.invalid/3", number = 3.0, group = vol1),
            MediaChapter(itemId, "ch-4", "Fourth", "https://example.invalid/4", number = 4.0, group = vol1),
            MediaChapter(itemId, "ch-5", "Fifth", "https://example.invalid/5", number = 5.0, group = vol2),
            MediaChapter(itemId, "ch-6", "Sixth", "https://example.invalid/6", number = 6.0, group = vol2),
        )
        val workKey = workKeyFor("picker-filter", MediaKind.NOVEL)
        val library = MemoryMediaLibraryStore()
        listOf("ch-2", "ch-4", "ch-5", "ch-6").forEach { library.setChapterRead(workKey, it, true) }
        val selected = mutableListOf<Int>()
        var dismissed = 0
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState(), LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(itemId, "Filter Picker", "https://example.invalid/picker-filter"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = { selected += it },
                            onDismiss = { dismissed++ },
                            library = library,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertReadFilterOptions(scene, selectedLabel = "All")
            assertEquals("Vol 1 · 4", tab(scene, "Vol 1 · 4").textLabel())
            assertEquals("Vol 2 · 2", tab(scene, "Vol 2 · 2").textLabel())
            capture(scene, "chapter-picker-read-filter-360")

            tap(scene, actionNode(scene, "Oldest first").boundsInRoot.center)
            settle(scene)
            assertNotNull(actionNodeOrNull(scene, "Newest first"))
            assertTrue(textTop(scene, "Fourth") < textTop(scene, "First"))

            tap(scene, filterOption(scene, "Unread").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "First") && hasText(scene, "Third"))
            assertFalse(hasText(scene, "Second") || hasText(scene, "Fourth"))
            assertTrue(textTop(scene, "Third") < textTop(scene, "First"))

            tap(scene, filterOption(scene, "Read").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Second") && hasText(scene, "Fourth"))
            assertFalse(hasText(scene, "First") || hasText(scene, "Third"))
            assertTrue(textTop(scene, "Fourth") < textTop(scene, "Second"))

            tap(scene, tab(scene, "Vol 2 · 2").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Fifth") && hasText(scene, "Sixth"))
            tap(scene, filterOption(scene, "Unread").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "No matching chapters"))
            assertTrue(hasText(scene, "No unread chapters."))
            capture(scene, "chapter-picker-read-filter-empty-360")
            tap(scene, actionNode(scene, "Clear filters").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Fifth") && hasText(scene, "Sixth"))
            assertTrue(filterOption(scene, "All").isSelected())
            assertTrue(tab(scene, "Vol 2 · 2").isSelected())
            assertNotNull(actionNodeOrNull(scene, "Newest first"),
                "Clearing the read filter must keep the selected group and order.")

            tap(scene, tab(scene, "Vol 1 · 4").boundsInRoot.center)
            settle(scene)
            setSearch(scene, "Third")
            settle(scene)
            tap(scene, filterOption(scene, "Unread").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Third"))
            assertFalse(hasText(scene, "First"))
            tap(scene, filterOption(scene, "Read").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "No matching chapters"))
            assertTrue(hasText(scene, "No chapters match the search and read status."))
            tap(scene, actionNode(scene, "Clear filters").boundsInRoot.center)
            settle(scene)
            assertTrue(filterOption(scene, "All").isSelected())
            assertEquals("", searchFieldText(scene))
            assertTrue(hasText(scene, "First") && hasText(scene, "Fourth"))

            tap(scene, filterOption(scene, "Read").boundsInRoot.center)
            settle(scene)
            tap(scene, pickerRow(scene, "Second").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(1), selected,
                "Selecting a filtered row must dispatch its original source index.")
            assertEquals(1, dismissed)
            assertTrue(library.chapterReads(workKey).first() == setOf("ch-2", "ch-4", "ch-5", "ch-6"),
                "Selecting a filtered row must not change read state.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun chapterPickerReadFilterUpdatesImmediatelyAndRollsBackFailedToggle() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "picker-filter-toggle")
        val chapters = sampleChapters(itemId, "picker-filter-toggle")
        val workKey = workKeyFor("picker-filter-toggle", MediaKind.NOVEL)
        val delegate = MemoryMediaLibraryStore()
        delegate.setChapterRead(workKey, "ch-2", true)
        val store = FailingReadStore(delegate).apply { fail = false }
        val selected = mutableListOf<Int>()
        var dismissed = 0
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderChapterPicker(
                            state = MediaBrowserState(
                                kind = MediaKind.NOVEL,
                                page = MediaBrowserPage.READER,
                                selectedItem = MediaItem(itemId, "Toggle Picker", "https://example.invalid/picker-filter-toggle"),
                                chapters = chapters,
                                chapterIndex = 0,
                            ),
                            onSelect = { selected += it },
                            onDismiss = { dismissed++ },
                            library = store,
                            work = workKey,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            tap(scene, filterOption(scene, "Unread").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "First") && hasText(scene, "Third"))

            tap(scene, toggle(scene, "Mark First as read").boundsInRoot.center)
            settle(scene)
            assertFalse(hasText(scene, "First"), "Marking a visible unread row read must remove it immediately.")
            assertTrue(hasText(scene, "Third"))
            assertEquals(setOf("ch-1", "ch-2"), delegate.chapterReads(workKey).first())
            assertTrue(selected.isEmpty() && dismissed == 0,
                "Toggling read state from a filtered row must not select or dismiss the picker.")

            store.fail = true
            tap(scene, toggle(scene, "Mark Third as read").boundsInRoot.center)
            settle(scene)
            assertTrue(hasText(scene, "Third"), "A failed read write must restore the row under the active filter.")
            assertFalse(delegate.chapterRead(workKey, "ch-3").first())
            val toast = assertNotNull(toasts.current)
            assertTrue(toast.error)
            assertEquals("Chapter read status could not be changed. Try again.", toast.message)
            assertNull(toggle(scene, "Mark Third as read").config.getOrNull(SemanticsProperties.Disabled))
            assertTrue(selected.isEmpty() && dismissed == 0)
            capture(scene, "chapter-picker-read-filter-rollback-360")
        } finally {
            scene.close()
        }
    }

    private class ControlledReadStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        val reads = MutableSharedFlow<Set<String>>(replay = 1)
        override fun chapterReads(key: MediaLibraryWorkKey): Flow<Set<String>> = reads
    }

    private class FailingReadStore(private val delegate: MemoryMediaLibraryStore) : MediaLibraryStore by delegate {
        var fail = true
        override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
            if (fail) error("Simulated chapter read write failure.")
            delegate.setChapterRead(key, chapterId, read)
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    private class DetailsFixture(
        scope: TestScope,
        private val library: MediaLibraryStore,
        workId: String,
        chapterCount: Int = 3,
        customChapters: List<MediaChapter>? = null,
        useWork: Boolean = true,
        height: Int = 1100,
    ) {
        private val itemId = MediaId("demo.plugin", MediaKind.MANGA, workId)
        private val item = MediaItem(itemId, "Read Manga", "https://example.invalid/$workId")
        val chapters = customChapters ?: sampleChapters(itemId, workId, chapterCount)
        private val publisher = "f".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, publisher)
        private val work = if (useWork) MediaLibraryWorkSnapshot(workKey, "Read Manga", listOf("Hana Sato")) else null
        val opened = mutableListOf<Int>()
        val toasts = EviloToastState()
        private val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), scope.backgroundScope)
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        private val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val session = PickerSession(publisher)
        private val sessionImages = images.sessionImages(session)
        val scene = ImageComposeScene(360, height, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = MediaBrowserState(
                                    kind = MediaKind.MANGA,
                                    page = MediaBrowserPage.DETAILS,
                                    selectedItem = item,
                                    chapters = chapters,
                                    chapterListComplete = true,
                                    chapterIndex = 0,
                                    detailsLoaded = true,
                                ),
                                images = sessionImages,
                                onChapter = { opened += it },
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = {},
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = library,
                                work = work,
                                sourceName = "Demo source",
                                downloadSession = session,
                                downloadManager = downloadManager,
                            )
                        }
                    }
                }
            }
        }

        suspend fun close() {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private class PickerSession(private val pub: String) : MediaSourceSession {
        override val verifiedPublisherId: String = pub
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA, MediaKind.NOVEL), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }

    private fun filterOptions(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene)
        .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
        .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

    private fun SemanticsNode.textLabel(): String =
        config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun SemanticsNode.isSelected(): Boolean =
        config.getOrNull(SemanticsProperties.Selected) == true

    private fun filterOption(scene: ImageComposeScene, label: String): SemanticsNode =
        filterOptions(scene).single { it.textLabel() == label }

    private fun assertReadFilterOptions(scene: ImageComposeScene, selectedLabel: String) {
        val options = filterOptions(scene)
        assertEquals(listOf("All", "Unread", "Read"), options.map { it.textLabel() },
            "Read filter options must be labeled All, Unread, and Read.")
        options.forEach { node ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Read filter option must keep a 48dp touch target: ${node.textLabel()} $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Read filter option must stay inside 360dp: ${node.textLabel()} $bounds")
        }
        for (i in options.indices) for (j in i + 1 until options.size) {
            val a = options[i].boundsInRoot
            val b = options[j].boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "Read filter options must not overlap: $a / $b",
            )
        }
        val selected = options.filter { it.isSelected() }
        assertEquals(listOf(selectedLabel), selected.map { it.textLabel() },
            "Exactly the active read filter must expose selected semantics.")
    }

    private fun actionNodeOrNull(scene: ImageComposeScene, label: String): SemanticsNode? =
        nodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null && (
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(label) } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(label) } == true
                )
        }

    private fun actionNode(scene: ImageComposeScene, label: String): SemanticsNode =
        assertNotNull(actionNodeOrNull(scene, label), "Expected action containing \"$label\".")

    private fun tab(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab && node.textLabel() == label
        }

    private fun setSearch(scene: ImageComposeScene, text: String) {
        val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
        assertTrue(field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text)) == true,
            "Chapter search field must accept input.")
    }

    private fun searchFieldText(scene: ImageComposeScene): String =
        nodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }
            ?.config?.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    private fun detailRowTitles(scene: ImageComposeScene): List<String> = nodes(scene)
        .filter { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter" }
        .sortedBy { it.boundsInRoot.top }
        .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() }

    private fun pickerRow(scene: ImageComposeScene, title: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label == "Open chapter" &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }

    private fun pickerRowHasText(scene: ImageComposeScene, title: String, text: String): Boolean =
        pickerRow(scene, title).config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true

    private fun textTop(scene: ImageComposeScene, text: String): Float =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }.boundsInRoot.top

    private fun toggle(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun textCount(scene: ImageComposeScene, text: String): Int = nodes(scene).count { node ->
        node.config.getOrNull(SemanticsProperties.Role) != Role.RadioButton &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun assertTouchTargets(controls: List<SemanticsNode>, width: Float) {
        controls.forEach { node ->
            val bounds = node.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Read toggle needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= width + 0.5f,
                "Read toggle must stay inside ${width.toInt()}dp: $bounds")
        }
        for (i in controls.indices) for (j in i + 1 until controls.size) {
            val a = controls[i].boundsInRoot
            val b = controls[j].boundsInRoot
            assertTrue(
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "Read toggles must not overlap: $a / $b",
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
        repeat(30) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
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

private fun workKeyFor(id: String, kind: MediaKind = MediaKind.MANGA): MediaLibraryWorkKey =
    MediaLibraryWorkKey("src", MediaId("demo.plugin", kind, id), "f".repeat(64))

private fun sampleChapters(itemId: MediaId, workId: String, count: Int = 3): List<MediaChapter> {
    val titles = listOf("First", "Second", "Third")
    return List(count) { index ->
        MediaChapter(itemId, "ch-${index + 1}", titles.getOrElse(index) { "Chapter ${index + 1}" },
            "https://example.invalid/$workId/${index + 1}", number = (index + 1).toDouble())
    }
}
