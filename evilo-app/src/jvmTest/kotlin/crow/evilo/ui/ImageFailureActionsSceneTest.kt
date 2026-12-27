package crow.evilo.ui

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
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ImageFailureActionsSceneTest {
    @Test
    fun retryAndDetailsButtonsMeet48dpAndActOnce() = runTest {
        var retries = 0
        var details = 0
        val scene = ImageComposeScene(360, 160, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ImageFailureActions(
                            description = "Cover",
                            hasRetry = true,
                            showDetails = imageFailureShowsDetails(true, 360.dp),
                            onRetry = { retries++ },
                            onDetails = { details++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val controls = listOf(
                "Retry image for Cover" to control(scene, "Retry image for Cover"),
                "Details" to control(scene, "Details"),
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
                "Image failure actions must not overlap: $a / $b")
            capture(scene, "image-failure-actions-360")

            controls.forEach { (_, node) -> tap(scene, node.boundsInRoot.center) }
            settle(scene)
            assertEquals(1, retries, "Retry must fire once.")
            assertEquals(1, details, "Details must fire once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun narrowCoverKeepsOnlyRetryAction() = runTest {
        assertFalse(imageFailureShowsDetails(hasRetry = true, availableWidth = 127.dp))
        assertTrue(imageFailureShowsDetails(hasRetry = true, availableWidth = 128.dp))
        assertTrue(imageFailureShowsDetails(hasRetry = false, availableWidth = 64.dp))

        var retries = 0
        var details = 0
        val scene = ImageComposeScene(120, 120, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ImageFailureActions(
                            description = "Cover",
                            hasRetry = true,
                            showDetails = imageFailureShowsDetails(true, 120.dp),
                            onRetry = { retries++ },
                            onDetails = { details++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val retry = control(scene, "Retry image for Cover")
            assertTrue(retry.boundsInRoot.width >= 47.5f && retry.boundsInRoot.height >= 47.5f)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Details" } == true
            }, "Narrow cover failure must show only the Retry action.")
            tap(scene, retry.boundsInRoot.center)
            settle(scene)
            assertEquals(1, retries)
            assertEquals(0, details)
        } finally {
            scene.close()
        }
    }

    @Test
    fun pluginDetailsActionMeets48dpWithoutOverlappingFailureActions() = runTest {
        var pluginDetails = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ImageFailureActions(
                            description = "Page 1",
                            hasRetry = false,
                            showDetails = true,
                            onRetry = {},
                            onDetails = {},
                            showPluginDetails = true,
                            onPluginDetails = { pluginDetails++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val details = control(scene, "Details")
            val pluginDetailsNode = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Plugin details" } == true
            }
            assertTrue(pluginDetailsNode.boundsInRoot.height >= 47.5f,
                "Plugin details needs a 48dp touch target: ${pluginDetailsNode.boundsInRoot}")
            assertTrue(pluginDetailsNode.boundsInRoot.left >= -0.5f && pluginDetailsNode.boundsInRoot.right <= 360.5f)
            assertTrue(pluginDetailsNode.boundsInRoot.top >= details.boundsInRoot.bottom - 0.5f ||
                details.boundsInRoot.top >= pluginDetailsNode.boundsInRoot.bottom - 0.5f ||
                pluginDetailsNode.boundsInRoot.left >= details.boundsInRoot.right - 0.5f)
            capture(scene, "image-failure-plugin-details-360")
            pluginDetailsNode.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, pluginDetails, "Plugin details must fire once.")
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
