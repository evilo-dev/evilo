package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginConfiguration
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
class MediaBrowserBarSceneTest {
    @Test
    fun mediaBrowserBarIconButtonsMeet48dpAndActOnce() = runTest {
        var back = 0
        var settings = 0
        var diagnostics = 0
        val state = MediaBrowserState(kind = MediaKind.MANGA, page = MediaBrowserPage.CATALOG)
        val scene = ImageComposeScene(360, 160, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalAppDiagnostics provides true) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MediaBrowserBar(
                            state = state,
                            saved = null,
                            pluginName = "Demo plugin",
                            version = "1.0.1",
                            enabled = true,
                            connected = true,
                            configuration = PluginConfiguration(),
                            onBack = { back++ },
                            onSettings = { settings++ },
                            onInteraction = { _, _ -> },
                            onAccess = null,
                            onDiagnostics = { diagnostics++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val labels = listOf("Back", "Catalog display", "Plugin startup timings (debug)")
            val controls = labels.map { it to control(scene, it) }
            controls.forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "$label must stay inside 360dp: $bounds")
            }
            for (first in controls.indices) for (second in first + 1 until controls.size) {
                val a = controls[first].second.boundsInRoot
                val b = controls[second].second.boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "${controls[first].first} and ${controls[second].first} must not overlap: $a / $b",
                )
            }
            capture(scene, "media-browser-bar-touch-360")

            controls.forEach { (_, node) -> tap(scene, node.boundsInRoot.center) }
            settle(scene)
            assertEquals(1, back, "Back must fire once.")
            assertEquals(1, settings, "Settings must fire once.")
            assertEquals(1, diagnostics, "Diagnostics must fire once.")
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
