package crow.evilo.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EviloBackKeyStateTest {
    @Test
    fun completedBackDispatchesExactlyOnceAndANewPressIsImmediatelyAvailable() {
        val state = EviloBackKeyState()
        assertFalse(state.onUp(canceled = false))
        state.onDown(repeatCount = 0)
        assertTrue(state.onUp(canceled = false))
        assertFalse(state.onUp(canceled = false))
        state.onDown(repeatCount = 0)
        assertTrue(state.onUp(canceled = false))
    }

    @Test
    fun repeatedDownEventsDoNotAddExtraReturns() {
        val state = EviloBackKeyState()
        state.onDown(repeatCount = 1)
        assertFalse(state.onUp(canceled = false))
        state.onDown(repeatCount = 0)
        repeat(5) { state.onDown(repeatCount = it + 1) }
        assertTrue(state.onUp(canceled = false))
        assertFalse(state.onUp(canceled = false))
    }

    @Test
    fun canceledOrInterruptedBackDoesNotReturnOrBlockTheNextPress() {
        val state = EviloBackKeyState()
        state.onDown(repeatCount = 0)
        assertFalse(state.onUp(canceled = true))
        state.onDown(repeatCount = 0)
        state.cancel()
        assertFalse(state.onUp(canceled = false))
        state.onDown(repeatCount = 0)
        assertTrue(state.onUp(canceled = false))
    }
}
