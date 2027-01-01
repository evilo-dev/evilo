package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaDetailLayoutSceneTest {
    private class Fixture(scope: TestScope, landscape: Boolean = false, count: Int = 30) {
        val mode = mutableStateOf(DetailScrollMode.PIN_DESCRIPTION)
        val readLabel = mutableStateOf<String?>(null)
        val favorite = mutableStateOf<DetailFavoriteAction?>(null)
        val suppress = mutableStateOf(false)
        var reads = 0
        lateinit var list: LazyListState
        val scene = ImageComposeScene(if (landscape) 640 else 360, if (landscape) 320 else 600,
            coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, if (landscape) 1.6f else 1f)) {
                EviloTheme(darkTheme = false) {
                    list = rememberLazyListState()
                    MediaDetailLayout(mode.value, list, pagePadding = 16.dp, readLabel = readLabel.value,
                        reserveReadAction = true, headerMinimum = 100.dp, video = false, enabled = true,
                        onRead = { reads++ }, longList = count > 30, favorite = favorite.value, suppressActions = suppress.value,
                        header = { limit -> Text("Cover", Modifier.fillMaxWidth().height(minOf(limit, 100.dp))) },
                        metadata = { Text("Tags", Modifier.height(32.dp)) },
                        description = {
                            Column {
                                Text("Summary", Modifier.height(64.dp))
                                if (landscape) {
                                    repeat(8) { Text("Line $it", Modifier.height(48.dp)) }
                                    Text("Last line", Modifier.height(48.dp))
                                }
                            }
                        }) {
                        items(count, key = { "chapter-$it" }) { Text("Chapter $it", Modifier.fillMaxWidth().height(56.dp)) }
                    }
                }
            }
        }

        fun visible(label: String): SemanticsNode? {
            val matches = mutableListOf<SemanticsNode>()
            fun visit(node: SemanticsNode) {
                if ((node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true) &&
                    node.boundsInRoot.height > 0f) matches.add(node)
                node.children.forEach(::visit)
            }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
            return if (matches.isEmpty()) null else matches.single()
        }

        fun scrollingParent(label: String) = generateSequence(checkNotNull(visible(label)).parent) { it.parent }
            .first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
    }

    @Test
    fun fifteenHundredChaptersJumpToBothEdgesAndBackToTheSameOffset() = runTest {
        val fixture = Fixture(this, count = 1581)
        fun click(label: String) {
            val node = checkNotNull(fixture.visible(label)) { "Missing $label" }
            assertTrue(node.boundsInRoot.height >= 47.5f)
            node.config[SemanticsActions.OnClick].action!!.invoke()
        }
        try {
            settle(fixture.scene)
            fixture.list.scrollToItem(745, 17)
            settle(fixture.scene)
            click("Go to bottom"); settle(fixture.scene)
            assertFalse(fixture.list.canScrollForward)
            assertTrue(fixture.visible("Chapter 1580") != null)
            click("Go to top"); settle(fixture.scene)
            assertFalse(fixture.list.canScrollBackward)
            click("Return to saved position"); settle(fixture.scene)
            assertEquals(745, fixture.list.firstVisibleItemIndex)
            assertEquals(17, fixture.list.firstVisibleItemScrollOffset)
            assertEquals(null, fixture.visible("Return to saved position"))
        } finally { fixture.scene.close() }
    }

    @Test
    fun onlyTheChosenPrefixStaysInPlaceAndUnpinningAtTheTopRevealsItAgain() = runTest {
        val fixture = Fixture(this)
        val prefix = listOf("Cover", "Tags", "Summary")
        try {
            for ((mode, pinned) in listOf(DetailScrollMode.PIN_DESCRIPTION to 3, DetailScrollMode.PIN_TAGS to 2,
                DetailScrollMode.PIN_COVER to 1, DetailScrollMode.PAGE to 0)) {
                fixture.mode.value = mode
                settle(fixture.scene)
                val before = prefix.associateWith { checkNotNull(fixture.visible(it)).boundsInRoot }
                assertFalse(fixture.list.canScrollBackward, "Switching to $mode must not skip released rows.")
                fixture.list.scrollToItem(12)
                settle(fixture.scene)
                assertTrue(fixture.list.canScrollBackward)
                for ((index, label) in prefix.withIndex()) {
                    val expected = if (index < pinned) before[label] else null
                    assertEquals(expected, fixture.visible(label)?.boundsInRoot, "$mode: $label")
                }
                fixture.list.scrollToItem(0)
                settle(fixture.scene)
            }
        } finally { fixture.scene.close() }
    }

    @Test
    fun lateReadActionDoesNotMoveChaptersOrCoverTheLastOne() = runTest {
        val fixture = Fixture(this)
        try {
            settle(fixture.scene)
            val first = checkNotNull(fixture.visible("Chapter 0")).boundsInRoot
            assertEquals(null, fixture.visible("Resume"))
            fixture.readLabel.value = "Resume"
            settle(fixture.scene)
            val action = checkNotNull(fixture.visible("Resume"))
            val actionBounds = action.boundsInRoot
            assertTrue(actionBounds.height >= 51.5f)
            assertEquals(first, fixture.visible("Chapter 0")?.boundsInRoot)
            val listBottom = fixture.scrollingParent("Chapter 0").boundsInRoot.bottom
            assertTrue(listBottom <= actionBounds.top - 11.5f, "Chapters must end above the action, not behind it.")
            val visible = (0..29).mapNotNull { fixture.visible("Chapter $it") }
            assertTrue(visible.all { it.boundsInRoot.bottom <= listBottom + 0.5f })
            assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(1, fixture.reads)
            fixture.list.scrollToItem(fixture.list.layoutInfo.totalItemsCount - 1)
            settle(fixture.scene)
            assertFalse(fixture.list.canScrollForward)
            assertEquals(null, fixture.visible("Resume"))
            assertTrue(checkNotNull(fixture.visible("Chapter 29")).boundsInRoot.bottom < actionBounds.top)
            fixture.list.scrollToItem(0)
            settle(fixture.scene)
            assertTrue(fixture.visible("Resume") != null)
        } finally { fixture.scene.close() }
    }

    @Test
    fun favoriteCanArriveFirstAndTheWholeRowYieldsToSelectionInEveryPinMode() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.favorite.value = DetailFavoriteAction(selected = true, enabled = true, onToggle = {}, onCategories = {})
            for (mode in DetailScrollMode.entries) {
                fixture.mode.value = mode
                fixture.readLabel.value = null
                settle(fixture.scene)
                val first = checkNotNull(fixture.visible("Chapter 0")).boundsInRoot
                assertTrue(fixture.visible("Remove from favorites") != null)
                fixture.readLabel.value = "Resume"
                val widths = mutableListOf<Float>()
                settle(fixture.scene) {
                    val read = fixture.visible("Resume")?.boundsInRoot ?: return@settle
                    if (read.width <= 0f) return@settle
                    val folder = checkNotNull(fixture.visible("Categories")).boundsInRoot
                    assertTrue(read.left >= folder.right + 7.5f, "$mode: Resume crossed the folder gap: $folder / $read")
                    widths += read.width
                }
                val fullWidth = checkNotNull(fixture.visible("Resume")).boundsInRoot.width
                assertTrue(widths.any { it < fullWidth - 0.5f }, "$mode: expected a partially expanded reading action")
                assertEquals(first, fixture.visible("Chapter 0")?.boundsInRoot, "$mode should not shift when Resume arrives")
                val bottom = fixture.scrollingParent("Chapter 0").boundsInRoot.bottom
                for (label in listOf("Remove from favorites", "Categories", "Resume")) {
                    assertTrue(checkNotNull(fixture.visible(label)).boundsInRoot.top > bottom, "$mode: $label")
                }
                fixture.suppress.value = true
                settle(fixture.scene)
                assertEquals(null, fixture.visible("Remove from favorites"))
                assertEquals(null, fixture.visible("Categories"))
                assertEquals(null, fixture.visible("Resume"))
                fixture.suppress.value = false
                settle(fixture.scene)
            }
        } finally { fixture.scene.close() }
    }

    @Test
    fun scrollingInBothDirectionsMovesTheWholeActionRowInEveryPinMode() = runTest {
        val fixture = Fixture(this)
        val actions = listOf("Remove from favorites", "Categories", "Resume")
        try {
            fixture.favorite.value = DetailFavoriteAction(selected = true, enabled = true, onToggle = {}, onCategories = {})
            fixture.readLabel.value = "Resume"
            for (mode in DetailScrollMode.entries) {
                fixture.mode.value = mode
                settle(fixture.scene)
                val list = fixture.scrollingParent("Chapter 0")
                val scroll = list.config[SemanticsActions.ScrollBy].action!!
                fun checkRow(visible: Boolean) {
                    for (label in actions) {
                        val bounds = fixture.visible(label)?.boundsInRoot
                        assertEquals(visible, bounds != null, "$mode: $label at row ${fixture.list.firstVisibleItemIndex}")
                        if (bounds != null) assertTrue(bounds.top >= list.boundsInRoot.bottom + 11.5f, "$mode: $label")
                    }
                }
                fun move(by: Float) {
                    assertTrue(scroll(0f, by))
                    settle(fixture.scene)
                }
                checkRow(true)
                move(360f)
                assertTrue(fixture.list.canScrollBackward && fixture.list.canScrollForward)
                checkRow(false)
                move(-120f)
                assertTrue(fixture.list.canScrollBackward && fixture.list.canScrollForward)
                checkRow(true)
                move(4_000f)
                assertFalse(fixture.list.canScrollForward)
                checkRow(false)
                assertTrue(fixture.visible("Chapter 29") != null)
                move(-4_000f)
                assertFalse(fixture.list.canScrollBackward)
                checkRow(true)
            }
        } finally { fixture.scene.close() }
    }

    @Test
    fun oversizedPinnedTextScrollsWithoutMovingTheCoverOrChapterList() = runTest {
        val fixture = Fixture(this, landscape = true)
        try {
            settle(fixture.scene)
            val cover = checkNotNull(fixture.visible("Cover")).boundsInRoot
            val chapter = checkNotNull(fixture.visible("Chapter 0")).boundsInRoot
            assertTrue(chapter.height >= 55.5f)
            assertTrue(fixture.scrollingParent("Chapter 0").boundsInRoot.height >= 127.5f)
            val text = fixture.scrollingParent("Tags")
            assertTrue(text.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 600f))
            settle(fixture.scene)
            assertTrue(fixture.visible("Last line") != null)
            assertEquals(cover, fixture.visible("Cover")?.boundsInRoot)
            assertEquals(chapter, fixture.visible("Chapter 0")?.boundsInRoot)
            assertFalse(fixture.list.canScrollBackward)
        } finally { fixture.scene.close() }
    }

    private fun TestScope.settle(scene: ImageComposeScene, afterFrame: () -> Unit = {}) {
        repeat(28) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            afterFrame()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
