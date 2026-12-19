package crow.evilo.feature.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** VLC owns the input only during display(). Keep one pending frame when Swing falls behind. */
internal class DesktopVideoFrames(
    private val schedule: (() -> Unit) -> Unit,
    private val present: (ImageBitmap) -> Unit,
) {
    private val pending = AtomicReference<ImageBitmap?>()
    private var pixels = ByteArray(0)
    private var closed = false

    @Synchronized
    fun submit(source: ByteBuffer, width: Int, height: Int) {
        if (closed || width <= 0 || height <= 0 || width.toLong() * height > source.remaining() / 4) return
        val count = width * height * 4
        if (pixels.size != count) pixels = ByteArray(count)
        source.duplicate().get(pixels)
        val frame = try {
            val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            Image.makeRaster(info, pixels, width * 4).use { it.toComposeImageBitmap() }
        } catch (_: Exception) {
            return
        }
        if (pending.getAndSet(frame) == null) {
            schedule { pending.getAndSet(null)?.let(present) }
        }
    }

    @Synchronized
    fun close() {
        closed = true
        pending.set(null)
        pixels = ByteArray(0)
    }
}
