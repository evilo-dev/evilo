package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, InternalComposeUiApi::class)
class ReaderPageJumpSceneTest {
    @Test
    fun dialogValidatesInputAndDismissalsNeverConfirm() = runTest {
        var currentPage by mutableIntStateOf(3)
        var pageCount by mutableIntStateOf(12)
        var dialogOpen by mutableStateOf(true)
        var dismissed = 0
        val confirmed = mutableListOf<Int>()
        val scene = ImageComposeScene(360, 720, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (dialogOpen) {
                            ReaderPageJumpDialog(
                                currentPage = currentPage,
                                pageCount = pageCount,
                                onDismiss = { dismissed++; dialogOpen = false },
                                onConfirm = { page -> confirmed += page; currentPage = page; dialogOpen = false },
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "Jump to page"))
            assertTrue(hasText(scene, "Current page 3 of 12"))
            val field = textField(scene)
            assertEquals("3", field.config.getOrNull(SemanticsProperties.EditableText)?.text)
            assertEquals(TextRange(0, 1), field.config.getOrNull(SemanticsProperties.TextSelectionRange),
                "The prefilled current page must be fully selected so the first typed digit replaces it.")
            val cancel = button(scene, "Cancel")
            val jump = button(scene, "Jump")
            val close = nodeByDescription(scene, "Close dialog")
            listOf("Cancel" to cancel, "Jump" to jump, "Close dialog" to close).forEach { (label, node) ->
                assertTrue(node.boundsInRoot.height >= 47.5f, "$label needs a 48dp touch target: ${node.boundsInRoot}")
                assertTrue(node.boundsInRoot.left >= 0f && node.boundsInRoot.right <= 360f)
            }
            capture(scene, "reader-page-jump-dialog-360")

            setInput(scene, "")
            settle(scene)
            assertTrue(hasText(scene, "Enter a page number."))
            assertJumpDisabled(scene)
            tap(scene, button(scene, "Jump").boundsInRoot.center)
            settle(scene)
            assertTrue(confirmed.isEmpty(), "Empty input must not jump.")
            assertTrue(dialogOpen)

            setInput(scene, "abc")
            settle(scene)
            assertTrue(hasText(scene, "Enter a whole number."))
            assertJumpDisabled(scene)
            tap(scene, button(scene, "Jump").boundsInRoot.center)
            settle(scene)
            assertTrue(confirmed.isEmpty(), "Non-numeric input must not jump.")

            listOf("0", "13", "999999999999").forEach { value ->
                setInput(scene, value)
                settle(scene)
                assertTrue(hasText(scene, "Enter a page from 1 to 12."), "$value should be out of range.")
                assertJumpDisabled(scene)
                tap(scene, button(scene, "Jump").boundsInRoot.center)
                settle(scene)
                assertTrue(confirmed.isEmpty(), "Out-of-range input $value must not jump.")
            }

            setInput(scene, " 07 ")
            settle(scene)
            pageCount = 6
            settle(scene)
            assertEquals(" 07 ", textField(scene).config.getOrNull(SemanticsProperties.EditableText)?.text)
            assertTrue(hasText(scene, "Enter a page from 1 to 6."))
            assertJumpDisabled(scene)
            pageCount = 12
            settle(scene)
            assertTrue(!hasTextContaining(scene, "Enter a") && !hasTextContaining(scene, "page from"),
                "A valid trimmed integer must clear the error.")
            tap(scene, button(scene, "Jump").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(7), confirmed)
            assertTrue(!dialogOpen)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Jump to page" } == true
            })

            dialogOpen = true
            settle(scene)
            assertTrue(hasText(scene, "Current page 7 of 12"))
            tap(scene, button(scene, "Cancel").boundsInRoot.center)
            settle(scene)
            assertEquals(1, dismissed)
            assertEquals(listOf(7), confirmed)
            assertTrue(!dialogOpen)

            dialogOpen = true
            settle(scene)
            tap(scene, nodeByDescription(scene, "Close dialog").boundsInRoot.center)
            settle(scene)
            assertEquals(2, dismissed)
            assertTrue(!dialogOpen)

            dialogOpen = true
            settle(scene)
            tapAt(scene, Offset(8f, 8f))
            settle(scene)
            assertEquals(3, dismissed)
            assertTrue(!dialogOpen)

            dialogOpen = true
            settle(scene)
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            settle(scene)
            assertEquals(4, dismissed, "Escape must dismiss the dialog without confirming.")
            assertTrue(!dialogOpen)
            assertEquals(listOf(7), confirmed)
        } finally {
            scene.close()
        }
    }

    private fun textField(scene: ImageComposeScene): SemanticsNode =
        nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }

    private fun setInput(scene: ImageComposeScene, value: String) {
        textField(scene).config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(value))
    }

    private fun assertJumpDisabled(scene: ImageComposeScene) {
        assertNotNull(button(scene, "Jump").config.getOrNull(SemanticsProperties.Disabled),
            "Invalid input must disable Jump.")
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun nodeByDescription(scene: ImageComposeScene, text: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true
        }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun hasTextContaining(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(text, ignoreCase = true) } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) = tapAt(scene, point)

    private fun TestScope.tapAt(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
        runCurrent()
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
