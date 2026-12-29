package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.motion_reset_done
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsRepository
import crow.evilo.ui.EviloThemeRevealHost
import crow.evilo.ui.EviloThemeRevealState
import crow.evilo.ui.LocalEviloPageActive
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
import crow.evilo.ui.EviloToastHost
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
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

            val pageChooser = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Page transitions") == true
            }
            tap(scene, pageChooser)
            settle(scene)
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
            assertTrue(reset.boundsInRoot.height >= 47.5f,
                "Reset motion needs a 48dp touch target: ${reset.boundsInRoot}")
            assertTrue(reset.boundsInRoot.left >= -0.5f && reset.boundsInRoot.right <= 420.5f,
                "Reset motion outside 420dp: ${reset.boundsInRoot}")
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

    @Test
    fun resetWaitsForCommitThenShowsCompletionOnceAndDoesNotReplayOnReopen() = runTest {
        val fixture = ResetFixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            assertTrue(fixture.repository.started.isCompleted)
            assertTrue(fixture.store.state.value.saving)
            assertNull(fixture.toasts.current, "A blocked reset must not claim success before persistence commits.")
            assertTrue(fixture.resetButton().config.getOrNull(SemanticsProperties.Disabled) != null)
            capture(fixture.scene, "motion-reset-saving")
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            assertEquals(1, fixture.repository.writes)

            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(AppearanceSettings(), fixture.store.state.value.settings)
            assertEquals(1, fixture.repository.writes)
            assertEquals(1L, fixture.store.state.value.resetSuccessCount)
            val notice = assertNotNull(fixture.toasts.current)
            assertEquals(fixture.completionLabel, notice.message)
            assertFalse(notice.error)
            capture(fixture.scene, "motion-reset-success")

            fixture.toasts.dismiss(notice.id)
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Recomposition must not replay the same completion.")
            fixture.open = false
            settle(fixture.scene)
            fixture.open = true
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Reopening the motion page must not replay an old reset result.")
        } finally { fixture.close() }
    }

    @Test
    fun failedResetKeepsOriginalSettingsAndErrorWithoutSuccessToast() = runTest {
        val fixture = ResetFixture(this)
        try {
            fixture.repository.fail = true
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Failure must not be preceded by a premature success notice.")
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            assertEquals("Motion fixture write failed.", fixture.store.state.value.error)
            assertEquals(0L, fixture.store.state.value.resetSuccessCount)
            assertNull(fixture.toasts.current)
            assertTrue(fixture.scene.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Motion fixture write failed." } == true
            })
            capture(fixture.scene, "motion-reset-failure")
            val retry = fixture.retryButton()
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertNull(fixture.store.state.value.error)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            assertFalse(fixture.scene.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Motion fixture write failed." } == true
            })
            capture(fixture.scene, "motion-error-save-recovered")
        } finally { fixture.close() }
    }

    @Test
    fun motionLoadFailureShowsRetryBannerAndRecovers() = runTest {
        val fixture = LoadFailureFixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            assertEquals("Motion fixture load failed.", fixture.store.state.value.error)
            assertFalse(fixture.store.state.value.initialized)
            assertTrue(fixture.scene.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Motion fixture load failed." } == true
            })
            val retry = fixture.retryButton()
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            capture(fixture.scene, "motion-error-load")
            fixture.repository.failRead = false
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.initialized)
            assertNull(fixture.store.state.value.error)
            assertFalse(fixture.scene.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Motion fixture load failed." } == true
            })
            capture(fixture.scene, "motion-error-load-recovered")
        } finally { fixture.close() }
    }

    @Test
    fun resetCompletingWhilePageInactiveDoesNotPublishStaleCompletion() = runTest {
        val fixture = ResetFixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            fixture.active = false
            settle(fixture.scene)
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(1L, fixture.store.state.value.resetSuccessCount)
            assertNull(fixture.toasts.current)
            fixture.active = true
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Reactivation must not publish a stale reset result.")
        } finally { fixture.close() }
    }

    private inner class LoadFailureFixture(scope: TestScope) {
        val repository = ReadFailingAppearanceRepository()
        val store = AppearanceSettingsStore(repository, scope)
        val container = koinApplication { modules(module { single { store } }) }
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 900, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = false, appearance = state.settings) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            MotionSettingsSection()
                        }
                    }
                }
            }
        }

        fun retryButton(): SemanticsNode = scene.nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Retry" } == true
        }

        suspend fun close() {
            scene.close()
            store.close()
            container.close()
        }
    }

    private class ReadFailingAppearanceRepository : AppearanceSettingsRepository {
        val initial = AppearanceSettings(motionPace = MotionPace.GENTLE)
        var failRead = true
        override val appearanceSettings: kotlinx.coroutines.flow.Flow<AppearanceSettings> =
            kotlinx.coroutines.flow.flow {
                if (failRead) error("Motion fixture load failed.")
                emit(initial)
            }

        override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings =
            update(initial)
    }

    private class BlockingAppearanceRepository : AppearanceSettingsRepository {
        val initial = AppearanceSettings(
            motionPace = MotionPace.GENTLE,
            pageTransition = PageTransitionStyle.FADE,
            themeReveal = false,
        )
        override val appearanceSettings = MutableStateFlow(initial)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var writes = 0
        var fail = false
        override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings {
            writes++
            started.complete(Unit)
            release.await()
            if (fail) error("Motion fixture write failed.")
            val next = update(appearanceSettings.value)
            appearanceSettings.value = next
            return next
        }
    }

    private inner class ResetFixture(scope: TestScope) {
        val repository = BlockingAppearanceRepository()
        val store = AppearanceSettingsStore(repository, scope)
        val container = koinApplication { modules(module { single { store } }) }
        val toasts = EviloToastState()
        var open by mutableStateOf(true)
        var active by mutableStateOf(true)
        var completionLabel = ""
        val scene = ImageComposeScene(420, 1200, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                val completion = stringResource(Res.string.motion_reset_done)
                SideEffect { completionLabel = completion }
                CompositionLocalProvider(LocalEviloToastState provides toasts, LocalEviloPageActive provides active) {
                    EviloTheme(darkTheme = false, appearance = state.settings) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            if (open) MotionSettingsSection()
                        }
                        EviloToastHost(toasts, expanded = false)
                    }
                }
            }
        }

        fun resetButton(): SemanticsNode = scene.nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Reset motion" } == true
        }

        fun retryButton(): SemanticsNode = scene.nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Retry" } == true
        }

        suspend fun close() {
            repository.release.complete(Unit)
            scene.close()
            store.close()
            container.close()
        }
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

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
