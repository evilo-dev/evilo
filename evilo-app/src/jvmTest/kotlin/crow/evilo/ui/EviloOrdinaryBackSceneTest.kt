package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloOrdinaryBackSceneTest {
    @Test
    fun toolbarBackChangesTheRouteBeforeAnUnfinishedEnterSettles() = runTest {
        val fixture = Fixture(this, initialPage = "settings")
        try {
            frame(fixture.scene)
            fixture.page = "appearance"
            step(fixture.scene, 80)
            assertTrue(fixture.transition.ordinaryTransitionRunning)
            tapBack(fixture.scene)
            assertEquals("settings", fixture.page, "A visible Back button must not wait for the body animation.")
            assertEquals(1, fixture.returns)
            assertFalse(fixture.transition.previewing)
            step(fixture.scene, 700)
            assertEquals("settings", fixture.transition.transition.currentState.key)
            capture(fixture.scene, "ordinary-back-after-enter")
        } finally { fixture.scene.close() }
    }

    @Test
    fun aPermanentlyBusyAnimatorAndARejectedReturnCannotLatchTheButton() = runTest {
        val fixture = Fixture(this, animateBody = false)
        try {
            frame(fixture.scene)
            fixture.transition.mounted(running = true)
            fixture.allowNavigation = false
            tapBack(fixture.scene)
            assertEquals(1, fixture.returns)
            assertEquals("appearance", fixture.page)
            fixture.back()
            assertEquals(1, fixture.returns, "Duplicate callbacks for this route must be ignored briefly.")
            advanceTimeBy(125)
            runCurrent()
            fixture.allowNavigation = true
            fixture.back()
            assertEquals(2, fixture.returns)
            assertEquals("settings", fixture.page, "Retry must work even if the animator never reports idle.")
        } finally { fixture.scene.close() }
    }

    @Test
    fun eachNewRouteCanReturnImmediatelyButTheOldCallbackCannotPopIt() = runTest {
        val fixture = Fixture(this, initialPage = "fonts")
        try {
            frame(fixture.scene)
            val oldBack = fixture.back
            oldBack()
            assertEquals("appearance", fixture.page)
            frame(fixture.scene)
            oldBack()
            assertEquals(1, fixture.returns)
            fixture.back()
            assertEquals("settings", fixture.page)
            assertEquals(2, fixture.returns, "A new route does not inherit the previous route's click suppression.")
            step(fixture.scene, 700)
            assertEquals("settings", fixture.transition.transition.currentState.key)
            assertFalse(fixture.transition.previewing)
        } finally { fixture.scene.close() }
    }

    @Test
    fun holdingBackDoesNotPreviewAnotherPageAndReleaseReturnsOnce() = runTest {
        val fixture = Fixture(this, initialPage = "fonts", dark = true)
        try {
            frame(fixture.scene)
            fixture.scene.sendPointerEvent(PointerEventType.Press, BackPosition)
            step(fixture.scene, 1_000)
            assertEquals("fonts", fixture.page)
            assertEquals(0, fixture.returns)
            assertFalse(fixture.transition.previewing)
            assertEquals("fonts", fixture.transition.transition.targetState.key)
            fixture.scene.sendPointerEvent(PointerEventType.Release, BackPosition)
            runCurrent()
            assertEquals("appearance", fixture.page)
            assertEquals(1, fixture.returns)
        } finally { fixture.scene.close() }
    }

    @Test
    fun backDuringThemeCaptureAppliesTheAcceptedChangeOnceAndCancelsTheCover() = runTest {
        val fixture = Fixture(this, withReveal = true)
        try {
            frame(fixture.scene)
            fixture.reveal.change {
                fixture.themeWrites++
                fixture.appearance = fixture.appearance.copy(preset = ThemePreset.OCEAN)
                fixture.revision++
            }
            runCurrent()
            assertTrue(fixture.reveal.running)
            assertEquals(0, fixture.themeWrites, "The old-theme draw has not been supplied yet.")
            fixture.back()
            assertEquals("settings", fixture.page)
            assertEquals(1, fixture.themeWrites)
            assertFalse(fixture.reveal.running)
            step(fixture.scene, 700)
            assertEquals(1, fixture.themeWrites)
            assertEquals(ThemePreset.OCEAN, fixture.appearance.preset)
            capture(fixture.scene, "ordinary-back-during-theme-capture")
        } finally { fixture.scene.close() }
    }

    @Test
    fun backDuringASlowThemeSaveDoesNotClearANewerRevealOrRepeatTheWrite() = runTest {
        val fixture = Fixture(this, withReveal = true, dark = true)
        try {
            frame(fixture.scene)
            fixture.reveal.change { fixture.themeWrites++; fixture.saving = true }
            framesUntil(fixture.scene) { fixture.themeWrites == 1 }
            assertTrue(fixture.reveal.running)
            fixture.back()
            assertEquals("settings", fixture.page)
            assertEquals(1, fixture.themeWrites)
            assertFalse(fixture.reveal.running)
            fixture.reveal.change {
                fixture.themeWrites++
                fixture.appearance = fixture.appearance.copy(preset = ThemePreset.OCEAN)
                fixture.revision++
                fixture.saving = false
            }
            runCurrent()
            assertTrue(fixture.reveal.running, "The canceled request's finally block must not clear the newer request.")
            framesUntil(fixture.scene) { fixture.themeWrites == 2 && !fixture.reveal.running }
            assertEquals(2, fixture.themeWrites)
            assertEquals("settings", fixture.page)
            capture(fixture.scene, "ordinary-back-after-slow-theme-save")
        } finally { fixture.scene.close() }
    }

    private class Fixture(scope: TestScope, initialPage: String = "appearance", animateBody: Boolean = true,
        withReveal: Boolean = false, dark: Boolean = false) {
        var page by mutableStateOf(initialPage)
        var appearance by mutableStateOf(AppearanceSettings())
        var revision by mutableStateOf(0L)
        var saving by mutableStateOf(false)
        var allowNavigation = true
        var returns = 0
        var themeWrites = 0
        lateinit var back: () -> Unit
        lateinit var reveal: EviloThemeRevealState
        val transition = EviloBackTransitionState(initialPage) { it }
        val scene = ImageComposeScene(400, 800, coroutineContext = scope.backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = dark, appearance = appearance) {
                val content: @Composable () -> Unit = {
                    reveal = LocalEviloThemeReveal.current
                    back = rememberEviloBackAction(transition, page, page) {
                        returns++
                        if (allowNavigation) page = if (page == "fonts") "appearance" else "settings"
                    }
                    EviloBackHandler(true, transition, page, page, onBack = {
                        returns++
                        if (allowNavigation) page = if (page == "fonts") "appearance" else "settings"
                    })
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column {
                            Box(Modifier.fillMaxWidth().height(64.dp)) {
                                IconButton(onClick = back) { Icon(EviloIcons.Back, "Back") }
                            }
                            if (animateBody) EviloPageTransition(page, { it }, { if (it == "fonts") 3 else if (it == "appearance") 2 else 1 },
                                modifier = Modifier.weight(1f), backState = transition) { Text(it) }
                            else Text(page)
                        }
                    }
                }
                if (withReveal) EviloThemeRevealHost(appearance, revision, saving, content)
                else content()
            }
        }
    }

    private fun TestScope.tapBack(scene: ImageComposeScene) {
        scene.sendPointerEvent(PointerEventType.Press, BackPosition)
        advanceTimeBy(20)
        frame(scene)
        scene.sendPointerEvent(PointerEventType.Release, BackPosition)
        runCurrent()
    }
    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
    }
    private fun TestScope.step(scene: ImageComposeScene, millis: Long) {
        var remaining = millis
        while (remaining > 0L) {
            val chunk = minOf(20L, remaining)
            advanceTimeBy(chunk)
            frame(scene)
            remaining -= chunk
        }
    }
    private fun TestScope.framesUntil(scene: ImageComposeScene, condition: () -> Boolean) {
        repeat(180) {
            frame(scene)
            if (condition()) return
            advanceTimeBy(20)
        }
        assertTrue(condition(), "Scene did not reach the requested state.")
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
    private companion object { val BackPosition = Offset(24f, 24f) }
}
