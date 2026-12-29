package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Density
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class NovelReaderSearchSceneTest {
    @Test
    fun highlightBuilderClipsMatchesToFragmentsAndMarksCurrent() {
        val currentStyle = SpanStyle(color = Color.Red)
        val otherStyle = SpanStyle(color = Color.Blue)
        val matches = listOf(
            NovelChapterSearchMatch(100, 104),
            NovelChapterSearchMatch(106, 110),
            NovelChapterSearchMatch(108, 120),
        )
        val annotated = buildNovelSearchAnnotatedText(
            displayed = "abcdefghij",
            sourceStart = 100,
            matches = matches,
            current = matches[1],
            currentStyle = currentStyle,
            otherStyle = otherStyle,
        )
        assertEquals("abcdefghij", annotated.text)
        val current = annotated.spanStyles.single { it.item.color == Color.Red }
        assertEquals(6, current.start)
        assertEquals(10, current.end)
        val otherRanges = annotated.spanStyles.filter { it.item.color == Color.Blue }
            .map { it.start to it.end }.sortedWith(compareBy({ it.first }, { it.second }))
        assertEquals(listOf(0 to 4, 8 to 10), otherRanges)

        val before = buildNovelSearchAnnotatedText("xyz", 10, matches, matches[1], currentStyle, otherStyle)
        assertEquals("xyz", before.text)
        assertTrue(before.spanStyles.isEmpty())

        val empty = buildNovelSearchAnnotatedText("", 100, matches, matches[1], currentStyle, otherStyle)
        assertEquals(" ", empty.text)
        assertTrue(empty.spanStyles.isEmpty())
    }

    @Test
    fun searchPanelWrapsActionsAtNarrowWidthAndFiresEachOnce() = runTest {
        val text = "star night star morning STAR evening star"
        var query by mutableStateOf("star")
        var previous = 0
        var next = 0
        var close = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            NovelReaderSearchPanel(
                                query = query,
                                result = searchNovelChapter(text, query),
                                currentIndex = 1,
                                enabled = true,
                                onQueryChange = { query = it },
                                onPrevious = { previous++ },
                                onNext = { next++ },
                                onClose = { close++ },
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            assertNotNull(textNode(scene, "2 / 4"), "Current and total match count must be visible.")
            val controls = listOf(
                "Previous match" to control(scene, "Previous match"),
                "Next match" to control(scene, "Next match"),
                "Close search" to control(scene, "Close search"),
            )
            assertTouchTargets(controls, 360f)
            capture(scene, "novel-reader-search-360")

            controls.forEach { (label, node) ->
                tap(scene, node.boundsInRoot.center)
                settle(scene)
                when (label) {
                    "Previous match" -> assertEquals(1, previous)
                    "Next match" -> assertEquals(1, next)
                    "Close search" -> assertEquals(1, close)
                }
            }
            assertEquals(listOf(1, 1, 1), listOf(previous, next, close))
        } finally {
            scene.close()
        }
    }

    @Test
    fun searchPanelShowsBlankNoMatchAndTruncatedStates() = runTest {
        var query by mutableStateOf("")
        var result by mutableStateOf(NovelChapterSearchResult.Empty)
        var previous = 0
        var next = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        NovelReaderSearchPanel(
                            query = query,
                            result = result,
                            currentIndex = 0,
                            enabled = true,
                            onQueryChange = { query = it },
                            onPrevious = { previous++ },
                            onNext = { next++ },
                            onClose = {},
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(textNode(scene, "No matches") == null)
            var previousNode = control(scene, "Previous match")
            var nextNode = control(scene, "Next match")
            assertNotNull(previousNode.config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(nextNode.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, previousNode.boundsInRoot.center)
            settle(scene)
            assertEquals(0, previous, "Disabled match controls must not act.")

            query = "missing"
            result = searchNovelChapter("star night", query)
            settle(scene)
            assertNotNull(textNode(scene, "No matches"))
            previousNode = control(scene, "Previous match")
            nextNode = control(scene, "Next match")
            assertNotNull(previousNode.config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(nextNode.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, nextNode.boundsInRoot.center)
            settle(scene)
            assertEquals(0, next, "Disabled match controls must not act.")

            query = "star"
            result = NovelChapterSearchResult(
                query = query,
                matches = List(500) { index -> NovelChapterSearchMatch(index * 2, index * 2 + 1) },
                truncated = true,
            )
            settle(scene)
            assertNotNull(textNode(scene, "1 / 500+"), "Bounded scans must expose their truncated count.")
            previousNode = control(scene, "Previous match")
            assertTrue(previousNode.config.getOrNull(SemanticsProperties.Disabled) == null)
            tap(scene, previousNode.boundsInRoot.center)
            settle(scene)
            assertEquals(1, previous)

            val field = nodes(scene).firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertNotNull(field, "Search field must expose editable text semantics.")
            field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("star night"))
            settle(scene)
            assertEquals("star night", query)
        } finally {
            scene.close()
        }
    }

    @Test
    fun searchEntryOnlyAppearsWhenAvailableAndFiresOnce() = runTest {
        val itemId = MediaId("novel.plugin", MediaKind.NOVEL, "book-search")
        val item = MediaItem(itemId, "Search Novel", "https://example.invalid/book-search")
        val chapters = List(5) { index ->
            MediaChapter(itemId, "ch-${index + 1}", "Chapter ${index + 1}", "https://example.invalid/${index + 1}")
        }
        val browserState = MediaBrowserState(
            kind = MediaKind.NOVEL,
            page = MediaBrowserPage.READER,
            selectedItem = item,
            chapters = chapters,
            chapterIndex = 2,
        )
        var searchAvailable by mutableStateOf(true)
        var searches = 0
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
                            onChapter = {},
                            onChapters = {},
                            onSettings = {},
                            ttsSupported = true,
                            ttsActive = false,
                            onToggleTts = {},
                            searchAvailable = searchAvailable,
                            searchActive = true,
                            onSearch = { searches++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val controls = listOf(
                "Previous" to control(scene, "Previous"),
                "Search in chapter" to control(scene, "Search in chapter"),
                "Chapters" to control(scene, "Chapters"),
                "Read aloud" to control(scene, "Read aloud"),
                "Appearance" to control(scene, "Appearance"),
                "Next" to control(scene, "Next"),
            )
            assertTouchTargets(controls, 360f)
            capture(scene, "novel-reader-search-entry-360")
            tap(scene, control(scene, "Search in chapter").boundsInRoot.center)
            settle(scene)
            assertEquals(1, searches, "Search entry must fire once per tap.")

            searchAvailable = false
            settle(scene)
            assertTrue(
                nodes(scene).none { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.ContentDescription)
                            ?.any { it == "Search in chapter" } == true
                },
                "Text-less novel chapters must not show the search entry.",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun searchTargetJumpsPagedAndContinuousTextAndReportsVisibleText() = runTest {
        val sentence = "The search anchor sits inside this repeated sentence for chapter lookup. "
        val text = (sentence.repeat(10) + "\n\n").repeat(6)
        val matches = searchNovelChapter(text, "anchor").matches
        assertTrue(matches.size > 3)
        val firstMatch = matches.first()
        val targetMatch = matches[matches.size / 2]

        var pagedTarget by mutableStateOf<NovelReaderSearchTarget?>(null)
        val pagedReports = mutableListOf<NovelReaderPosition>()
        val pagedVisible = mutableListOf<Int>()
        val pagedScene = ImageComposeScene(360, 520, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                NovelReaderContent(
                    text, "chapter-paged", ReaderSettings(layout = ReaderLayout.PAGED), "system",
                    anchor = NovelReaderAnchor(), active = true,
                    onPosition = { pagedReports += it },
                    onVisibleText = { pagedVisible += it },
                    onTap = {},
                    searchMatches = matches,
                    searchCurrent = targetMatch,
                    searchTarget = pagedTarget,
                )
            }
        }
        try {
            settle(pagedScene)
            assertTrue(pagedReports.isNotEmpty(), "Initial paged position must be reported.")
            assertEquals(0, pagedReports.last().pageIndex)
            pagedTarget = NovelReaderSearchTarget(1, targetMatch.start)
            settle(pagedScene)
            val jumped = pagedReports.last()
            assertTrue(jumped.pageIndex > 0)
            assertTrue(targetMatch.start in jumped.pageStart until jumped.pageEnd)
            assertTrue(pagedVisible.isNotEmpty())
            assertEquals(jumped.pageStart, pagedVisible.last(),
                "Paged search jump must report the visible page text consistently.")
            pagedTarget = NovelReaderSearchTarget(2, firstMatch.start)
            settle(pagedScene)
            val back = pagedReports.last()
            assertEquals(0, back.pageIndex)
            assertTrue(firstMatch.start in back.pageStart until back.pageEnd)
        } finally {
            pagedScene.close()
        }

        var continuousTarget by mutableStateOf<NovelReaderSearchTarget?>(null)
        val continuousReports = mutableListOf<NovelReaderPosition>()
        val continuousVisible = mutableListOf<Int>()
        val continuousScene = ImageComposeScene(360, 520, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                NovelReaderContent(
                    text, "chapter-continuous",
                    ReaderSettings(layout = ReaderLayout.CONTINUOUS, direction = ReaderDirection.VERTICAL),
                    "system",
                    anchor = NovelReaderAnchor(), active = true,
                    onPosition = { continuousReports += it },
                    onVisibleText = { continuousVisible += it },
                    onTap = {},
                    searchMatches = matches,
                    searchCurrent = targetMatch,
                    searchTarget = continuousTarget,
                )
            }
        }
        try {
            settle(continuousScene)
            assertTrue(continuousReports.isNotEmpty())
            assertEquals(0, continuousReports.last().pageIndex)
            continuousTarget = NovelReaderSearchTarget(1, targetMatch.start)
            settle(continuousScene)
            val jumped = continuousReports.last()
            assertTrue(jumped.pageIndex > 0)
            assertTrue(targetMatch.start in jumped.pageStart until jumped.pageEnd)
            val anchor = jumped.anchor.textCharacter
            assertTrue(anchor <= targetMatch.start)
            assertTrue(targetMatch.start - anchor < 400, "Anchor $anchor should stay near match ${targetMatch.start}")
            assertTrue(continuousVisible.isNotEmpty())
            assertEquals(anchor, continuousVisible.last(),
                "Continuous search jump must report the visible text at the match line.")
            assertFalse(jumped.anchor.trailingUnitIndex != null)
        } finally {
            continuousScene.close()
        }
    }

    private fun control(
        scene: ImageComposeScene,
        description: String,
    ): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
    }

    private fun textNode(scene: ImageComposeScene, value: String): SemanticsNode? =
        nodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
        }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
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

    private fun TestScope.tap(scene: ImageComposeScene, point: androidx.compose.ui.geometry.Offset) {
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, point)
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
