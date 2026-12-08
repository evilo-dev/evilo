package crow.evilo.feature.browse

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeCapsuleScrollTest {
    @Test
    fun smallMovementsDoNotToggleTheCapsuleAndReversalStartsANewThreshold() {
        val capsule = HomeCapsuleScroll()
        capsule.move(20f)
        capsule.move(-2f)
        capsule.move(10f)
        assertFalse(capsule.hidden)
        capsule.move(14f)
        assertTrue(capsule.hidden)
        capsule.move(-15f)
        assertTrue(capsule.hidden)
        capsule.move(-1f)
        assertFalse(capsule.hidden)
    }

    @Test
    fun reachingTheTopRevealsAndResetsAccumulatedScroll() {
        val capsule = HomeCapsuleScroll()
        capsule.move(24f)
        assertTrue(capsule.hidden)
        capsule.move(-1f, atStart = true)
        assertFalse(capsule.hidden)
        capsule.move(1f)
        assertFalse(capsule.hidden)
    }

    private fun HomeCapsuleScroll.move(forward: Float, atStart: Boolean = false) =
        onScroll(forward, atStart, hideAfter = 24f, showAfter = 16f)
}
