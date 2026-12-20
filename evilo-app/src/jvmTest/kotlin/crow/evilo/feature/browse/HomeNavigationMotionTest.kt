package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class HomeNavigationMotionTest {
    @Test fun indicatorStretchesAndSettlesOnTheLastTapAfterReversing() = checkMotion { frame ->
        val initial = frame(0)
        val moving = List(9) { frame(3) }
        assertTrue(moving.any { it.count() > initial.count() + 4 })
        assertTrue(moving.all { it.count() <= initial.count() * 1.3f + 2 })
        assertTrue(moving.last().first > initial.first + 56)
        repeat(22) { frame(1) }
        assertEquals(initial.shift(56), frame(1))
    }

    @Test fun indicatorMovesFromTheRightInRtl() = checkMotion(direction = LayoutDirection.Rtl) { frame ->
        val initial = frame(0)
        assertTrue(initial.first >= 168)
        repeat(22) { frame(2) }
        assertEquals(initial.shift(-112), frame(2))
    }

    @Test fun disabledAnimationsSkipIntermediateShapes() = checkMotion(durationScale = 0f) { frame ->
        val initial = frame(0)
        val destination = initial.shift(168)
        val frames = List(4) { frame(3) }
        assertTrue(frames.all { it == initial || it == destination })
        assertEquals(destination, frames.last())
    }

    private fun IntRange.shift(dx: Int) = (first + dx)..(last + dx)

    private fun checkMotion(
        direction: LayoutDirection = LayoutDirection.Ltr,
        durationScale: Float = 1f,
        check: ((Int) -> IntRange) -> Unit,
    ) = runTest {
        var index by mutableIntStateOf(0)
        val scale = object : MotionDurationScale { override val scaleFactor = durationScale }
        // Four 52px slots with 4px gaps. Sample the fill through its center, excluding its shadow.
        val scene = ImageComposeScene(220, 52, coroutineContext = backgroundScope.coroutineContext + scale) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize()) { CapsuleIndicator(index, 52.dp, 56) }
                }
            }
        }
        try {
            check { target ->
                index = target
                testScheduler.advanceTimeBy(16)
                testScheduler.runCurrent()
                val bounds = scene.render(testScheduler.currentTime * 1_000_000L).use { frame ->
                    val pixels = frame.toComposeImageBitmap().toPixelMap()
                    val fill = (0 until 220).filter { x -> pixels[x, 26].alpha > 0.65f }
                    fill.first()..fill.last()
                }
                testScheduler.runCurrent()
                bounds
            }
        } finally { scene.close() }
    }
}
