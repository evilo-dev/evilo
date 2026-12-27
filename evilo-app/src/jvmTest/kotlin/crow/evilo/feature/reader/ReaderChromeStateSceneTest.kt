package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderChromeStateSceneTest {
    @Test
    fun readerChromeStartsHiddenPerChapter() = runTest {
        var firstChrome: Boolean? = null
        var secondChrome: Boolean? = null
        val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize())
                    val first = rememberReaderChrome("ch-1")
                    firstChrome = first.value
                    val second = rememberReaderChrome("ch-2")
                    secondChrome = second.value
                }
            }
        }
        try {
            frame(scene)
            assertEquals(false, firstChrome, "Each chapter should start in full-screen immersive mode.")
            assertEquals(false, secondChrome, "A new chapter must start with hidden controls again.")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        advanceTimeBy(16)
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
    }
}
