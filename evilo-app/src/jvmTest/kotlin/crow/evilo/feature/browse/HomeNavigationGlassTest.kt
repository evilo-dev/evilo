package crow.evilo.feature.browse

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.captureEviloNavigationBackdrop
import crow.evilo.ui.navigationSelectionTint
import crow.evilo.ui.rememberEviloNavigationBackdrop
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class)
class HomeNavigationGlassTest {
    @Test fun capsuleSoftensTheBoundaryBetweenCoversWithoutHidingTheirColors() = runTest {
        for (dark in listOf(false, true)) {
            val scene = ImageComposeScene(400, 128, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = dark) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val backdrop = checkNotNull(rememberEviloNavigationBackdrop())
                        Row(Modifier.fillMaxSize().captureEviloNavigationBackdrop(backdrop)) {
                            Box(Modifier.weight(1f).fillMaxHeight().background(Color.Red))
                            Box(Modifier.weight(1f).fillMaxHeight().background(Color.Blue))
                        }
                        HomeNavigationCapsule(PluginHomeState(), remember { MutableTransitionState(true) },
                            dispatch = {}, backdrop = backdrop)
                    }
                }
            }
            try {
                scene.render(0L).close()
                scene.render(16_000_000L).use { frame ->
                    val pixels = frame.toComposeImageBitmap().toPixelMap()
                    // Sample the gaps between buttons. The page itself must keep its sharp boundary.
                    assertTrue(pixels[199, 4].red - pixels[200, 4].red > 0.9f)
                    assertTrue(abs(pixels[199, 64].red - pixels[200, 64].red) < 0.08f)
                    assertTrue(pixels[86, 64].red - pixels[310, 64].red > 0.15f)
                }
            } finally { scene.close() }
        }
    }

    @Test fun selectionFallsBackToSolidColorForLowContrastArtwork() {
        val fill = Color(0xFF737373)
        assertEquals(fill, navigationSelectionTint(fill, Color.White, 0.88f))
        assertTrue(navigationSelectionTint(Color.White, Color.Black, 0.88f).alpha < 1f)
    }
}
