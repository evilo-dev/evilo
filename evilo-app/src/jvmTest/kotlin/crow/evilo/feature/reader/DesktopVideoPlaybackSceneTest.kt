package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Opt in with a local, silent, non-black test video longer than five seconds and an installed libVLC. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopVideoPlaybackSceneTest {
    @Test
    fun nativeVideoProducesFramesAndRespondsToPauseAndSeek() = runBlocking {
        val path = System.getenv("EVILO_TEST_VIDEO_FILE")
        assumeTrue("Local video is not configured", path != null)
        val file = File(checkNotNull(path))
        require(file.isFile)
        val controller = AnimeVideoController()
        var supported = false
        val scene = ImageComposeScene(320, 180, coroutineContext = coroutineContext) {
            EviloTheme {
                supported = PlatformInlineVideoSurface(file.toPath().toUri().toASCIIString(), emptyMap(), "Test clip", controller,
                    Modifier.fillMaxSize())
            }
        }
        suspend fun until(check: () -> Boolean) = withTimeout(15_000) {
            do {
                scene.render(System.nanoTime()).close()
                assertTrue(supported, "The configured desktop runtime must load libVLC")
                assertNull(controller.errorMessage)
                delay(32)
            } while (!check())
        }
        try {
            until { controller.isPlaying && controller.durationMs > 5_000 && controller.positionMs > 0 }
            val colored = scene.render(System.nanoTime()).use { frame ->
                val pixels = frame.toComposeImageBitmap().toPixelMap()
                (0 until pixels.width step 8).any { x ->
                    val pixel = pixels[x, pixels.height / 2]
                    maxOf(pixel.red, pixel.green, pixel.blue) - minOf(pixel.red, pixel.green, pixel.blue) > .2f
                }
            }
            assertTrue(colored, "At least one decoded color bar must be visible")
            controller.pause()
            until { !controller.isPlaying }
            controller.seekTo(3_000)
            controller.play()
            until { controller.isPlaying && controller.positionMs > 3_100 }
        } finally { scene.close() }
        assertNull(controller.onSeekTo)
        assertNull(controller.onPlay)
    }
}
