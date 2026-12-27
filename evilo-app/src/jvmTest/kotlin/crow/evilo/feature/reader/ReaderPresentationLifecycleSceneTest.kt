package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import crow.evilo.ui.EviloBackTransitionState
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.eviloOrdinaryPageTransform
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Source regressions for transition-owner replacement and reader-native lease lifetime. */
@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReaderPresentationLifecycleSceneTest {
    @Test
    fun connectingRecreatesTheObserverButLaterDetailsNavigationStillAnimates() = runTest {
        val session = mutableStateOf<Any?>(null)
        val page = mutableStateOf("catalog")
        lateinit var state: EviloBackTransitionState<String>
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            val owner = key(session.value) { remember { EviloBackTransitionState(page.value) { it } } }
            state = owner
            // The pending and connected owners must have separately mounted observer effects.
            key(session.value) {
                SharedTransitionLayout {
                    EviloPageTransition(page.value, { it }, { if (it == "details") 1 else 0 }, backState = owner) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        try {
            repeat(3) { frame(scene) }
            session.value = Any()
            repeat(3) { frame(scene) }
            page.value = "details"
            repeat(8) { frame(scene) }
            assertTrue(state.ordinaryTransitionRunning)
            assertEquals("catalog", state.transition.currentState.key)
            assertEquals("details", state.transition.targetState.key)
            assertTrue(state.transition.fraction > 0f && state.transition.fraction < 1f)
            repeat(40) { frame(scene) }
            assertEquals("details", state.transition.currentState.key)
        } finally { scene.close() }
    }

    @Test
    fun backPageTransitionKeepsOutgoingAboveIncomingDestination() {
        val forward = eviloOrdinaryPageTransform(1, 2, layoutDirection = 1,
            style = crow.evilo.appearance.PageTransitionStyle.SLIDE_FADE)
        assertEquals(2f, forward.targetContentZIndex,
            "Push must place the deeper destination above the outgoing page.")
        val backward = eviloOrdinaryPageTransform(-1, 0, layoutDirection = 1,
            style = crow.evilo.appearance.PageTransitionStyle.SLIDE_FADE)
        assertEquals(-1f, backward.targetContentZIndex,
            "Back must place the destination beneath the outgoing page so the slide is visible.")
    }

    @Test
    fun recreatingTransitionSlotWithSameOwnerDoesNotReuseASeekableTransitionState() = runTest {
        val slot = mutableStateOf(0)
        val page = mutableStateOf("catalog")
        lateinit var owner: EviloBackTransitionState<String>
        val scene = ImageComposeScene(400, 800, coroutineContext = backgroundScope.coroutineContext) {
            owner = remember { EviloBackTransitionState(page.value) { it } }
            key(slot.value) {
                SharedTransitionLayout {
                    EviloPageTransition(page.value, { it }, { if (it == "details") 1 else 0 }, backState = owner) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        try {
            repeat(3) { frame(scene) }
            slot.value = 1
            repeat(3) { frame(scene) }
            page.value = "details"
            repeat(8) { frame(scene) }
            assertEquals("catalog", owner.transition.currentState.key)
            assertEquals("details", owner.transition.targetState.key)
            repeat(40) { frame(scene) }
            assertEquals("details", owner.transition.currentState.key)
        } finally { scene.close() }
    }

    @Test
    fun settingUpdatesDoNotRestoreOrientationUntilTheReaderLeaves() = runTest {
        val applied = mutableListOf<ReaderSettings>()
        var closes = 0
        val effects = object : ReaderPlatformEffects {
            override val capabilities = ReaderPlatformCapabilities(orientation = true, brightness = true)
            override fun apply(settings: ReaderSettings) { applied += settings }
            override fun close() { closes++ }
        }
        val settings = mutableStateOf(ReaderSettings(orientation = ReaderOrientation.LANDSCAPE))
        val active = mutableStateOf(true)
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            ReaderPlatformLease(effects, settings.value, active.value)
        }
        try {
            frame(scene)
            assertEquals(0, closes)
            settings.value = settings.value.copy(brightnessPercent = 60)
            frame(scene)
            settings.value = settings.value.copy(orientation = ReaderOrientation.PORTRAIT)
            frame(scene)
            assertEquals(0, closes)
            assertEquals(ReaderOrientation.PORTRAIT, applied.last().orientation)
            assertEquals(60, applied.last().brightnessPercent)
            active.value = false
            frame(scene)
            assertEquals(1, closes)
        } finally { scene.close() }
    }

    @Test
    fun browserScopedLeaseSurvivesChapterAndTransientPresentationChanges() = runTest {
        val applied = mutableListOf<ReaderSettings>()
        var closes = 0
        val effects = object : ReaderPlatformEffects {
            override val capabilities = ReaderPlatformCapabilities(orientation = true)
            override fun apply(settings: ReaderSettings) { applied += settings }
            override fun close() { closes++ }
        }
        val settings = mutableStateOf(ReaderSettings(orientation = ReaderOrientation.LANDSCAPE))
        val active = mutableStateOf(true)
        val chapter = mutableStateOf("one")
        val contentVisible = mutableStateOf(true)
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            // This owner is outside chapter/theme/loading presentation copies, as in the browser route.
            ReaderPlatformLease(effects, settings.value, active.value)
            if (contentVisible.value) key(chapter.value) { Box(Modifier.fillMaxSize()) }
        }
        try {
            frame(scene)
            chapter.value = "two"
            frame(scene)
            contentVisible.value = false
            frame(scene)
            settings.value = settings.value.copy(background = ReaderBackground.DARK)
            frame(scene)
            contentVisible.value = true
            frame(scene)
            assertEquals(0, closes)
            assertEquals(1, applied.size)
            assertEquals(ReaderOrientation.LANDSCAPE, applied.single().orientation)
            active.value = false
            frame(scene)
            assertEquals(1, closes)
        } finally { scene.close() }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        advanceTimeBy(16)
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
    }
}
