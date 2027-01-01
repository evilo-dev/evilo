package crow.evilo.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class)
class EviloEdgeFadeTest {
    @Test
    fun verticalMaskFollowsTheClippedDistanceAndReleasesTheLastRow() = runTest {
        val scroll = ScrollState(0)
        val scene = ImageComposeScene(80, 100, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxSize().eviloVerticalEdgeFade(scroll, length = 16.dp).verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().height(200.dp).background(Color.Black))
                }
            }
        }
        fun pixels() = scene.render(0L).use { it.toComposeImageBitmap().toPixelMap() }
        try {
            val start = pixels()
            assertEquals(0f, start[40, 0].red)
            assertTrue(start[40, 99].red > .90f)
            scroll.scrollTo(4)
            val near = pixels()
            assertTrue(near[40, 0].red > .7f && near[40, 4].red < .05f)
            scroll.scrollTo(50)
            val middle = pixels()
            assertTrue(middle[40, 0].red > .9f && middle[40, 99].red > .9f)
            assertEquals(0f, middle[40, 50].red)
            scroll.scrollTo(scroll.maxValue)
            assertEquals(0f, pixels()[40, 99].red)
        } finally { scene.close() }
    }

    @Test
    fun horizontalFadeMasksOnlyRequestedEdgesAndTheirMeasuredWidths() = runTest {
        val scene = ImageComposeScene(100, 20, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxSize().eviloHorizontalEdgeFade(left = 20.dp, right = 8.dp)
                    .background(Color.Black))
            }
        }
        try {
            scene.render(0L).use { frame ->
                val pixels = frame.toComposeImageBitmap().toPixelMap()
                assertTrue(pixels[0, 10].red > 0.95f, "Left edge must fade to transparent.")
                assertTrue(pixels[10, 10].red in 0.2f..0.8f, "Left fade must pass through a gradient.")
                assertTrue(pixels[20, 10].red < 0.05f, "Content after the fade stays opaque.")
                assertTrue(pixels[50, 10].red < 0.05f)
                assertTrue(pixels[91, 10].red < 0.05f)
                assertTrue(pixels[95, 10].red in 0.2f..0.8f, "Right fade must pass through a gradient.")
                assertTrue(pixels[99, 10].red > 0.85f, "Right edge must fade to transparent.")
            }
        } finally { scene.close() }
    }

    @Test
    fun roundedFadeFollowsTheCapsuleCapInsteadOfAVerticalLine() = runTest {
        val scene = ImageComposeScene(100, 60, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxSize()
                    .eviloHorizontalEdgeFade(left = 16.dp, roundedLeft = true, roundedInset = 4.dp)
                    .background(Color.Black))
            }
        }
        try {
            scene.render(0L).use { frame ->
                val pixels = frame.toComposeImageBitmap().toPixelMap()
                // At mid-height the cap boundary lies outside the box, so the fade starts inside.
                assertTrue(pixels[0, 30].red in 0.5f..0.9f, "Mid-height fade should be partial.")
                assertTrue(pixels[12, 30].red < 0.05f, "Mid-height content after the fade is opaque.")
                // Near the top the curved cap lies inside the box; the same columns differ.
                assertTrue(pixels[0, 5].red > 0.95f, "Outside the curved cap must be transparent.")
                assertTrue(pixels[5, 5].red > 0.95f)
                assertTrue(pixels[12, 5].red > 0.6f, "Curved fade must still be partial near the top.")
                assertTrue(pixels[30, 5].red < 0.05f, "Inside the curved cap stays opaque.")
            }
        } finally { scene.close() }
    }

    @Test
    fun zeroWidthFadesLeaveContentUnchanged() = runTest {
        val scene = ImageComposeScene(40, 20, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxSize().eviloHorizontalEdgeFade().background(Color.Black))
            }
        }
        try {
            scene.render(0L).use { frame ->
                val pixels = frame.toComposeImageBitmap().toPixelMap()
                assertEquals(0f, pixels[0, 10].red)
                assertEquals(0f, pixels[20, 10].red)
                assertEquals(0f, pixels[39, 10].red)
            }
        } finally { scene.close() }
    }
}
