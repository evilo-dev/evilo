package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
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
class AnimeStreamContentSemanticsSceneTest {
    @Test
    fun streamTapSemanticsHasRoleLabelAndHonorsActivePage() = runTest {
        var active by mutableStateOf(true)
        var taps = 0
        val scene = ImageComposeScene(200, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(
                        Modifier
                            .size(140.dp)
                            .then(
                                Modifier.animeStreamTapSemantics(active, "Show or hide reader controls") { taps++ },
                            ),
                    )
                }
            }
        }
        try {
            settle(scene)
            val node = clickableNode(scene)
            assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Show or hide reader controls", node.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals(true, node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke())
            assertEquals(1, taps)

            active = false
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.OnClick) != null })
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsProperties.Role) == Role.Button })
            assertEquals(1, taps)
        } finally {
            scene.close()
        }
    }

    private fun clickableNode(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick)?.label == "Show or hide reader controls"
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(12) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
