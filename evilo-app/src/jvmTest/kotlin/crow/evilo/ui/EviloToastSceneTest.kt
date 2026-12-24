package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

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
