package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloToastSceneTest {
    @Test
    fun swipeDismissThresholdRespectsMinimumAndWidthRatio() {
        assertFalse(shouldDismissToastSwipe(50f, widthPx = 400f, minThresholdPx = 80f))
        assertFalse(shouldDismissToastSwipe(-120f, widthPx = 400f, minThresholdPx = 80f))
        assertTrue(shouldDismissToastSwipe(130f, widthPx = 400f, minThresholdPx = 80f))
        assertTrue(shouldDismissToastSwipe(-130f, widthPx = 400f, minThresholdPx = 80f))
        assertFalse(shouldDismissToastSwipe(70f, widthPx = 150f, minThresholdPx = 80f))
        assertTrue(shouldDismissToastSwipe(82f, widthPx = 150f, minThresholdPx = 80f))
    }

    @Test
    fun hoverPausesAutoDismissAndSwipeDismissesToast() = runTest {
        val state = EviloToastState()
        val scene = ImageComposeScene(480, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize()) {
                    EviloToastHost(state, expanded = false)
                }
            }
        }
        try {
            state.show("Download failed: connection reset", error = true)
            step(scene, 400)
            assertNotNull(state.current)

            // Hovering over the toast pauses its 5-second auto-dismiss timer indefinitely.
            val toastCenter = Offset(240f, 275f)
            scene.sendPointerEvent(PointerEventType.Enter, toastCenter)
            scene.sendPointerEvent(PointerEventType.Move, toastCenter)
            step(scene, 6_000)
            assertNotNull(state.current, "Toast must remain open while hovered.")

            // Exiting hover resumes the remaining countdown and dismisses the toast.
            scene.sendPointerEvent(PointerEventType.Exit, Offset(10f, 10f))
            step(scene, 5_500)
            assertNull(state.current, "Toast must dismiss after hover ends and remaining time elapses.")

            // Short horizontal swipe below threshold snaps back and keeps the toast open.
            state.show("Second toast notice")
            step(scene, 300)
            assertNotNull(state.current)
            scene.sendPointerEvent(PointerEventType.Press, toastCenter)
            step(scene, 50)
            scene.sendPointerEvent(PointerEventType.Move, Offset(280f, 275f))
            step(scene, 50)
            scene.sendPointerEvent(PointerEventType.Release, Offset(280f, 275f))
            step(scene, 350)
            assertNotNull(state.current, "Short swipe below dismiss threshold should snap back.")

            // Wide horizontal swipe past threshold dismisses the toast.
            scene.sendPointerEvent(PointerEventType.Press, toastCenter)
            step(scene, 50)
            scene.sendPointerEvent(PointerEventType.Move, Offset(320f, 275f))
            step(scene, 30)
            scene.sendPointerEvent(PointerEventType.Move, Offset(440f, 275f))
            step(scene, 30)
            scene.sendPointerEvent(PointerEventType.Release, Offset(440f, 275f))
            step(scene, 350)
            assertNull(state.current, "Horizontal swipe past threshold should dismiss the toast.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun replacementHoverSurvivesThePreviousContentsExit() = runTest {
        assertReplacementPause(hover = true, dark = false)
    }

    @Test
    fun replacementPressSurvivesThePreviousContentsExit() = runTest {
        assertReplacementPause(hover = false, dark = true)
    }

    @Test
    fun identicalReplacementStartsAFreshTimeoutAndIgnoresOldActions() = runTest {
        val state = EviloToastState()
        val scene = toastScene(state)
        var oldDismissals = 0
        var oldActions = 0
        try {
            val old = state.show("Repeated notification", actionLabel = "Retry",
                onAction = { oldActions++ }, onDismiss = { oldDismissals++ })
            step(scene, 4_000)
            val current = state.show("Repeated notification")
            step(scene, 1_500)
            state.dismiss(old)
            state.performAction(old)
            assertEquals(current, state.current?.id, "Neither the old timeout nor old actions may dismiss a replacement.")
            assertEquals(1, oldDismissals)
            assertEquals(0, oldActions)
            step(scene, 3_300)
            assertEquals(current, state.current?.id, "An identical replacement still receives a fresh five seconds.")
            step(scene, 400)
            assertNull(state.current)
        } finally { scene.close() }
    }

    @Test
    fun hoverReleaseResumesOnlyTheUnelapsedTime() = runTest {
        val state = EviloToastState()
        val scene = toastScene(state)
        val center = Offset(240f, 275f)
        try {
            val current = state.show("Paused halfway through its timeout")
            step(scene, 2_500)
            scene.sendPointerEvent(PointerEventType.Enter, center)
            scene.sendPointerEvent(PointerEventType.Move, center)
            step(scene, 6_000)
            assertEquals(current, state.current?.id)
            capture(scene, "toast-halfway-paused")
            scene.sendPointerEvent(PointerEventType.Exit, Offset(10f, 10f))
            step(scene, 2_000)
            assertEquals(current, state.current?.id)
            step(scene, 700)
            assertNull(state.current, "Hover exit must resume the remaining 2.5 seconds, not restart five seconds.")
        } finally { scene.close() }
    }

    private fun TestScope.assertReplacementPause(hover: Boolean, dark: Boolean) {
        val state = EviloToastState()
        val scene = toastScene(state, dark)
        val name = if (hover) "hover" else "press"
        val center = Offset(240f, 275f)
        var oldDismissals = 0
        var currentDismissals = 0
        try {
            val old = state.show("Previous notification", onDismiss = { oldDismissals++ })
            step(scene, 400)
            val current = state.show("Current notification", onDismiss = { currentDismissals++ })
            step(scene, 50)
            if (hover) {
                scene.sendPointerEvent(PointerEventType.Enter, center)
                scene.sendPointerEvent(PointerEventType.Move, center)
            } else {
                scene.sendPointerEvent(PointerEventType.Press, center)
            }
            step(scene, 50)
            capture(scene, "toast-replacement-$name-during-exit")
            step(scene, 6_000)
            capture(scene, "toast-replacement-$name-paused")
            assertEquals(current, state.current?.id,
                "The previous contents' exit must not resume a hovered or held replacement's countdown.")
            assertEquals(1, oldDismissals)
            assertEquals(0, currentDismissals)
            state.dismiss(old)
            state.performAction(old)
            assertEquals(current, state.current?.id)

            if (!hover) scene.sendPointerEvent(PointerEventType.Release, center)
            scene.sendPointerEvent(PointerEventType.Exit, Offset(10f, 10f))
            step(scene, 3_000)
            assertEquals(current, state.current?.id, "Releasing must resume, not immediately expire, the remaining time.")
            step(scene, 1_700)
            assertEquals(current, state.current?.id)
            step(scene, 500)
            assertNull(state.current, "The remaining countdown must finish after release.")
            assertEquals(1, currentDismissals)
            capture(scene, "toast-replacement-$name-dismissed")
        } finally { scene.close() }
    }

    @Test
    fun actionButtonMeets48dpAndActsOnce() = runTest {
        val state = EviloToastState()
        var actions = 0
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloToastHost(state, expanded = false)
                }
            }
        }
        try {
            state.show("Download failed for a long episode title that wraps beside the action", error = true,
                actionLabel = "Retry", onAction = { actions++ })
            step(scene, 400)
            val action = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Retry" } == true
            }
            val bounds = action.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Toast action needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f && bounds.bottom <= 240.5f,
                "Toast action must stay inside the 360dp viewport: $bounds")
            capture(scene, "toast-action-48-360")

            action.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            step(scene, 400)
            assertEquals(1, actions, "Toast action must fire once.")
            assertNull(state.current, "Performing the action must dismiss the toast.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun dismissButtonMeets48dpAndClosesCurrentToastOnce() = runTest {
        val state = EviloToastState()
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloToastHost(state, expanded = false)
                }
            }
        }
        try {
            val textMessage = "A long toast message that wraps beside the dismiss action to verify layout"
            state.show(textMessage, error = true)
            step(scene, 400)
            val dismiss = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Dismiss" } == true
            }
            val bounds = dismiss.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Toast dismiss needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Toast dismiss must stay inside 360dp: $bounds")
            val text = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == textMessage } == true
            }
            assertTrue(text.boundsInRoot.right <= bounds.left + 0.5f,
                "Toast text must not overlap dismiss: ${text.boundsInRoot} / $bounds")
            capture(scene, "toast-dismiss-48-360")

            scene.sendPointerEvent(PointerEventType.Press, bounds.center)
            step(scene, 20)
            scene.sendPointerEvent(PointerEventType.Release, bounds.center)
            step(scene, 400)
            assertNull(state.current, "Dismiss must close the current toast.")
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.toastScene(state: EviloToastState, dark: Boolean = false) =
        ImageComposeScene(480, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloToastHost(state, expanded = false)
                }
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

    private fun TestScope.step(scene: ImageComposeScene, totalMillis: Long) {
        var remaining = totalMillis
        while (remaining > 0L) {
            val chunk = minOf(50L, remaining)
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(chunk)
            remaining -= chunk
        }
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
    }
}
