package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloMotion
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
class AppearanceThemeCarouselTouchSceneTest {
    @Test
    fun arrowsMeet48dpTargetAndPageOutsidePaintedCircle() = runTest {
        var settings by mutableStateOf(AppearanceSettings(preset = ThemePreset.MONOCHROME))
        val scene = ImageComposeScene(360, 720, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppearanceThemeCarousel(
                        settings = settings,
                        enabled = true,
                        onSelect = { _, _ -> },
                        onViewAll = {},
                    )
                }
            }
        }
        try {
            settle(scene)
            val previous = arrow(scene, "Previous theme preview")
            val next = arrow(scene, "Next theme preview")
            for (node in listOf(previous, next)) {
                assertTrue(node.boundsInRoot.width >= 47.5f && node.boundsInRoot.height >= 47.5f,
                    "Theme carousel arrows need 48dp touch bounds: ${node.boundsInRoot}")
            }
            val start = pagePosition(scene)
            capture(scene, "appearance-carousel-arrows-360")

            // The painted circle is 32dp centered in the 48dp target: 2dp inside the
            // target edge is 6dp outside the circle and must still advance one page.
            val nextBounds = next.boundsInRoot
            tap(scene, Offset(nextBounds.center.x, nextBounds.top + 2f))
            settle(scene)
            assertEquals(start + 1, pagePosition(scene), "Tap outside the painted next arrow must advance one page.")

            val previousBounds = arrow(scene, "Previous theme preview").boundsInRoot
            tap(scene, Offset(previousBounds.center.x, previousBounds.bottom - 2f))
            settle(scene)
            assertEquals(start, pagePosition(scene), "Tap outside the painted previous arrow must go back one page.")

            tap(scene, arrow(scene, "Previous theme preview").boundsInRoot.center)
            settle(scene)
            assertEquals(start, pagePosition(scene), "The first theme's previous arrow is disabled.")

            tap(scene, arrow(scene, "Next theme preview").boundsInRoot.center)
            settle(scene)
            assertEquals(start + 1, pagePosition(scene))
        } finally {
            scene.close()
        }
    }

    private fun arrow(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true &&
                node.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Button
        }

    private fun pagePosition(scene: ImageComposeScene): Int {
        val texts = nodes(scene).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        val match = texts.firstNotNullOfOrNull { Regex("(\\d+) (of|/) \\d+").matchEntire(it) }
        assertTrue(match != null, "Theme carousel should announce its page position, found: $texts")
        return match.groupValues[1].toInt()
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
