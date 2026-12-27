package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderImageSecondaryActionsSceneTest {
    @Test
    fun reloadAndInfoMeet48dpWithoutOverlapAndActOnce() = runTest {
        var reloads = 0
        var infos = 0
        val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().padding(16.dp)) {
                        ReaderImageSecondaryActions(
                            enabled = true,
                            infoEnabled = true,
                            onReload = { reloads++ },
                            onInfo = { infos++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val reload = action(scene, "Reload this image")
            val info = action(scene, "Image information")
            listOf("Reload this image" to reload, "Image information" to info).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
                assertTrue(bounds.top >= -0.5f && bounds.bottom <= 200.5f, "$label clipped: $bounds")
            }
            val first = reload.boundsInRoot
            val second = info.boundsInRoot
            assertTrue(
                first.right <= second.left + 0.5f || second.right <= first.left + 0.5f ||
                    first.bottom <= second.top + 0.5f || second.bottom <= first.top + 0.5f,
                "Reload and Info targets must not overlap: $first vs $second",
            )
            capture(scene, "reader-image-secondary-actions-360")
            reload.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            info.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, reloads, "Reload must fire once.")
            assertEquals(1, infos, "Info must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun action(scene: ImageComposeScene, label: String): SemanticsNode {
        val nodes = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return nodes.single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }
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
