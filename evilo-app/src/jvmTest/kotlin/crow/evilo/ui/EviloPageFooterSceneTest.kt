package crow.evilo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloPageFooterSceneTest {
    @Test
    fun pageFooterTransitionsAcrossStatesAndTriggersCallbacks() = runTest {
        var state by mutableStateOf(PageFooterState.More)
        var moreClicks = 0
        var retryClicks = 0
        val scene = ImageComposeScene(400, 160, coroutineContext = backgroundScope.coroutineContext) {
            MaterialTheme {
                EviloPageFooter(
                    state = state,
                    enabled = true,
                    moreLabel = "Load more",
                    onMore = { moreClicks++ },
                    endLabel = "End of list",
                ) {
                    EviloInlineRetry(
                        message = "Failed to load more items",
                        retryLabel = "Retry",
                        enabled = true,
                        onRetry = { retryClicks++ },
                    )
                }
            }
        }
        try {
            settle(scene)
            val moreButton = findButton(scene, "Load more")
            assertNotNull(moreButton, "More state should expose the Load more button.")
            moreButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertEquals(1, moreClicks)

            state = PageFooterState.Loading
            frame(scene)
            val outgoingMore = findButton(scene, "Load more")
            if (outgoingMore != null) {
                assertTrue(
                    outgoingMore.config.getOrNull(SemanticsProperties.Disabled) != null,
                    "Outgoing More button must be disabled while fading out.",
                )
            }
            settle(scene)
            assertNull(findButton(scene, "Load more"), "Load more button should disappear once Loading settles.")

            state = PageFooterState.Error
            settle(scene)
            val retryButton = findButton(scene, "Retry")
            assertNotNull(retryButton, "Error state should render the inline Retry button.")
            val centerX = (retryButton.boundsInRoot.left + retryButton.boundsInRoot.right) / 2f
            assertTrue(
                abs(centerX - 200f) <= 4f,
                "EviloInlineRetry button should be horizontally centered in the 400px footer (actual center=$centerX).",
            )
            retryButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertEquals(1, retryClicks)

            state = PageFooterState.End
            settle(scene)
            assertTrue(hasText(scene, "End of list"), "End state should display endLabel.")

            state = PageFooterState.Hidden
            settle(scene)
            assertTrue(!hasText(scene, "End of list"), "Hidden state should clear footer text after exit.")
        } finally {
            scene.close()
        }
    }

    private fun findButton(scene: ImageComposeScene, label: String): SemanticsNode? =
        allNodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun hasText(scene: ImageComposeScene, expected: String): Boolean =
        allNodes(scene).any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == expected } == true
        }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            result += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) { frame(scene) }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }
}
