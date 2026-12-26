package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
        val initial = frame(0, CapsuleDragState())
        val moving = List(9) { frame(3, CapsuleDragState()) }
        assertTrue(moving.any { it.count() > initial.count() + 4 })
        assertTrue(moving.all { it.count() <= initial.count() * 1.45f + 2 })
        assertTrue(moving.last().first > initial.first + 56)
        repeat(60) { frame(1, CapsuleDragState()) }
        assertEquals(initial.shift(56), frame(1, CapsuleDragState()))
    }

    @Test fun indicatorOvershootsAndJellySettlesOnTap() = checkMotion { frame ->
        val initial = frame(0, CapsuleDragState())
        val target = initial.shift(112)
        val trajectory = List(40) { frame(2, CapsuleDragState()) }
        // Underdamped spring overshoots past target center and jelly squish momentarily compresses width below resting.
        assertTrue(trajectory.any { it.last > target.last }, "Expected underdamped position overshoot past $target")
        assertTrue(trajectory.any { it.count() < initial.count() }, "Expected jelly squish compression below resting width")
        repeat(30) { frame(2, CapsuleDragState()) }
        assertEquals(target, frame(2, CapsuleDragState()))
    }

    @Test fun dragFollowsLiftedAndSnapsWithBounceOnRelease() = checkMotion { frame ->
        val initial = frame(0, CapsuleDragState())
        val dragging = List(12) { step ->
            val raw = 1.6f * (step + 1) / 12f
            frame(
                0,
                CapsuleDragState(
                    dragging = true,
                    position = capsuleMagneticPosition(raw, maxIndex = 3),
                    overscroll = capsuleOverscroll(raw, maxIndex = 3),
                ),
            )
        }
        // Lifted drag pill expands and tracks the finger smoothly across tabs.
        assertTrue(dragging.last().count() > initial.count() + 3, "dragging=${dragging.last()} initial=$initial")
        val initialCenter = (initial.first + initial.last) / 2
        val draggedCenter = (dragging.last().first + dragging.last().last) / 2
        assertTrue(draggedCenter > initialCenter + 56, "draggedCenter=$draggedCenter initialCenter=$initialCenter dragging=${dragging.last()}")

        val release = CapsuleDragState(
            dragging = false,
            position = 2f,
            overscroll = 0f,
            releaseId = 1,
            releaseVelocity = 8f,
        )
        val settling = List(40) { frame(2, release) }
        val target = initial.shift(112)
        assertTrue(settling.any { it.last > target.last }, "Expected elastic overshoot on release")
        repeat(30) { frame(2, release) }
        assertEquals(target, frame(2, release))
    }

    @Test fun indicatorMovesFromTheRightInRtl() = checkMotion(direction = LayoutDirection.Rtl) { frame ->
        val initial = frame(0, CapsuleDragState())
        assertTrue(initial.first >= 168)
        repeat(60) { frame(2, CapsuleDragState()) }
        assertEquals(initial.shift(-112), frame(2, CapsuleDragState()))
    }

    @Test fun disabledAnimationsSkipIntermediateShapes() = checkMotion(durationScale = 0f) { frame ->
        val initial = frame(0, CapsuleDragState())
        val destination = initial.shift(168)
        val frames = List(4) { frame(3, CapsuleDragState()) }
        assertTrue(frames.all { it == initial || it == destination })
        assertEquals(destination, frames.last())
    }

    @Test fun magneticMappingPullsTowardCentersAndRubberBandsAtEdges() {
        // Strictly monotonic across the strip.
        var previous = Float.NEGATIVE_INFINITY
        for (step in -20..80) {
            val raw = step / 20f
            val mapped = capsuleMagneticPosition(raw, maxIndex = 3)
            assertTrue(mapped > previous, "Expected monotonic increase at raw=$raw")
            previous = mapped
        }
        // Pulls gently toward slot center (0.2 -> < 0.2) and crosses midpoints smoothly (0.5 -> 0.5).
        assertTrue(capsuleMagneticPosition(0.2f, maxIndex = 3) < 0.2f)
        assertEquals(0.5f, capsuleMagneticPosition(0.5f, maxIndex = 3), 0.0001f)
        assertTrue(capsuleMagneticPosition(0.8f, maxIndex = 3) > 0.8f)

        // Progressive rubber-band resistance beyond either edge.
        val leftPull = capsuleMagneticPosition(-1f, maxIndex = 3)
        val rightPull = capsuleMagneticPosition(4f, maxIndex = 3)
        assertTrue(leftPull < 0f && leftPull > -0.25f)
        assertTrue(rightPull > 3f && rightPull < 3.25f)
        assertTrue(capsuleOverscroll(-1f, maxIndex = 3) < 0f)
        assertEquals(0f, capsuleOverscroll(1.5f, maxIndex = 3))
        assertTrue(capsuleOverscroll(4f, maxIndex = 3) > 0f)
    }

    @Test fun nonDraggingStateIgnoresResidualOverscrollAndRtlDragSettlesCleanly() = checkMotion(direction = LayoutDirection.Rtl) { frame ->
        val initial = frame(0, CapsuleDragState())
        // Residual overscroll on a non-dragging state must not deform the resting pill.
        assertEquals(initial, frame(0, CapsuleDragState(dragging = false, overscroll = 0.8f)))
        // Dragging to slot 2 in RTL and releasing settles back to exact resting width at slot 2.
        repeat(8) {
            frame(0, CapsuleDragState(dragging = true, position = capsuleMagneticPosition(2f, maxIndex = 3)))
        }
        val release = CapsuleDragState(dragging = false, position = 2f, overscroll = 0f, releaseId = 1, releaseVelocity = 6f)
        repeat(60) { frame(2, release) }
        assertEquals(initial.shift(-112), frame(2, release))
    }

    @Test fun tabEdgeFadesFollowScrollAndBothOverscrollEdges() {
        assertEquals(0f to 0f, capsuleTabEdgeFades(0, 0, 0f, false, false, 16f))
        assertEquals(0f to 1f, capsuleTabEdgeFades(0, 1, 0f, false, false, 16f))
        assertEquals(4f to 0f, capsuleTabEdgeFades(4, 4, 0f, false, false, 16f))
        assertEquals(16f to 16f, capsuleTabEdgeFades(20, 40, 0f, false, false, 16f))

        val leftDrag = capsuleTabEdgeFades(0, 0, -0.16f, dragging = true, rtl = false, fadePx = 16f)
        assertEquals(8f, leftDrag.first, 0.01f)
        assertEquals(0f, leftDrag.second)
        val rightDrag = capsuleTabEdgeFades(0, 0, 0.16f, dragging = true, rtl = false, fadePx = 16f)
        assertEquals(0f, rightDrag.first)
        assertEquals(8f, rightDrag.second, 0.01f)
        assertEquals(0f to 0f, capsuleTabEdgeFades(0, 0, 0.3f, dragging = false, rtl = false, fadePx = 16f))

        val rtlScroll = capsuleTabEdgeFades(0, 40, 0f, dragging = false, rtl = true, fadePx = 16f)
        assertEquals(16f, rtlScroll.first)
        assertEquals(0f, rtlScroll.second)
        val rtlDrag = capsuleTabEdgeFades(0, 0, -0.16f, dragging = true, rtl = true, fadePx = 16f)
        assertEquals(0f, rtlDrag.first)
        assertEquals(8f, rtlDrag.second, 0.01f)
    }

    @Test fun liftedPillOverflowStartsTheFadeBeforeAnyOverscroll() {
        val (start, end) = capsuleLiftedEdgeOverflow(
            position = 0f, overscroll = 0f, dragging = true,
            stridePx = 56, slotPx = 52, insetPx = 2f, scrollValue = 0, viewportWidthPx = 220,
        )
        assertTrue(start > 0f, "The lifted edge pill must overflow before overscroll begins.")
        assertEquals(0f, end)
        val fade = capsuleTabEdgeFades(0, 0, 0f, dragging = true, rtl = false, fadePx = 16f,
            dragOverflowStartPx = start, dragOverflowEndPx = end, overflowFadeRangePx = 2f)
        assertTrue(fade.first in 1f..8f, "Lift overflow should already produce a visible fade: ${fade.first}")
        assertEquals(0f, fade.second)

        val (middleStart, middleEnd) = capsuleLiftedEdgeOverflow(
            position = 1f, overscroll = 0f, dragging = true,
            stridePx = 56, slotPx = 52, insetPx = 2f, scrollValue = 0, viewportWidthPx = 220,
        )
        assertEquals(0f to 0f, capsuleTabEdgeFades(0, 0, 0f, dragging = true, rtl = false, fadePx = 16f,
            dragOverflowStartPx = middleStart, dragOverflowEndPx = middleEnd, overflowFadeRangePx = 2f))

        val (lastStart, lastEnd) = capsuleLiftedEdgeOverflow(
            position = 3f, overscroll = 0f, dragging = true,
            stridePx = 56, slotPx = 52, insetPx = 2f, scrollValue = 0, viewportWidthPx = 220,
        )
        assertEquals(0f, lastStart)
        assertTrue(lastEnd > 0f)
        val rtl = capsuleTabEdgeFades(0, 0, 0f, dragging = true, rtl = true, fadePx = 16f,
            dragOverflowStartPx = start, dragOverflowEndPx = 0f, overflowFadeRangePx = 2f)
        assertTrue(rtl.second > 0f && rtl.first == 0f, "RTL puts the outer fade on the right.")
        assertEquals(0f to 0f, capsuleLiftedEdgeOverflow(
            position = 0f, overscroll = 0f, dragging = false,
            stridePx = 56, slotPx = 52, insetPx = 2f, scrollValue = 0, viewportWidthPx = 220,
        ))
    }

    private fun IntRange.shift(dx: Int) = (first + dx)..(last + dx)

    private fun checkMotion(
        direction: LayoutDirection = LayoutDirection.Ltr,
        durationScale: Float = 1f,
        check: ((Int, CapsuleDragState) -> IntRange) -> Unit,
    ) = runTest {
        var index by mutableIntStateOf(0)
        var drag by mutableStateOf(CapsuleDragState())
        val scale = object : MotionDurationScale { override val scaleFactor = durationScale }
        // Four 52px slots with 4px gaps. Sample the fill through its center, excluding its shadow.
        val scene = ImageComposeScene(220, 52, coroutineContext = backgroundScope.coroutineContext + scale) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize()) { CapsuleIndicator(index, 52.dp, 56, drag) }
                }
            }
        }
        try {
            check { target, nextDrag ->
                index = target
                drag = nextDrag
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
