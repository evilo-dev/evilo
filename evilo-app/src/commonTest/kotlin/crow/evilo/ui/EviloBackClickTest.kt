package crow.evilo.ui

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EviloBackClickTest {
    @Test
    fun toolbarAndSystemBackCannotClaimTheSameRouteTwice() {
        val state = EviloBackTransitionState("appearance") { it }
        val token = assertNotNull(state.beginBack("appearance"))
        assertNull(state.beginBack("appearance"))
        state.finishBack(token)
        assertNotNull(state.beginBack("appearance"), "A rejected navigation must become retryable.")
    }

    @Test
    fun theNextRouteDoesNotWaitForThePreviousRoutesClickWindow() {
        val state = EviloBackTransitionState("fonts") { it }
        val previous = assertNotNull(state.beginBack("fonts"))
        val current = assertNotNull(state.beginBack("appearance"))
        state.finishBack(previous)
        assertNull(state.beginBack("appearance"), "An old completion must not release the current route's token.")
        state.finishBack(current)
        assertNotNull(state.beginBack("appearance"))
    }

    @Test
    fun leavingAndReopeningTheSameRouteDoesNotInheritItsPreviousClick() {
        val state = EviloBackTransitionState("appearance") { it }
        val previous = assertNotNull(state.beginBack("same-stack", "appearance"))
        state.target("settings")
        state.target("appearance")
        val current = assertNotNull(state.beginBack("same-stack", "appearance"))
        state.finishBack(previous)
        assertNull(state.beginBack("same-stack", "appearance"))
        state.finishBack(current)
        assertNotNull(state.beginBack("same-stack", "appearance"))
    }

    @Test
    fun aLateCompletionCannotReleaseANewerTokenForTheSameRoute() {
        val state = EviloBackTransitionState("appearance") { it }
        val previous = assertNotNull(state.beginBack("appearance"))
        state.finishBack(previous)
        val current = assertNotNull(state.beginBack("appearance"))
        state.finishBack(previous)
        assertNull(state.beginBack("appearance"))
        state.finishBack(current)
        assertNotNull(state.beginBack("appearance"))
    }
}
