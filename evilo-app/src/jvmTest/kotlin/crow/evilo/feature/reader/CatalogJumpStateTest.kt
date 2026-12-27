package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CatalogJumpStateTest {
    @Test
    fun jumpGuardBlocksSecondStartUntilFinished() {
        val state = CatalogJumpState()
        assertFalse(state.begin(active = false, hasVisibleItems = true))
        assertFalse(state.begin(active = true, hasVisibleItems = false))
        assertFalse(state.jumping)

        assertTrue(state.begin(active = true, hasVisibleItems = true))
        assertTrue(state.jumping)
        assertFalse(state.begin(active = true, hasVisibleItems = true), "Rapid second tap must be ignored.")

        state.finish()
        assertFalse(state.jumping)
        assertTrue(state.begin(active = true, hasVisibleItems = true))
    }
}
