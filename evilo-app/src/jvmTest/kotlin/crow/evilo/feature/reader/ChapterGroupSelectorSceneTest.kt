package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class ChapterGroupSelectorSceneTest {
    @Test
    fun groupPillsKeepAccessibleHeightLabelsAndSelection() = runTest {
        val groups = listOf(
            ChapterGroup(ChapterGroupId("chapter.group", "vol-1"), "Vol 1", 2),
            ChapterGroup(ChapterGroupId("chapter.group", "vol-2"), "Vol 2", 3),
        )
        for ((width, dark, scale) in listOf(
            Triple(360, false, 1f),
            Triple(360, false, 2f),
            Triple(640, true, 1f),
        )) {
            val selectedCalls = mutableListOf<ChapterGroupId>()
            val scene = ImageComposeScene(width, 200, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    EviloTheme(darkTheme = dark) {
                        ChapterGroupSelector(
                            groups = groups,
                            selectedGroup = groups.first().id,
                            onSelect = { selectedCalls += it },
                            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                            horizontalPadding = 16.dp,
                        )
                    }
                }
            }
            try {
                settle(scene)
                val tabs = tabs(scene)
                assertEquals(2, tabs.size)
                assertTrue(tabs.all { it.boundsInRoot.height >= 47f },
                    "Chapter group pills must keep at least 48dp touch height.")
                assertTrue(tabs.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width + 1f })
                if (scale == 1f) {
                    assertEquals(16f, tabs.first().boundsInRoot.left, 1f)
                    assertEquals(width - 16f, tabs.last().boundsInRoot.right, 1f,
                        "Two short groups must divide the whole card rather than cluster at its leading edge")
                    assertEquals(tabs.first().boundsInRoot.width, tabs.last().boundsInRoot.width, 1f)
                }
                assertEquals("Vol 1 · 2", label(tabs.first()))
                assertEquals("Vol 2 · 3", label(tabs.last()))
                assertTrue(tabs.first().config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(tabs.last().config.getOrNull(SemanticsProperties.Selected) != true)
                assertLabelsReadable(scene, setOf("Vol 1 · 2", "Vol 2 · 3"))
                capture(scene, "chapter-groups-$width-${scale}-$dark")

                tap(scene, tabs.last())
                settle(scene)
                assertEquals(listOf(groups.last().id), selectedCalls)
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun ungroupedLabelDisabledInputAndSingleGroupStayCorrect() = runTest {
        val ungroupedId = ChapterGroupId("<host>", "ungrouped")
        val groups = listOf(
            ChapterGroup(ChapterGroupId("chapter.group", "vol-1"), "Vol 1", 2),
            ChapterGroup(ChapterGroupId("chapter.group", "vol-2"), "Vol 2", 3),
            ChapterGroup(ungroupedId, null, 1),
        )
        val calls = mutableListOf<ChapterGroupId>()
        val scene = ImageComposeScene(640, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                ChapterGroupSelector(
                    groups = groups,
                    selectedGroup = ungroupedId,
                    onSelect = { calls += it },
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    horizontalPadding = 16.dp,
                )
            }
        }
        try {
            settle(scene)
            val tabs = tabs(scene)
            assertEquals(3, tabs.size)
            assertTrue(tabs.any { label(it) == "Ungrouped · 1" })
            assertTrue(tabs.first { label(it) == "Ungrouped · 1" }.config.getOrNull(SemanticsProperties.Selected) == true)
            capture(scene, "chapter-groups-ungrouped-640")
        } finally {
            scene.close()
        }

        val disabled = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                ChapterGroupSelector(
                    groups = groups.take(2),
                    selectedGroup = groups.first().id,
                    onSelect = { calls += it },
                    enabled = false,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    horizontalPadding = 16.dp,
                )
            }
        }
        try {
            settle(disabled)
            val tabs = tabs(disabled)
            assertEquals(2, tabs.size)
            assertTrue(tabs.all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            tap(disabled, tabs.last())
            settle(disabled)
            assertTrue(calls.isEmpty(), "Disabled group tabs must ignore pointer input.")
            capture(disabled, "chapter-groups-disabled-360")
        } finally {
            disabled.close()
        }

        val single = ImageComposeScene(360, 160, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                ChapterGroupSelector(
                    groups = groups.take(1),
                    selectedGroup = groups.first().id,
                    onSelect = { calls += it },
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                )
            }
        }
        try {
            settle(single)
            assertTrue(tabs(single).isEmpty(), "A single group must not show a selector.")
            assertTrue(allNodes(single).none { it.config.getOrNull(SemanticsActions.OnClick) != null })
        } finally {
            single.close()
        }
    }

    @Test
    fun longGroupNamesCapWidthAndEllipsizeWithinViewport() = runTest {
        val longName = "A very long chapter group name that should truncate cleanly inside the pill"
        val groups = listOf(
            ChapterGroup(ChapterGroupId("chapter.group", "long"), longName, 12),
            ChapterGroup(ChapterGroupId("chapter.group", "short"), "Vol 2", 3),
        )
        val selected = mutableListOf<ChapterGroupId>()
        val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                EviloTheme(darkTheme = false) {
                    ChapterGroupSelector(
                        groups = groups,
                        selectedGroup = groups.first().id,
                        onSelect = { selected += it },
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                        horizontalPadding = 16.dp,
                    )
                }
            }
        }
        try {
            settle(scene)
            val tabs = tabs(scene)
            assertEquals(2, tabs.size)
            val longTab = tabs.first { label(it) == "$longName · 12" }
            assertTrue(longTab.boundsInRoot.width <= 280.5f,
                "Long group pill must be width-capped: ${longTab.boundsInRoot}")
            assertTrue(longTab.boundsInRoot.left >= -0.5f && longTab.boundsInRoot.right <= 360.5f,
                "Long group pill must fit inside 360dp: ${longTab.boundsInRoot}")
            val layouts = mutableListOf<TextLayoutResult>()
            allNodes(scene).forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            val longLayout = layouts.single { it.layoutInput.text.text == "$longName · 12" }
            assertTrue(longLayout.isLineEllipsized(0) || longLayout.multiParagraph.didExceedMaxLines,
                "Long group label must ellipsize instead of clipping.")
            assertLabelsReadable(scene, setOf("Vol 2 · 3"))
            capture(scene, "chapter-groups-long-360-2x")

            tap(scene, longTab)
            settle(scene)
            assertEquals(listOf(groups.first().id), selected)
        } finally {
            scene.close()
        }
    }

    @Test
    fun selectedGroupScrollsIntoViewWhenManyGroupsExist() = runTest {
        val groups = (1..8).map { index ->
            ChapterGroup(ChapterGroupId("chapter.group", "g$index"), "Volume $index", index)
        }
        val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                ChapterGroupSelector(
                    groups = groups,
                    selectedGroup = groups.last().id,
                    onSelect = {},
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    horizontalPadding = 16.dp,
                )
            }
        }
        try {
            settle(scene)
            val selected = tabs(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.Selected) == true }
            assertTrue(selected != null, "Selected last group must be composed after initial scroll.")
            assertTrue(selected.boundsInRoot.left >= -0.5f && selected.boundsInRoot.right <= 360.5f,
                "Selected last group must be visible in the 360dp viewport: ${selected.boundsInRoot}")
            capture(scene, "chapter-groups-selected-last-360")
        } finally {
            scene.close()
        }
    }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun tabs(scene: ImageComposeScene): List<SemanticsNode> = allNodes(scene)
        .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
        .sortedBy { it.boundsInRoot.left }

    private fun label(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun assertLabelsReadable(scene: ImageComposeScene, labels: Set<String>) {
        val layouts = mutableListOf<TextLayoutResult>()
        allNodes(scene).forEach { node ->
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        }
        val matching = layouts.filter { it.layoutInput.text.text in labels }
        assertEquals(labels.size, matching.size)
        assertTrue(matching.none { layout ->
            layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                (0 until layout.lineCount).any { line ->
                    layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                }
        }, "Chapter group labels must stay readable without clipping.")
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
