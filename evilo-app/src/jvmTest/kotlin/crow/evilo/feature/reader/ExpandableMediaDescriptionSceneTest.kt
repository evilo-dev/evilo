package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.LocalEviloPageActive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ExpandableMediaDescriptionSceneTest {
    @Test
    fun overflowDescriptionExposesButtonRoleAndExpandedState() = runTest {
        var active by mutableStateOf(true)
        val scene = scene(description = "A detailed synopsis sentence that repeats for layout. ".repeat(12), active = { active })
        try {
            settle(scene)
            val collapsed = toggle(scene)
            assertEquals(Role.Button, collapsed.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Expand description", collapsed.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("Description collapsed", collapsed.config.getOrNull(SemanticsProperties.StateDescription))

            tap(scene, collapsed.boundsInRoot.center)
            settle(scene)
            val expanded = toggle(scene)
            assertEquals("Collapse description", expanded.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("Description expanded", expanded.config.getOrNull(SemanticsProperties.StateDescription))

            active = false
            settle(scene)
            val disabled = toggle(scene)
            assertNotNull(disabled.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, disabled.boundsInRoot.center)
            settle(scene)
            assertEquals("Description expanded", toggle(scene).config.getOrNull(SemanticsProperties.StateDescription))
        } finally {
            scene.close()
        }
    }

    @Test
    fun shortDescriptionExposesNoToggle() = runTest {
        val scene = scene(description = "Short synopsis.", active = { true })
        try {
            settle(scene)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button
            })
        } finally {
            scene.close()
        }
    }

    private fun TestScope.scene(description: String, active: () -> Boolean): ImageComposeScene =
        ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloPageActive provides active()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            ExpandableMediaDescription(description = description, workKey = "work-1")
                        }
                    }
                }
            }
        }

    private fun toggle(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button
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
}
