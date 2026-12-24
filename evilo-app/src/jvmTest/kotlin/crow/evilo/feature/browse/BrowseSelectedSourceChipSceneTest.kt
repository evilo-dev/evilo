package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class BrowseSelectedSourceChipSceneTest {
    @Test
    fun selectedSourceChipDisplaysRespectsEnabledAndClearsFilterOnClick() = runTest {
        var selectedName by mutableStateOf<String?>("Example Source")
        var enabled by mutableStateOf(false)
        var clears = 0

        val scene = ImageComposeScene(320, 120, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BrowseSelectedSourceChip(
                        sourceName = selectedName,
                        enabled = enabled,
                        onClear = {
                            clears += 1
                            selectedName = null
                        },
                    )
                }
            }
        }
        try {
            val visibleSignature = settleSignature(scene, steps = 8, stepMs = 40)

            // Disabled chip ignores tap
            tapCenter(scene, 160f, 60f)
            assertEquals(0, clears)
            assertEquals("Example Source", selectedName)

            // Enabled chip clears filter and animates out
            enabled = true
            settleSignature(scene, steps = 2, stepMs = 20)
            tapCenter(scene, 160f, 60f)
            assertEquals(1, clears)
            assertNull(selectedName)

            val clearedSignature = settleSignature(scene, steps = 15, stepMs = 40)
            assertNotEquals(visibleSignature, clearedSignature)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.tapCenter(scene: ImageComposeScene, x: Float, y: Float) {
        scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L)
        scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
        advanceTimeBy(40)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L)
    }

    private fun TestScope.settleSignature(scene: ImageComposeScene, steps: Int, stepMs: Long): Long {
        var image = scene.render(testScheduler.currentTime * 1_000_000L)
        repeat(steps) {
            advanceTimeBy(stepMs)
            runCurrent()
            image = scene.render(testScheduler.currentTime * 1_000_000L)
        }
        val pixels = image.toComposeImageBitmap().toPixelMap()
        var hash = 1125899906842597L
        for (y in 0 until pixels.height step 4) {
            for (x in 0 until pixels.width step 4) {
                hash = hash * 31L + pixels[x, y].value.toLong()
            }
        }
        return hash
    }
}
