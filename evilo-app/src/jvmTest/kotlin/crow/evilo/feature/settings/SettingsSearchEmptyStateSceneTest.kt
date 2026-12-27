package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
class SettingsSearchEmptyStateSceneTest {
    @Test
    fun clearSearchMeets48dpAndActsOnce() = runTest {
        var clears = 0
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsSearchEmptyState(
                        query = "nonexistent",
                        enabled = true,
                        onClear = { clears++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        try {
            settle(scene)
            val clear = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear search" } == true
            }
            val bounds = clear.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Clear search needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Clear search outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 420.5f, "Clear search clipped: $bounds")
            capture(scene, "settings-search-empty-360")
            clear.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, clears, "Clear search must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            list += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return list
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(8) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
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
