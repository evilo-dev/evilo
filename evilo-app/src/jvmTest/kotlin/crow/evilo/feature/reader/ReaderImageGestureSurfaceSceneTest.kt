package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderImageGestureSurfaceSceneTest {
    @Test
    fun imageGestureSurfaceExposesAccessibilityTapAndLongPressActions() = runTest {
        var enabled by mutableStateOf(true)
        var taps = 0
        var longPresses = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ReaderImageGestureSurface(
                            identity = "page-1",
                            enabled = enabled,
                            modifier = Modifier.size(200.dp),
                            onTap = { taps++ },
                            onLongPress = { longPresses++ },
                        ) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow))
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "reader-gesture-semantics-360")
            val node = gestureNode(scene)
            assertEquals("Show or hide reader controls", node.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals(true, node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke())
            assertEquals(1, taps)

            val longPress = node.config.getOrNull(SemanticsActions.CustomActions)
                ?.single { it.label == "Open page actions" }
            assertNotNull(longPress, "Long press must be exposed as an accessibility action.")
            assertEquals(true, longPress.action())
            assertEquals(1, longPresses)

            enabled = false
            settle(scene)
            val disabled = gestureNode(scene)
            assertNotNull(disabled.config.getOrNull(SemanticsProperties.Disabled))
            assertEquals(false, disabled.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke())
            val disabledLongPress = disabled.config.getOrNull(SemanticsActions.CustomActions)
                ?.single { it.label == "Open page actions" }
            assertEquals(false, disabledLongPress?.action?.invoke())
            assertEquals(1, taps)
            assertEquals(1, longPresses)
        } finally {
            scene.close()
        }
    }

    private fun gestureNode(scene: ImageComposeScene): SemanticsNode =
        nodes(scene).single { node ->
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
