package crow.evilo.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class ImageCacheFractionTest {
    @Test
    fun imageCacheUsageFractionClampsAndComputesBinaryRatio() {
        assertEquals(0f, imageCacheUsageFraction(-100L, 32))
        assertEquals(0f, imageCacheUsageFraction(0L, 32))
        assertEquals(0f, imageCacheUsageFraction(1024L, 0))
        assertEquals(0.5f, imageCacheUsageFraction(16L * 1_048_576L, 32), 0.0001f)
        assertEquals(1f, imageCacheUsageFraction(32L * 1_048_576L, 32), 0.0001f)
        assertEquals(1f, imageCacheUsageFraction(64L * 1_048_576L, 32), 0.0001f)
    }

    @Test
    fun imageCacheSizeLabelFormatsBinaryUnits() {
        assertEquals("0 KiB", imageCacheSizeLabel(-1L))
        assertEquals("0 KiB", imageCacheSizeLabel(0L))
        assertEquals("1 KiB", imageCacheSizeLabel(1L))
        assertEquals("512 KiB", imageCacheSizeLabel(512L * 1024L))
        assertEquals("1.0 MiB", imageCacheSizeLabel(1_048_576L))
        assertEquals("16.5 MiB", imageCacheSizeLabel(16L * 1_048_576L + 512L * 1024L))
    }
}
