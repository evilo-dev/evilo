package crow.evilo.feature.reader

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderKeyNavigationTest {
    @Test
    fun directionAndSpaceKeysRespectReadingDirectionAndShift() {
        assertEquals(1, resolveReaderPageKeyDelta(Key.DirectionRight, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(-1, resolveReaderPageKeyDelta(Key.DirectionLeft, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(-1, resolveReaderPageKeyDelta(Key.DirectionRight, ReaderDirection.RIGHT_TO_LEFT, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(1, resolveReaderPageKeyDelta(Key.DirectionLeft, ReaderDirection.RIGHT_TO_LEFT, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(1, resolveReaderPageKeyDelta(Key.DirectionDown, ReaderDirection.VERTICAL, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(-1, resolveReaderPageKeyDelta(Key.DirectionUp, ReaderDirection.VERTICAL, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(1, resolveReaderPageKeyDelta(Key.PageDown, ReaderDirection.VERTICAL, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(-1, resolveReaderPageKeyDelta(Key.PageUp, ReaderDirection.VERTICAL, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(1, resolveReaderPageKeyDelta(Key.Spacebar, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = false, unitCount = 10))
        assertEquals(-1, resolveReaderPageKeyDelta(Key.Spacebar, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = false, unitCount = 10, shiftPressed = true))
    }

    @Test
    fun overlaysInactiveStateEmptyContentAndModifiersBlockPageTurnKeys() {
        assertEquals(0, resolveReaderPageKeyDelta(Key.DirectionRight, ReaderDirection.LEFT_TO_RIGHT, active = false, overlayOpen = false, unitCount = 10))
        assertEquals(0, resolveReaderPageKeyDelta(Key.DirectionRight, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = true, unitCount = 10))
        assertEquals(0, resolveReaderPageKeyDelta(Key.Spacebar, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = true, unitCount = 10))
        assertEquals(0, resolveReaderPageKeyDelta(Key.DirectionLeft, ReaderDirection.LEFT_TO_RIGHT, active = true, overlayOpen = false, unitCount = 10, hasModifier = true))
        assertEquals(0, resolveReaderPageKeyDelta(Key.PageDown, ReaderDirection.VERTICAL, active = true, overlayOpen = false, unitCount = 0))
    }
}
