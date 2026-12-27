package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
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
class DetailCoverToolbarSceneTest {
    @Test
    fun detailCoverToolbarButtonsMeet48dpAndActOnce() = runTest {
        var back = 0
        var settings = 0
        val scene = ImageComposeScene(360, 160, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = Color(0xFF4E5865)) {
                        DetailCoverToolbar(
                            onBack = { back++ },
                            onSettings = { settings++ },
                            enabled = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val controls = listOf(
                "Back" to control(scene, "Back"),
                "Work details display" to control(scene, "Work details display"),
            )
            controls.forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "$label must stay inside 360dp: $bounds")
            }
            val a = controls[0].second.boundsInRoot
            val b = controls[1].second.boundsInRoot
            assertTrue(a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "Detail cover toolbar controls must not overlap: $a / $b")
            capture(scene, "detail-cover-toolbar-360")

            controls.forEach { (_, node) -> tap(scene, node.boundsInRoot.center) }
            settle(scene)
            assertEquals(1, back, "Back must fire once.")
            assertEquals(1, settings, "Settings must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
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
