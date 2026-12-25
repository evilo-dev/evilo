package crow.evilo.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderImageZoomTest {
    @Test
    fun lerpReaderZoomStateInterpolatesScaleAndOffsetWithClampedFraction() {
        val start = ReaderZoomState(scale = 1f, offset = Offset.Zero)
        val target = start.transformed(zoom = 2.5f, pan = Offset.Zero, focal = Offset(300f, 400f), size = IntSize(400, 600))

        assertEquals(start, lerpReaderZoomState(start, target, 0f))
        assertEquals(start, lerpReaderZoomState(start, target, -0.5f))
        assertEquals(target, lerpReaderZoomState(start, target, 1f))
        assertEquals(target, lerpReaderZoomState(start, target, 1.5f))

        val mid = lerpReaderZoomState(start, target, 0.5f)
        assertEquals(1.75f, mid.scale, 0.001f)
        assertEquals(target.offset.x / 2f, mid.offset.x, 0.001f)
        assertEquals(target.offset.y / 2f, mid.offset.y, 0.001f)
    }

    @Test
    fun lerpReaderZoomStateReturnsOriginAtUnityScale() {
        val zoomed = ReaderZoomState(scale = 2.5f, offset = Offset(40f, -60f))
        val origin = ReaderZoomState()
        assertEquals(origin, lerpReaderZoomState(zoomed, origin, 1f))
        val backMid = lerpReaderZoomState(zoomed, origin, 0.5f)
        assertEquals(1.75f, backMid.scale, 0.001f)
        assertEquals(20f, backMid.offset.x, 0.001f)
        assertEquals(-30f, backMid.offset.y, 0.001f)
    }
}
