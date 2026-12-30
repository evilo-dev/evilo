package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaDetailLayoutTest {
    @Test
    fun topWinsForShortListsAndBottomWinsRegardlessOfDirection() {
        for (movingUp in listOf(false, true)) {
            assertTrue(showDetailReadAction(canScrollBack = false, canScrollForward = false, movingUp = movingUp))
            assertTrue(showDetailReadAction(canScrollBack = false, canScrollForward = true, movingUp = movingUp))
            assertFalse(showDetailReadAction(canScrollBack = true, canScrollForward = false, movingUp = movingUp))
        }
        assertTrue(showDetailReadAction(true, true, movingUp = true))
        assertFalse(showDetailReadAction(true, true, movingUp = false))
    }

    @Test
    fun smallDeltasAccumulateOnlyWithinOneGestureAndDirection() {
        val direction = DetailScrollDirection(8)
        assertNull(direction.change(0, 5, scrolling = true))
        assertFalse(direction.change(0, 3, scrolling = true)!!)
        assertNull(direction.change(0, 6, scrolling = true))
        assertNull(direction.change(0, -5, scrolling = true))
        assertTrue(direction.change(0, -3, scrolling = true)!!)
        assertNull(direction.change(0, -7, scrolling = true))
        assertNull(direction.change(0, 0, scrolling = false))
        assertNull(direction.change(0, -2, scrolling = true))
    }

    @Test
    fun rowCrossingsOverrideOffsetWrapButIdleContentInsertionDoesNotHideTheAction() {
        val direction = DetailScrollDirection(8)
        assertNull(direction.change(1, -120, scrolling = false))
        assertNull(direction.change(0, 64, scrolling = false))
        assertFalse(direction.change(1, -120, scrolling = true)!!)
        assertTrue(direction.change(-1, 120, scrolling = true)!!)
    }
}
