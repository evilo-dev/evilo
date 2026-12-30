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
    private class Fixture(scope: TestScope, landscape: Boolean = false) {
        val mode = mutableStateOf(DetailScrollMode.PIN_DESCRIPTION)
        val readLabel = mutableStateOf<String?>(null)
        var reads = 0
        lateinit var list: LazyListState
        val scene = ImageComposeScene(if (landscape) 640 else 360, if (landscape) 320 else 600,
            coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, if (landscape) 1.6f else 1f)) {
                EviloTheme(darkTheme = false) {
                    list = rememberLazyListState()
                    MediaDetailLayout(mode.value, list, pagePadding = 16.dp, readLabel = readLabel.value,
                        reserveReadAction = true, headerMinimum = 100.dp, video = false, enabled = true,
                        onRead = { reads++ },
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
                        items(30, key = { "chapter-$it" }) { Text("Chapter $it", Modifier.fillMaxWidth().height(56.dp)) }
                    }
                }
            }
        }

        fun visible(label: String): SemanticsNode? {
            val matches = mutableListOf<SemanticsNode>()
            fun visit(node: SemanticsNode) {
                if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true &&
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

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(28) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
