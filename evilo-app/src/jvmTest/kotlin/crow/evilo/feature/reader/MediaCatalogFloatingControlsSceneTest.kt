package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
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
class MediaCatalogFloatingControlsSceneTest {
    @Test
    fun filterAndSearchButtonsMeet48dpAndActOnce() = runTest {
        var filters = 0
        var searches = 0
        var jumps = 0
        val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        MediaCatalogFloatingControls(
                            position = 5,
                            itemCount = 20,
                            filtered = true,
                            hasSavedPosition = false,
                            onJump = { jumps++ },
                            onFilter = { filters++ },
                            onSearch = { searches++ },
                            showSearch = true,
                            showProviderFilters = true,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val filter = control(scene, "Source filters")
            val search = control(scene, "Search")
            val controls = listOf("Source filters" to filter, "Search" to search)
            controls.forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "$label must stay inside 360dp: $bounds")
            }
            val a = filter.boundsInRoot
            val b = search.boundsInRoot
            assertTrue(a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                "Catalog filter and search must not overlap: $a / $b")
            assertEquals("Source filters applied", filter.config.getOrNull(SemanticsProperties.StateDescription))
            val position = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "Go to top" } == true
            }
            assertEquals(androidx.compose.ui.semantics.Role.Button,
                position.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Go to top", position.config.getOrNull(SemanticsActions.CustomActions)?.single()?.label)
            assertEquals("Double-tap the current position to go to the top, then double-tap again to return to your saved catalog position",
                position.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals(true, position.config.getOrNull(SemanticsActions.CustomActions)?.single()?.action?.invoke())
            assertEquals(1, jumps, "Position jump custom action must fire once.")
            capture(scene, "media-catalog-floating-controls-360")

            tap(scene, filter.boundsInRoot.center)
            settle(scene)
            tap(scene, search.boundsInRoot.center)
            settle(scene)
            assertEquals(1, filters, "Filter must fire once.")
            assertEquals(1, searches, "Search must fire once.")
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
