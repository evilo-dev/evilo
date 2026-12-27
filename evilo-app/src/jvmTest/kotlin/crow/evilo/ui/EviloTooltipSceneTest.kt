package crow.evilo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Retention coverage for pointer-release exit motion; not native pointer/callback verification. */
@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EviloTooltipSceneTest {
    @Test
    fun releasingHeldTooltipKeepsPopupComposedUntilItsExitFinishes() = runTest {
        var visible by mutableStateOf(false)
        var mounted = false
        val scene = ImageComposeScene(400, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    EviloFullTextTooltip("A complete title", onDismiss = { visible = false },
                        visible = visible, held = true, timeoutMillis = null,
                        modifier = Modifier.composed {
                            DisposableEffect(Unit) { mounted = true; onDispose { mounted = false } }
                            this
                        })
                }
            }
        }
        try {
            frame(scene)
            assertFalse(mounted)
            visible = true
            frame(scene)
            assertTrue(mounted)
            advanceTimeBy(300)
            frame(scene)
            visible = false
            frame(scene)
            assertTrue(mounted, "Release must start the exit, not remove its popup immediately.")
            advanceTimeBy(300)
            frame(scene)
            frame(scene)
            assertFalse(mounted)
        } finally { scene.close() }
    }

    @Test
    fun interactiveCopyableTooltipInvokesCopyAndDismisses() = runTest {
        var visible by mutableStateOf(true)
        var copies = 0
        var dismissals = 0
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    EviloFullTextTooltip(
                        text = "A very long Japanese/English work title",
                        onDismiss = {
                            dismissals++
                            visible = false
                        },
                        title = "Full title",
                        visible = visible,
                        timeoutMillis = null,
                        held = false,
                        copyLabel = "Copy",
                        onCopy = { copies++ },
                    )
                }
            }
        }
        try {
            repeat(6) { frame(scene) }
            val copyButton = findButton(scene, "Copy")
            assertNotNull(copyButton, "Non-held copyable tooltip should expose its Copy action.")
            assertTrue(copyButton.boundsInRoot.height >= 47.5f,
                "Tooltip Copy needs a 48dp touch target: ${copyButton.boundsInRoot}")
            assertTrue(copyButton.boundsInRoot.left >= -0.5f && copyButton.boundsInRoot.right <= 360.5f &&
                copyButton.boundsInRoot.bottom <= 300.5f,
                "Tooltip Copy must stay inside the 360dp viewport: ${copyButton.boundsInRoot}")
            capture(scene, "evilo-tooltip-copy-360")
            copyButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            frame(scene)
            assertEquals(1, copies)
            assertEquals(1, dismissals)
            assertFalse(visible)
        } finally { scene.close() }
    }

    @Test
    fun heldTooltipHidesCopyButton() = runTest {
        val scene = ImageComposeScene(400, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    EviloFullTextTooltip(
                        text = "A held preview title",
                        onDismiss = {},
                        visible = true,
                        timeoutMillis = null,
                        held = true,
                        copyLabel = "Copy",
                        onCopy = {},
                    )
                }
            }
        }
        try {
            repeat(6) { frame(scene) }
            assertNull(findButton(scene, "Copy"), "Held tooltips must not render an interactive Copy button.")
        } finally { scene.close() }
    }

    private fun findButton(scene: ImageComposeScene, label: String): SemanticsNode? {
        val nodes = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return nodes.firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }
}
