package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloSingleChoiceMotionSceneTest {
    @Test
    fun selectedFillContrastsWithTheRestOfTheTrackInBothTones() = runTest {
        for (dark in listOf(false, true)) {
            val scene = ImageComposeScene(360, 104, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.padding(16.dp)) {
                            EviloSingleChoice("Layout", 0, listOf(0 to "Grid", 1 to "List"), true, {})
                        }
                    }
                }
            }
            try {
                repeat(18) {
                    runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24)
                }
                scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                    val pixels = image.toComposeImageBitmap().toPixelMap()
                    val selected = pixels[50, 40].luminance()
                    val other = pixels[220, 40].luminance()
                    val ratio = (maxOf(selected, other) + .05f) / (minOf(selected, other) + .05f)
                    kotlin.test.assertTrue(ratio >= 3f, "Selected and idle segments need distinct fills: $ratio, dark=$dark")
                }
            } finally { scene.close() }
        }
    }

    @Test
    fun segmentedSelectionInterpolatesFillAndContentInsteadOfSnapping() = runTest {
        var selected by mutableStateOf(0)
        val scene = ImageComposeScene(420, 120, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.padding(24.dp)) {
                        EviloSingleChoice(
                            title = "Scope",
                            current = selected,
                            choices = listOf(0 to "All plugins", 1 to "Installed"),
                            enabled = true,
                            onSelect = { selected = it },
                        )
                    }
                }
            }
        }
        fun frame() {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
        }
        fun settle(frames: Int = 20) {
            repeat(frames) {
                frame()
                advanceTimeBy(16)
                runCurrent()
            }
        }
        fun capture(points: List<IntOffset>): List<Color> {
            runCurrent()
            return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                val pixels = image.toComposeImageBitmap().toPixelMap()
                points.map { pixels[it.x, it.y] }
            }
        }
        fun step(elapsedMs: Long, points: List<IntOffset>): List<Color> {
            var remaining = elapsedMs
            while (remaining > 0L) {
                val chunk = minOf(16L, remaining)
                advanceTimeBy(chunk)
                runCurrent()
                scene.render(testScheduler.currentTime * 1_000_000L).close()
                runCurrent()
                remaining -= chunk
            }
            return capture(points)
        }
        fun choices(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
            .sortedBy { it.boundsInRoot.left }

        try {
            settle()
            val buttons = choices()
            assertEquals(2, buttons.size)
            val left = buttons[0].boundsInRoot
            val right = buttons[1].boundsInRoot
            val points = listOf(
                IntOffset((left.left + 8f).roundToInt(), left.center.y.roundToInt()),
                IntOffset((right.left + 8f).roundToInt(), right.center.y.roundToInt()),
            )
            val before = capture(points)

            selected = 1
            val mid = step(112, points)
            assertNotEquals(before[0], mid[0], "The deselected segment fill must interpolate.")
            assertNotEquals(before[1], mid[1], "The selected segment fill must interpolate.")

            val settled = step(400, points)
            assertNotEquals(mid[0], settled[0], "The deselected segment fill must finish animating.")
            assertNotEquals(mid[1], settled[1], "The selected segment fill must finish animating.")
            assertNotEquals(before[0], settled[0])
            assertNotEquals(before[1], settled[1])
        } finally {
            scene.close()
        }
    }
}
