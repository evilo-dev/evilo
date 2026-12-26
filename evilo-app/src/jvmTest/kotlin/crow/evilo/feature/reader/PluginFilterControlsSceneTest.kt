package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginFilterControlsSceneTest {
    @Test
    fun toggleAndRangeExposeLabelsAndValueState() = runTest {
        var toggle by mutableStateOf(false)
        var number by mutableStateOf(5.0)
        var enabled by mutableStateOf(true)
        val toggleChanges = mutableListOf<Boolean>()
        val numberChanges = mutableListOf<Double>()
        val scene = ImageComposeScene(360, 400, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PluginFilterToggleControl(
                            label = "Include completed",
                            checked = toggle,
                            enabled = enabled,
                            onCheckedChange = {
                                toggle = it
                                toggleChanges += it
                            },
                        )
                        PluginFilterRangeControl(
                            label = "Minimum score",
                            number = number,
                            min = 0.0,
                            max = 10.0,
                            step = 1.0,
                            enabled = enabled,
                            onNumberChange = {
                                number = it
                                numberChanges += it
                            },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "plugin-filter-controls-360")
            val toggleNode = toggleNode(scene)
            assertEquals("Include completed", toggleNode.config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            assertEquals(ToggleableState.Off, toggleNode.config.getOrNull(SemanticsProperties.ToggleableState))
            tap(scene, toggleNode.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(true), toggleChanges)
            assertEquals(ToggleableState.On, toggleNode(scene).config.getOrNull(SemanticsProperties.ToggleableState))

            val rangeNode = rangeNode(scene)
            assertEquals("Minimum score", rangeNode.config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            assertEquals("Current value: 5.0", rangeNode.config.getOrNull(SemanticsProperties.StateDescription))
            val info = rangeNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            assertNotNull(info)
            assertEquals(0f, info.range.start)
            assertEquals(10f, info.range.endInclusive)
            assertEquals(5f, info.current)
            val setProgress = rangeNode.config.getOrNull(SemanticsActions.SetProgress)
            assertNotNull(setProgress, "Range slider must expose SetProgress semantics.")
            assertEquals(true, setProgress.action?.invoke(7.3f))
            settle(scene)
            assertEquals(listOf(7.0), numberChanges)
            assertEquals(7.0, number)
            assertEquals("Current value: 7.0", rangeNode(scene).config.getOrNull(SemanticsProperties.StateDescription))
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "7.0" } == true
            })

            enabled = false
            settle(scene)
            assertNotNull(toggleNode(scene).config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(rangeNode(scene).config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, toggleNode(scene).boundsInRoot.center)
            settle(scene)
            assertEquals(1, toggleChanges.size, "A disabled toggle must ignore taps.")
            val disabledRange = rangeNode(scene)
            assertEquals("Minimum score", disabledRange.config.getOrNull(SemanticsProperties.ContentDescription)?.single())
            disabledRange.config.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(2f)
            settle(scene)
            assertEquals(7.0, number, "A disabled range control must not change its value.")
        } finally {
            scene.close()
        }
    }

    private fun toggleNode(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Include completed" } == true
    }

    private fun rangeNode(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Minimum score" } == true &&
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null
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
