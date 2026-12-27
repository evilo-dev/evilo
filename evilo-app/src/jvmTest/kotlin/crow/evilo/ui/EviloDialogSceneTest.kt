package crow.evilo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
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
class EviloDialogSceneTest {
    @Test
    fun dialogHeaderCloseActionsAndOutsideDismissWork() = runTest {
        var dismiss = 0
        var confirm = 0
        val scene = ImageComposeScene(420, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloDialog(
                        onDismissRequest = { dismiss++ },
                        title = "Remove source?",
                        icon = EviloIcons.Delete,
                        tone = EviloDialogTone.DANGER,
                        actions = {
                            EviloDialogButton("Cancel", onClick = { dismiss++ }, primary = false)
                            EviloDialogButton("Remove source", onClick = { confirm++ }, danger = true)
                        },
                    ) { Text("This cannot be undone.") }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "dialog-actions-48-420")
            assertTrue(scene.hasText("Remove source?"))
            assertTrue(scene.hasText("This cannot be undone."))
            assertTrue(scene.hasContentDescription("Close dialog"))
            val close = scene.nodeByDescription("Close dialog")
            assertTrue(close.boundsInRoot.width >= 47.5f && close.boundsInRoot.height >= 47.5f,
                "Dialog close button needs a 48dp touch target: ${close.boundsInRoot}")

            tap(scene, close)
            assertEquals(1, dismiss)
            val cancel = scene.nodeByText("Cancel")
            val remove = scene.nodeByText("Remove source")
            assertTrue(cancel.boundsInRoot.height >= 47.5f && remove.boundsInRoot.height >= 47.5f,
                "Dialog actions need 48dp touch targets: $cancel / $remove")
            tap(scene, cancel)
            assertEquals(2, dismiss)
            tap(scene, scene.nodeByText("Remove source"))
            assertEquals(1, confirm)
            tapAt(scene, Offset(8f, 8f))
            assertEquals(3, dismiss)
        } finally {
            scene.close()
        }
    }

    @Test
    fun closeButtonFitsNarrowDialogWithLongTitle() = runTest {
        var dismiss = 0
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloDialog(
                        onDismissRequest = { dismiss++ },
                        title = "Remove this source and all of its saved plugin metadata from this device?",
                        icon = EviloIcons.Delete,
                        tone = EviloDialogTone.DANGER,
                        actions = {
                            EviloDialogButton("Cancel", onClick = { dismiss++ }, primary = false)
                        },
                    ) { Text("This cannot be undone.") }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "dialog-close-narrow-360")
            val close = scene.nodeByDescription("Close dialog")
            assertTrue(close.boundsInRoot.width >= 47.5f && close.boundsInRoot.height >= 47.5f)
            assertTrue(close.boundsInRoot.left >= 0f && close.boundsInRoot.right <= 360f)
            tap(scene, close)
            assertEquals(1, dismiss)
        } finally {
            scene.close()
        }
    }

    @Test
    fun footerActionsWrapOnNarrowLargeTextDialog() = runTest {
        var dismiss = 0
        var confirm = 0
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        EviloDialog(
                            onDismissRequest = { dismiss++ },
                            title = "Remove source?",
                            icon = EviloIcons.Delete,
                            tone = EviloDialogTone.DANGER,
                            actions = {
                                EviloDialogButton("Cancel", onClick = { dismiss++ }, primary = false)
                                EviloDialogButton("Remove source", onClick = { confirm++ }, danger = true)
                            },
                        ) { Text("This cannot be undone.") }
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "dialog-footer-wrap-2x-360")
            val cancel = scene.nodeByText("Cancel")
            val remove = scene.nodeByText("Remove source")
            assertTrue(cancel.boundsInRoot.left >= 0f && cancel.boundsInRoot.right <= 360f)
            assertTrue(remove.boundsInRoot.left >= 0f && remove.boundsInRoot.right <= 360f)
            assertTrue(remove.boundsInRoot.top >= cancel.boundsInRoot.bottom - 0.5f ||
                cancel.boundsInRoot.top >= remove.boundsInRoot.bottom - 0.5f,
                "Long footer actions must wrap onto separate rows at 2x font: $cancel / $remove")
            tap(scene, remove)
            assertEquals(1, confirm)
            tap(scene, cancel)
            assertEquals(1, dismiss)
        } finally {
            scene.close()
        }
    }

    @Test
    fun disabledDialogBlocksCloseOutsideAndActions() = runTest {
        var dismiss = 0
        var confirm = 0
        val scene = ImageComposeScene(420, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloDialog(
                        onDismissRequest = { dismiss++ },
                        title = "Working…",
                        icon = EviloIcons.Delete,
                        dismissEnabled = false,
                        actions = {
                            EviloDialogButton("Cancel", onClick = { dismiss++ }, enabled = false, primary = false)
                            EviloDialogButton("Remove", onClick = { confirm++ }, enabled = false, danger = true)
                        },
                    ) { Text("Please wait.") }
                }
            }
        }
        try {
            settle(scene)
            tap(scene, scene.nodeByDescription("Close dialog"))
            tapAt(scene, Offset(8f, 8f))
            tapAt(scene, scene.nodeByText("Remove").boundsInRoot.center)
            assertEquals(0, dismiss)
            assertEquals(0, confirm)
            assertTrue(scene.nodeByDescription("Close dialog").config.getOrNull(SemanticsProperties.Disabled) != null)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 12) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
            runCurrent()
        }
        runCurrent()
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) = tapAt(scene, node.boundsInRoot.center)

    private fun TestScope.tapAt(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
        runCurrent()
    }

    private fun ImageComposeScene.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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

    private fun ImageComposeScene.hasContentDescription(text: String): Boolean = nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true
    }

    private fun ImageComposeScene.nodeByText(text: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun ImageComposeScene.nodeByDescription(text: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true
    }
}
