package crow.evilo.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class EviloMenuPositionTest {
    private val window = IntSize(360, 640)
    private val menu = IntSize(200, 180)

    @Test
    fun logicalStartAndEndMirrorAndStayInsideTheWindow() {
        val anchor = IntRect(128, 100, 228, 148)
        val start = EviloMenuPosition(8, alignEnd = false)
        val end = EviloMenuPosition(8, alignEnd = true)
        assertEquals(IntOffset(128, 156), start.calculatePosition(anchor, window, LayoutDirection.Ltr, menu))
        assertEquals(IntOffset(28, 156), start.calculatePosition(anchor, window, LayoutDirection.Rtl, menu))
        assertEquals(IntOffset(28, 156), end.calculatePosition(anchor, window, LayoutDirection.Ltr, menu))
        assertEquals(IntOffset(128, 156), end.calculatePosition(anchor, window, LayoutDirection.Rtl, menu))
    }

    @Test
    fun lowAndPartiallyClippedAnchorsOpenAboveOrClampAtTheMargin() {
        val position = EviloMenuPosition(8, alignEnd = false)
        assertEquals(IntOffset(152, 392), position.calculatePosition(
            IntRect(310, 580, 358, 628), window, LayoutDirection.Ltr, menu))
        assertEquals(IntOffset(8, 8), position.calculatePosition(
            IntRect(-10, 80, 38, 128), IntSize(216, 196), LayoutDirection.Ltr, menu))
    }
}
