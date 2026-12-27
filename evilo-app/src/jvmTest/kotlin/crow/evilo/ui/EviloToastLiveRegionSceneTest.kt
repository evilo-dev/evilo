package crow.evilo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloToastLiveRegionSceneTest {
    @Test
    fun errorToastUsesAssertiveAndRegularToastUsesPolite() = runTest {
        val state = EviloToastState()
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides state) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        EviloToastHost(state = state, expanded = false)
                    }
                }
            }
        }
        try {
            state.show("Could not save settings.", error = true)
            settle(scene)
            assertEquals(LiveRegionMode.Assertive, liveRegions(scene).single())

            state.dismiss(state.current!!.id)
            settle(scene)
            assertTrue(liveRegions(scene).isEmpty())

            state.show("Settings saved.")
            settle(scene)
            assertEquals(LiveRegionMode.Polite, liveRegions(scene).single())
        } finally {
            scene.close()
        }
    }

    private fun liveRegions(scene: ImageComposeScene): List<LiveRegionMode> = nodes(scene).mapNotNull { node ->
        node.config.getOrNull(SemanticsProperties.LiveRegion)
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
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
