package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class SettingsSearchSceneTest {
    @Test
    fun emptyStateRendersDistinctMessagePerQuery() = runTest {
        var query by mutableStateOf("nonexistent-setting")

        val scene = ImageComposeScene(480, 360, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SettingsSearchEmptyState(
                        query = query,
                        enabled = true,
                        onClear = { query = "" },
                    )
                }
            }
        }
        try {
            val firstSignature = settleSignature(scene)
            query = "another-missing-term"
            val secondSignature = settleSignature(scene)
            assertNotEquals(firstSignature, secondSignature)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.settleSignature(scene: ImageComposeScene): Long {
        var image = scene.render(testScheduler.currentTime * 1_000_000L)
        repeat(4) {
            advanceTimeBy(40)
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
