package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.PageTransitionStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Mount production transitions for both body previews and commit-only Back destinations. */
@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EviloPredictiveBackSceneTest {
    @Test
    fun heldPreviewMovesOnlyTheBodyAndCommitAdoptsItAfterCancellationLeavesTheRouteIntact() = runTest {
        var page by mutableStateOf("details")
        val transition = EviloBackTransitionState(page) { it }
        val original = transition.target(page)
        lateinit var scope: CoroutineScope
        lateinit var back: EviloPredictiveBackAction
        var navigations = 0
        var barTitle = ""
        lateinit var bar: LayoutCoordinates
        // Read the live transform after rendering. A paint-layer change need not reposition the child.
        val bodies = mutableMapOf<String, LayoutCoordinates>()
        val active = mutableMapOf<String, Boolean>()
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            back = rememberEviloPredictiveBackAction(true, transition, page, page,
                onBack = { navigations++; page = "catalog" }, previewDestination = { "catalog" })
            Column {
                val title = page
                androidx.compose.runtime.SideEffect { barTitle = title }
                Box(Modifier.fillMaxWidth().height(64.dp).onGloballyPositioned { bar = it })
                EviloPageTransition(page, { it }, { if (it == "details") 1 else 0 }, backState = transition) { route ->
                    val enabled = LocalEviloPageActive.current
                    androidx.compose.runtime.SideEffect { active[route] = enabled }
                    Box(Modifier.fillMaxSize().onGloballyPositioned { bodies[route] = it })
                }
            }
        }
        try {
            frame(scene)
            val cancelled = Channel<EviloBackEvent>(Channel.UNLIMITED)
            val firstGesture = scope.launch { back(cancelled.receiveAsFlow()) }
            cancelled.trySend(EviloBackEvent(0.55f))
            framesUntil(scene) { transition.transition.fraction > 0f && bodies.containsKey("catalog") }
            frame(scene)
            assertEquals(0, navigations)
            assertSame(original, transition.transition.currentState)
            assertEquals("catalog", transition.transition.targetState.key)
            assertEquals("details", barTitle)
            assertEquals(0f, bar.positionInRoot().x)
            assertEquals(true, active["details"])
            assertEquals(false, active["catalog"])
            assertTrue(bodies.getValue("details").positionInRoot().x > 0f)
            firstGesture.cancel()
            cancelled.cancel()
            framesUntil(scene) { firstGesture.isCompleted && transition.transition.targetState === original }
            assertEquals(0, navigations)
            assertEquals("details", barTitle)
            assertEquals(0f, bodies.getValue("details").positionInRoot().x)

            val committed = Channel<EviloBackEvent>(Channel.UNLIMITED)
            val secondGesture = scope.launch { back(committed.receiveAsFlow()) }
            committed.trySend(EviloBackEvent(0.65f))
            framesUntil(scene) { transition.transition.targetState.key == "catalog" && transition.transition.fraction > 0f }
            val preview = transition.transition.targetState
            committed.close()
            framesUntil(scene) { secondGesture.isCompleted && transition.transition.currentState === preview }
            assertSame(preview, transition.transition.targetState)
            assertEquals(1, navigations)
            assertEquals("catalog", barTitle)
            assertEquals(0f, bar.positionInRoot().x)
            assertEquals(true, active["catalog"])
        } finally { scene.close() }
    }

    @Test
    fun openingAndClosingAnOverlayDoesNotReviveAHeldBackGesture() = runTest {
        var overlay by mutableStateOf(false)
        val state = EviloBackTransitionState("details") { it }
        val original = state.target("details")
        var returns = 0
        lateinit var scope: CoroutineScope
        lateinit var back: EviloPredictiveBackAction
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            back = rememberEviloPredictiveBackAction(!overlay, state, "details", "details",
                onBack = { returns++ }, previewDestination = { "catalog" })
            EviloPageTransition("details", { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        val events = Channel<EviloBackEvent>(Channel.UNLIMITED)
        try {
            frame(scene)
            val gesture = scope.launch { back(events.receiveAsFlow()) }
            events.trySend(EviloBackEvent(0.55f))
            framesUntil(scene) { state.previewing && state.transition.fraction > 0f }
            overlay = true
            frame(scene)
            overlay = false
            frame(scene)
            events.close()
            framesUntil(scene) { gesture.isCompleted && !state.previewing }
            assertEquals(0, returns)
            assertSame(original, state.transition.currentState)
            assertSame(original, state.transition.targetState)
        } finally {
            events.cancel()
            scene.close()
        }
    }

    @Test
    fun heldSystemGestureLeavesMountedPageIdleThenReleaseStartsOrdinaryReturn() = runTest {
        var page by mutableStateOf("details")
        val state = EviloBackTransitionState(page) { it }
        val captured = state.target(page)
        val events = Channel<EviloBackEvent>(Channel.UNLIMITED)
        var returns = 0
        lateinit var scope: CoroutineScope
        lateinit var systemBack: EviloPredictiveBackAction
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            systemBack = rememberEviloPredictiveBackAction(true, state, page, page,
                onBack = { returns++; page = "catalog" })
            EviloPageTransition(page, { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            scope.launch { systemBack(events.receiveAsFlow()) }
            events.trySend(EviloBackEvent(0.4f))
            events.trySend(EviloBackEvent(1f))
            repeat(12) {
                frame(scene)
                assertEquals(0, returns)
                assertSame(captured, state.transition.currentState)
                assertSame(captured, state.transition.targetState)
                assertEquals(0f, state.transition.fraction)
                assertFalse(state.ordinaryTransitionRunning)
            }
            events.close()
            framesUntil(scene) { state.ordinaryTransitionRunning }
            assertEquals("catalog", page)
            assertEquals("details", state.transition.currentState.key)
            assertEquals("catalog", state.transition.targetState.key)
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "catalog" }
            repeat(8) { frame(scene); assertFalse(state.ordinaryTransitionRunning) }
            assertEquals(1, returns)
        } finally {
            scene.close()
            events.cancel()
        }
    }

    @Test
    fun cancellingSystemCollectorLeavesNoRollbackOrReplay() = runTest {
        val state = EviloBackTransitionState("details") { it }
        val captured = state.target("details")
        val events = Channel<EviloBackEvent>(Channel.UNLIMITED)
        var returns = 0
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            EviloPageTransition("details", { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            val gesture = scope.launch { state.handle(events.receiveAsFlow(), "details", { true }, { returns++ }) }
            events.trySend(EviloBackEvent(1f))
            repeat(3) { frame(scene) }
            gesture.cancel()
            framesUntil(scene) { gesture.isCompleted }
            repeat(12) {
                frame(scene)
                assertFalse(state.ordinaryTransitionRunning)
                assertSame(captured, state.transition.currentState)
                assertSame(captured, state.transition.targetState)
            }
            assertEquals(0, returns)
        } finally {
            scene.close()
            events.cancel()
        }
    }

    @Test
    fun immediateBackRetargetsEnterWithoutWaitingOrReplaying() = runTest {
        var page by mutableStateOf("catalog")
        val state = EviloBackTransitionState(page) { it }
        val catalog = state.target(page)
        var returns = 0
        lateinit var back: () -> Unit
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            back = rememberEviloBackAction(state, page, page) { returns++; page = "catalog" }
            EviloPageTransition(page, { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            page = "details"
            framesUntil(scene) { state.ordinaryTransitionRunning }
            state.target(page)
            back()
            runCurrent()
            assertEquals(1, returns)
            assertEquals("catalog", page)
            framesUntil(scene) { state.transition.targetState.key == "catalog" }
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "catalog" }
            assertEquals(1, returns)
            assertSame(catalog, state.transition.currentState)
        } finally {
            scene.close()
        }
    }

    @Test
    fun queuedBackDoesNotPopAReplacementDestination() = runTest {
        var page by mutableStateOf("catalog")
        val state = EviloBackTransitionState(page) { it }
        var returns = 0
        var finished = false
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            EviloPageTransition(page, { it }, { if (it == "catalog") 0 else 1 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            page = "details"
            framesUntil(scene) { state.ordinaryTransitionRunning }
            scope.launch {
                state.handle(emptyFlow(), "details", { page == "details" }, { returns++ })
                finished = true
            }
            runCurrent()
            page = "replacement"
            framesUntil(scene) { finished && !state.ordinaryTransitionRunning }
            assertEquals(0, returns)
            assertEquals("replacement", state.transition.currentState.key)
        } finally {
            scene.close()
        }
    }

    @Test
    fun cancelledBackDuringEnterLeavesForwardTransitionMountedAndRunning() = runTest {
        var page by mutableStateOf("catalog")
        val state = EviloBackTransitionState(page) { it }
        val events = Channel<EviloBackEvent>(Channel.UNLIMITED)
        var returns = 0
        var cancelled = false
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            EviloPageTransition(page, { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            page = "details"
            framesUntil(scene) { state.ordinaryTransitionRunning }
            scope.launch {
                try {
                    state.handle(events.receiveAsFlow(), "details", { true }, { returns++ })
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            events.trySend(EviloBackEvent(0.5f))
            frame(scene)
            assertEquals("catalog", state.transition.currentState.key)
            assertEquals("details", state.transition.targetState.key)
            events.close(CancellationException("Gesture cancelled"))
            framesUntil(scene) { cancelled && !state.ordinaryTransitionRunning }
            assertEquals(0, returns)
            assertEquals("details", state.transition.currentState.key)
        } finally {
            scene.close()
            events.cancel()
        }
    }

    @Test
    fun successiveNestedSettingsBackRetargetsWithoutWaitingForPriorReturn() = runTest {
        var page by mutableStateOf("settings")
        val depth: (String) -> Int = { when (it) { "settings" -> 1; "appearance" -> 2; else -> 3 } }
        val state = EviloBackTransitionState(page) { it }
        lateinit var back: () -> Unit
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            back = rememberEviloBackAction(state, page, page) {
                page = if (page == "fonts") "appearance" else "settings"
            }
            EviloPageTransition(page, { it }, depth, backState = state) {
                Box(Modifier.fillMaxSize().background(Color.White))
            }
        }
        try {
            frame(scene)
            page = "appearance"
            framesUntil(scene) { state.transition.currentState.key == page && !state.ordinaryTransitionRunning }
            page = "fonts"
            framesUntil(scene) { state.transition.currentState.key == page && !state.ordinaryTransitionRunning }
            back()
            assertEquals("appearance", page)
            framesUntil(scene) { state.transition.targetState.key == "appearance" && state.ordinaryTransitionRunning }
            back()
            assertEquals("settings", page, "The next visible route must return without waiting for the prior animation.")
            framesUntil(scene) { state.transition.targetState.key == "settings" }
            assertFalse(state.previewing)
            framesUntil(scene) { state.transition.currentState.key == "settings" && !state.ordinaryTransitionRunning }
        } finally {
            scene.close()
        }
    }

    @Test
    fun blockedReturnLeavesHolderIdleAndTheNextBackAnimatesNormally() = runTest {
        var page by mutableStateOf("fonts")
        val state = EviloBackTransitionState(page) { it }
        val captured = state.target(page)
        var blockedFinished = false
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            EviloPageTransition(page, { it }, { if (it == "fonts") 3 else 2 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            scope.launch {
                state.handle(flow { emit(EviloBackEvent(1f)) }, "fonts", { true }, {})
                blockedFinished = true
            }
            framesUntil(scene) { blockedFinished }
            assertSame(captured, state.transition.currentState)
            assertSame(captured, state.transition.targetState)
            scope.launch {
                state.handle(flow { emit(EviloBackEvent(1f)) }, "fonts", { page == "fonts" }, { page = "appearance" })
            }
            framesUntil(scene) { state.ordinaryTransitionRunning }
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "appearance" }
            assertSame(state.target(page), state.transition.currentState)
        } finally {
            scene.close()
        }
    }

    @Test
    fun pageTransitionStylesControlWhetherPagesSlideOrFade() = runTest {
        for ((style, slides) in listOf(
            PageTransitionStyle.FADE to false,
            PageTransitionStyle.SLIDE to true,
            PageTransitionStyle.SLIDE_FADE to true,
            PageTransitionStyle.NONE to false,
        )) {
            var page by mutableStateOf("appearance")
            val state = EviloBackTransitionState(page) { it }
            val bodies = mutableMapOf<String, LayoutCoordinates>()
            val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloPageTransitionStyle provides style) {
                    EviloPageTransition(page, { it }, { if (it == "fonts") 3 else 2 }, backState = state) { route ->
                        Box(Modifier.fillMaxSize().onGloballyPositioned { bodies[route] = it })
                    }
                }
            }
            try {
                frame(scene)
                page = "fonts"
                if (style == PageTransitionStyle.NONE) {
                    framesUntil(scene) {
                        !state.ordinaryTransitionRunning && state.transition.currentState.key == "fonts"
                    }
                } else {
                    framesUntil(scene) { state.ordinaryTransitionRunning }
                    repeat(8) { frame(scene) }
                    val outgoingX = bodies.getValue("appearance").positionInRoot().x
                    val incomingX = bodies.getValue("fonts").positionInRoot().x
                    if (slides) {
                        assertTrue(outgoingX < 0f, "$style: outgoing page at $outgoingX")
                        assertTrue(incomingX > 0f, "$style: incoming page at $incomingX")
                    } else {
                        assertEquals(0f, outgoingX)
                        assertEquals(0f, incomingX)
                    }
                    framesUntil(scene) {
                        !state.ordinaryTransitionRunning && state.transition.currentState.key == "fonts"
                    }
                }
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun appBarAndSystemReleaseUseTheSameOrdinaryFractionTimeline() = runTest {
        var page by mutableStateOf("details")
        val state = EviloBackTransitionState(page) { it }
        var returns = 0
        lateinit var back: () -> Unit
        lateinit var systemBack: EviloPredictiveBackAction
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            back = rememberEviloBackAction(state, page, page) { returns++; page = "catalog" }
            systemBack = rememberEviloPredictiveBackAction(true, state, page, page,
                onBack = { returns++; page = "catalog" })
            EviloPageTransition(page, { it }, { if (it == "details") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            back()
            framesUntil(scene) { state.transition.fraction > 0f }
            val firstFraction = state.transition.fraction
            repeat(6) { frame(scene) }
            assertEquals(96f / EviloMotion.PageScaleMillis, state.transition.fraction - firstFraction, 0.025f)
            val appBarFraction = state.transition.fraction
            assertEquals("catalog", page)
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "catalog" }
            page = "details"
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "details" }
            scope.launch { systemBack(flow { emit(EviloBackEvent(1f)) }) }
            framesUntil(scene) { state.transition.fraction > 0f }
            val systemFirstFraction = state.transition.fraction
            repeat(6) { frame(scene) }
            assertEquals(96f / EviloMotion.PageScaleMillis, state.transition.fraction - systemFirstFraction, 0.025f)
            assertEquals(appBarFraction, state.transition.fraction, 0.05f)
            framesUntil(scene) { !state.ordinaryTransitionRunning && state.transition.currentState.key == "catalog" }
            repeat(8) { frame(scene); assertFalse(state.ordinaryTransitionRunning) }
            assertEquals(2, returns)
        } finally {
            scene.close()
        }
    }

    @Test
    fun nestedBackLeavesParentIdleAndInactiveOutgoingCallbackCannotPopHome() = runTest {
        var home by mutableStateOf("browser")
        var media by mutableStateOf("details")
        val parent = EviloBackTransitionState(home) { it }
        val child = EviloBackTransitionState(media) { it }
        var homeReturns = 0
        var mediaReturns = 0
        lateinit var nested: EviloPredictiveBackAction
        lateinit var browser: EviloPredictiveBackAction
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            browser = rememberEviloPredictiveBackAction(home == "browser", parent, home, home,
                onBack = { homeReturns++; home = "root" })
            EviloPageTransition(home, { it }, { if (it == "browser") 1 else 0 }, backState = parent) { route ->
                if (route == "browser") {
                    nested = rememberEviloPredictiveBackAction(LocalEviloPageActive.current && media == "details",
                        child, media, media, onBack = { mediaReturns++; media = "catalog" },
                        canHandle = { home == "browser" && media == "details" })
                    EviloPageTransition(media, { it }, { if (it == "details") 1 else 0 }, backState = child) {
                        Box(Modifier.fillMaxSize())
                    }
                } else Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            val staleNested = nested
            scope.launch { nested(flow { emit(EviloBackEvent(1f)) }) }
            framesUntil(scene) { child.ordinaryTransitionRunning }
            assertFalse(parent.ordinaryTransitionRunning)
            assertSame(parent.transition.currentState, parent.transition.targetState)
            framesUntil(scene) { media == "catalog" && !child.ordinaryTransitionRunning }
            assertEquals(1, mediaReturns)
            assertEquals(0, homeReturns)
            scope.launch { staleNested(emptyFlow()) }
            repeat(3) { frame(scene) }
            assertEquals(1, mediaReturns)
            scope.launch { browser(emptyFlow()) }
            framesUntil(scene) { parent.ordinaryTransitionRunning }
            scope.launch { staleNested(emptyFlow()) }
            framesUntil(scene) { home == "root" && !parent.ordinaryTransitionRunning }
            assertEquals(1, homeReturns)
            assertEquals(1, mediaReturns)
        } finally {
            scene.close()
        }
    }

    @Test
    fun keyboardHidePendingDuringSearchEnterDoesNotDiscardTheNextSystemReturn() = runTest {
        var page by mutableStateOf("catalog")
        var imeVisible by mutableStateOf(false)
        val state = EviloBackTransitionState(page) { it }
        var returns = 0
        lateinit var systemBack: EviloPredictiveBackAction
        lateinit var scope: CoroutineScope
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            scope = rememberCoroutineScope()
            // Production route ownership remains enabled even when this IME value
            // still describes the keyboard that Android has just dismissed.
            systemBack = rememberEviloPredictiveBackAction(page == "search", state, page, page,
                onBack = { returns++; page = "catalog" })
            EviloPageTransition(page, { it }, { if (it == "search") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize().background(if (imeVisible) Color.Gray else Color.White))
            }
        }
        try {
            frame(scene)
            page = "search"
            imeVisible = true
            framesUntil(scene) { state.ordinaryTransitionRunning }
            // The IME consumed the first Back outside the app. Do not publish its
            // visibility update yet; immediately deliver the next completed Back.
            scope.launch { systemBack(emptyFlow()) }
            frame(scene)
            assertTrue(imeVisible)
            assertEquals(0, returns)
            framesUntil(scene) { page == "catalog" && !state.ordinaryTransitionRunning }
            assertEquals(1, returns)
            imeVisible = false
            repeat(8) { frame(scene) }
            assertEquals(1, returns)
        } finally {
            scene.close()
        }
    }

    @Test
    fun toolbarBackReturnsFromSearchOnce() = runTest {
        var page by mutableStateOf("search")
        val state = EviloBackTransitionState(page) { it }
        var returns = 0
        lateinit var back: () -> Unit
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            back = rememberEviloBackAction(state, page, page, enabled = page == "search") {
                returns++
                page = "catalog"
            }
            EviloPageTransition(page, { it }, { if (it == "search") 1 else 0 }, backState = state) {
                Box(Modifier.fillMaxSize())
            }
        }
        try {
            frame(scene)
            back()
            framesUntil(scene) { page == "catalog" && !state.ordinaryTransitionRunning }
            assertEquals(1, returns)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }

    private fun TestScope.framesUntil(scene: ImageComposeScene, condition: () -> Boolean) {
        repeat(100) {
            frame(scene)
            if (condition()) return
        }
        assertTrue(condition(), "Mounted transition did not settle within 1600ms")
    }
}
