package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaCatalogScrollbarTest {
    @Test
    fun thumbOffsetAndBubblePositionRespectLtrRtlAndBounds() {
        assertEquals(14f, catalogScrollbarThumbOffsetX(canvasWidth = 24f, thumbWidth = 6f, edgeMargin = 4f, rtl = false))
        assertEquals(4f, catalogScrollbarThumbOffsetX(canvasWidth = 24f, thumbWidth = 6f, edgeMargin = 4f, rtl = true))

        val ltrAnchor = IntRect(left = 456, top = 40, right = 480, bottom = 540)
        val popup = IntSize(width = 64, height = 32)
        val window = IntSize(width = 480, height = 600)
        assertEquals(
            IntOffset(456 - 64 - 8, 40 + 200 - 16),
            catalogScrollbarBubblePosition(ltrAnchor, popup, window, thumbCenterY = 200, gapPx = 8, rtl = false),
        )
        // Clamped to track top when thumb is at top edge.
        assertEquals(
            IntOffset(456 - 64 - 8, 40),
            catalogScrollbarBubblePosition(ltrAnchor, popup, window, thumbCenterY = 0, gapPx = 8, rtl = false),
        )

        val rtlAnchor = IntRect(left = 0, top = 40, right = 24, bottom = 540)
        assertEquals(
            IntOffset(24 + 8, 40 + 200 - 16),
            catalogScrollbarBubblePosition(rtlAnchor, popup, window, thumbCenterY = 200, gapPx = 8, rtl = true),
        )
    }

    @Test
    fun draggingScrollbarTriggersHapticScrollsGridAndShowsIndexBubble() = runTest {
        val gridState = LazyGridState()
        val haptics = mutableListOf<HapticFeedbackType>()
        val fakeHaptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        val scene = ImageComposeScene(480, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalHapticFeedback provides fakeHaptic) {
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(80) { idx ->
                                Box(Modifier.height(120.dp)) { Text("Item ${idx + 1}") }
                            }
                        }
                        MediaCatalogScrollbar(
                            grid = gridState,
                            itemCount = 80,
                            columns = 2,
                            contentIdentity = "catalog-test",
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(24.dp),
                        )
                    }
                }
            }
        }
        try {
            val restingSignature = renderSignature(scene)
            assertEquals(0, gridState.firstVisibleItemIndex)
            assertTrue(haptics.isEmpty())

            // Press and drag down on the scrollbar along the right edge.
            scene.sendPointerEvent(PointerEventType.Press, Offset(468f, 40f))
            renderSignature(scene)
            scene.sendPointerEvent(PointerEventType.Move, Offset(468f, 360f))
            val draggingSignature = renderSignature(scene)

            assertEquals(listOf(HapticFeedbackType.TextHandleMove), haptics, "Starting scrollbar drag should trigger light haptic feedback.")
            assertTrue(gridState.firstVisibleItemIndex > 10, "Dragging scrollbar should scrub grid forward, got ${gridState.firstVisibleItemIndex}")
            assertNotEquals(restingSignature, draggingSignature, "Dragging scrollbar should visually update grid and show index bubble.")

            scene.sendPointerEvent(PointerEventType.Release, Offset(468f, 360f))
            val releasedSignature = renderSignature(scene)
            assertNotEquals(draggingSignature, releasedSignature, "Releasing scrollbar should dismiss the drag bubble.")

            // The final movement and finger-up can both arrive before the next draw.
            scene.sendPointerEvent(PointerEventType.Press, Offset(468f, 330f))
            scene.sendPointerEvent(PointerEventType.Move, Offset(468f, 10f))
            scene.sendPointerEvent(PointerEventType.Release, Offset(468f, 0f))
            renderSignature(scene)
            assertEquals(0, gridState.firstVisibleItemIndex)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(10) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 16) {
                for (x in 0 until pixels.width step 16) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
