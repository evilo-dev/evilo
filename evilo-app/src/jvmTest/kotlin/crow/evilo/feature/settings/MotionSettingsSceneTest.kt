package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.ui.EviloThemeRevealHost
import crow.evilo.ui.EviloThemeRevealState
import crow.evilo.ui.LocalEviloThemeReveal
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MotionSettingsSceneTest {
    @Test
    fun motionPageExposesPacePageTransitionThemeRevealAndReset() = runTest {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val store = AppearanceSettingsStore(preferences, backgroundScope)
        store.initialize()
        val container = koinApplication { modules(module { single { store } }) }
        val toasts = EviloToastState()
        val scene = ImageComposeScene(420, 1000, coroutineContext = backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                EviloTheme(darkTheme = false, appearance = state.settings) {
                    CompositionLocalProvider(LocalEviloToastState provides toasts) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            MotionSettingsSection()
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            assertEquals(MotionPace.STANDARD, store.state.value.settings.motionPace)
            assertEquals(1f, EviloMotion.durationScale)

            tap(scene, scene.node(Role.RadioButton, "Quick"))
            settle(scene)
            assertEquals(MotionPace.QUICK, store.state.value.settings.motionPace)
            assertEquals(0.65f, EviloMotion.durationScale)

            tap(scene, scene.node(Role.RadioButton, "Slide"))
            settle(scene)
            assertEquals(PageTransitionStyle.SLIDE, store.state.value.settings.pageTransition)

            val reveal = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
                    node.config.getOrNull(SemanticsActions.OnClick) != null
            }
            tap(scene, reveal)
            settle(scene)
            assertFalse(store.state.value.settings.themeReveal)

            val reset = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Reset motion" } == true
            }
            tap(scene, reset)
            settle(scene)
            assertEquals(MotionPace.STANDARD, store.state.value.settings.motionPace)
            assertEquals(PageTransitionStyle.SLIDE_FADE, store.state.value.settings.pageTransition)
            assertTrue(store.state.value.settings.themeReveal)
            assertEquals(1f, EviloMotion.durationScale)
        } finally {
            scene.close()
            store.close()
            container.close()
        }
        assertEquals(1f, EviloMotion.durationScale)
    }

    @Test
    fun disabledThemeRevealAndOffPaceApplyAppearanceChangesImmediately() = runTest {
        for (appearance in listOf(
            AppearanceSettings(themeReveal = false),
            AppearanceSettings(motionPace = MotionPace.OFF),
        )) {
            var applied = 0
            var reveal: EviloThemeRevealState? = null
            val scene = ImageComposeScene(200, 200, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false, appearance = appearance) {
                    EviloThemeRevealHost(appearance, revision = 0L, saving = false) {
                        val state = LocalEviloThemeReveal.current
                        SideEffect { reveal = state }
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            try {
                settle(scene, frames = 4)
                val state = assertNotNull(reveal)
                state.change { applied++ }
                assertEquals(1, applied)
                assertFalse(state.running, "A disabled reveal must not retain an old frame.")
            } finally {
                scene.close()
            }
        }
        assertEquals(1f, EviloMotion.durationScale)
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 12) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
            runCurrent()
        }
        runCurrent()
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        val center = node.boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press, center)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, center)
        runCurrent()
    }

    private fun ImageComposeScene.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun ImageComposeScene.node(role: Role, label: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsProperties.Role) == role &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }
}
