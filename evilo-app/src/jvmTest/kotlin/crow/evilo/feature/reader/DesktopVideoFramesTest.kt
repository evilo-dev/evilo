package crow.evilo.feature.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopVideoFramesTest {
    @Test fun delayedUiGetsNewestFrameAndDisplayedPixelsRemainImmutable() {
        val tasks = mutableListOf<() -> Unit>()
        val displayed = mutableListOf<ImageBitmap>()
        val frames = DesktopVideoFrames({ tasks += it }, { displayed += it })
        val source = ByteBuffer.allocateDirect(4).apply { put(3, 0xff.toByte()) }
        repeat(120) {
            source.put(2, it.toByte())
            frames.submit(source, 1, 1)
        }
        assertEquals(0, source.position())
        assertEquals(1, tasks.size)
        tasks.removeAt(0)()
        assertEquals(119f / 255f, displayed.single().toPixelMap()[0, 0].red, 0.01f)
        source.put(2, 0)
        frames.submit(source, 1, 1)
        tasks.removeAt(0)()
        assertEquals(119f / 255f, displayed.first().toPixelMap()[0, 0].red, 0.01f)
        assertEquals(0f, displayed.last().toPixelMap()[0, 0].red)
        frames.submit(source, 2, 1)
        frames.submit(source, Int.MAX_VALUE, Int.MAX_VALUE)
        assertTrue(tasks.isEmpty())
        frames.submit(source, 1, 1)
        frames.close()
        tasks.removeAt(0)()
        frames.submit(source, 1, 1)
        assertEquals(2, displayed.size)
        assertTrue(tasks.isEmpty())
    }
}
