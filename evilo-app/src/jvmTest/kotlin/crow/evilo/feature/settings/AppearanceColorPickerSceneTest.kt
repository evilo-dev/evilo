package crow.evilo.feature.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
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

            // Locate the middle (Secondary) color slot card from semantics rather than hardcoded coordinates
            // so the tap stays accurate across OS font metrics and locales.
            val slots = colorSlotNodes(scene)
            assertEquals(3, slots.size, "Expected 3 custom color slot cards")
            val secondaryCenter = slots[1].boundsInRoot.center

            scene.sendPointerEvent(PointerEventType.Press, secondaryCenter)
            advanceTimeBy(20)
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            scene.sendPointerEvent(PointerEventType.Release, secondaryCenter)
            // Kick off the enter animation on the first frame, then sample mid-transition before settling.
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(64)
            runCurrent()
            val midExpand = renderSignature(scene)
            val expanded = settleSignature(scene, steps = 15, stepMs = 40)

            assertTrue(
                colorSlotNodes(scene)[1].config.getOrNull(SemanticsProperties.Selected) == true,
                "Secondary color slot should become selected after tapping",
            )
            assertNotEquals(collapsed, expanded, "HSV editor should expand after selecting a color slot")
            assertNotEquals(midExpand, expanded, "Expansion should animate smoothly across frames")
        } finally {
            scene.close()
        }
    }

    private fun colorSlotNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            if (node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton) {
                result += node
            }
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result.sortedBy { it.boundsInRoot.left }
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        val pixels = scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }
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
            scene.render(testScheduler.currentTime * 1_000_000L).close()
        }
        return renderSignature(scene)
    }
}
