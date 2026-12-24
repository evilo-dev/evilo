package crow.evilo.feature.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AppearanceColorPickerSceneTest {
    @Test
    fun selectingColorSlotSmoothlyExpandsHsvEditor() = runTest {
        val saved = CustomThemeColors()
        var settings by mutableStateOf(AppearanceSettings(preset = ThemePreset.CUSTOM, customColors = saved))

        val scene = ImageComposeScene(480, 960, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                    AppearanceCustomColorsEditor(
                        settings = settings,
                        savedColors = saved,
                        enabled = true,
                        canApply = true,
                        onColorChange = { slot, rgb ->
                            val current = settings.customColors
                            val updated = when (slot) {
                                0 -> current.copy(primary = rgb)
                                1 -> current.copy(secondary = rgb)
                                else -> current.copy(tertiary = rgb)
                            }
                            settings = settings.copy(customColors = updated)
                        },
                        onReset = { settings = settings.copy(customColors = saved) },
                        onApply = {},
                    )
                }
            }
        }
        try {
            val collapsed = settleSignature(scene, steps = 6, stepMs = 40)

            // Tap the middle (Secondary) color slot card to switch slot and expand HSV sliders.
            scene.sendPointerEvent(PointerEventType.Press, Offset(240f, 360f))
            advanceTimeBy(20)
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L)
            scene.sendPointerEvent(PointerEventType.Release, Offset(240f, 360f))
            advanceTimeBy(40)
            runCurrent()
            val midExpand = renderSignature(scene)
            val expanded = settleSignature(scene, steps = 15, stepMs = 40)

            assertNotEquals(collapsed, expanded, "HSV editor should expand after selecting a color slot")
            assertNotEquals(midExpand, expanded, "Expansion should animate smoothly across frames")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        val pixels = scene.render(testScheduler.currentTime * 1_000_000L).toComposeImageBitmap().toPixelMap()
        var hash = 1125899906842597L
        for (y in 0 until pixels.height step 6) {
            for (x in 0 until pixels.width step 6) {
                hash = hash * 31L + pixels[x, y].value.toLong()
            }
        }
        return hash
    }

    private fun TestScope.settleSignature(scene: ImageComposeScene, steps: Int, stepMs: Long): Long {
        repeat(steps) {
            advanceTimeBy(stepMs)
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L)
        }
        return renderSignature(scene)
    }
}
