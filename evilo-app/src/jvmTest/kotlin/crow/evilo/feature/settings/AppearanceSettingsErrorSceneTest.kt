package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsRepository
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.ThemeMode
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AppearanceSettingsErrorSceneTest {
    @Test
    fun loadFailureShowsReadableBannerAndRetryRecovers() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.repository.failRead = true
            fixture.store.initialize()
            settle(fixture.scene)
            assertEquals("Appearance fixture load failed.", fixture.store.state.value.error)
            assertFalse(fixture.store.state.value.initialized)
            assertTrue(fixture.hasText("Appearance fixture load failed."))
            val retry = fixture.button("Retry")
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            assertTrue(fixture.errorLayoutFits("Appearance fixture load failed."))
            capture(fixture.scene, "appearance-error-load-360")

            fixture.repository.failRead = false
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.initialized)
            assertNull(fixture.store.state.value.error)
            assertFalse(fixture.hasText("Appearance fixture load failed."))
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            capture(fixture.scene, "appearance-error-load-recovered-360")
        } finally { fixture.close() }
    }

    @Test
    fun saveFailureKeepsSettingsAndRetryReloadsTheBanner() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.repository.failWrite = true
            fixture.store.initialize()
            settle(fixture.scene)
            val original = fixture.store.state.value.settings
            assertEquals(ThemeMode.LIGHT, original.mode)
            val dark = fixture.modeButton("Dark")
            assertTrue(dark.boundsInRoot.height >= 47.5f,
                "Theme mode button needs a 48dp touch target: ${dark.boundsInRoot}")
            assertTrue(dark.boundsInRoot.left >= -0.5f && dark.boundsInRoot.right <= 360.5f,
                "Theme mode button outside 360dp: ${dark.boundsInRoot}")
            tap(fixture.scene, dark)
            settle(fixture.scene)
            val message = "Appearance fixture write failed. Check available storage and retry."
            assertEquals(message, fixture.store.state.value.error)
            assertEquals(original, fixture.store.state.value.settings)
            assertTrue(fixture.hasText(message))
            assertTrue(fixture.errorLayoutFits(message))
            val retry = fixture.button("Retry")
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            capture(fixture.scene, "appearance-error-save-360")

            fixture.repository.failWrite = false
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertNull(fixture.store.state.value.error)
            assertEquals(original, fixture.store.state.value.settings)
            assertFalse(fixture.hasText(message))
            capture(fixture.scene, "appearance-error-save-recovered-360")
        } finally { fixture.close() }
    }

    private class Fixture(scope: TestScope) {
        val repository = TestAppearanceRepository()
        val store = AppearanceSettingsStore(repository, scope)
        private val container = koinApplication { modules(module { single { store } }) }
        private val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = false, appearance = state.settings) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            AppearanceSettingsSection()
                        }
                    }
                }
            }
        }

        fun nodes(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }

        fun hasText(text: String): Boolean = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

        fun button(label: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

        fun modeButton(label: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

        fun errorLayoutFits(message: String): Boolean {
            val layouts = mutableListOf<TextLayoutResult>()
            nodes().forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            val messageLayouts = layouts.filter { it.layoutInput.text.text == message }
            if (messageLayouts.isEmpty()) return false
            return messageLayouts.all { layout ->
                !layout.multiParagraph.didExceedMaxLines && !layout.isLineEllipsized(0) &&
                    (0 until layout.lineCount).none { line ->
                        layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                    }
            }
        }

        suspend fun close() {
            scene.close()
            store.close()
            container.close()
        }
    }

    private class TestAppearanceRepository : AppearanceSettingsRepository {
        val initial = AppearanceSettings(mode = ThemeMode.LIGHT)
        private val stored = MutableStateFlow(initial)
        var failRead = false
        var failWrite = false
        override val appearanceSettings: Flow<AppearanceSettings> = flow {
            if (failRead) error("Appearance fixture load failed.")
            emit(stored.value)
        }

        override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings {
            if (failWrite) error("Appearance fixture write failed. Check available storage and retry.")
            val next = update(stored.value)
            stored.value = next
            return next
        }
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
