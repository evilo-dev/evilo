package crow.evilo.app

import crow.evilo.feature.reader.readerLookaheadIndices
import crow.evilo.feature.reader.ImageSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImagePlanContractsTest {
    @Test fun readerLookaheadIsOffOrBoundedAndNeverWraps() {
        assertEquals(emptyList(), readerLookaheadIndices(500, 0, 0))
        assertEquals(listOf(11, 12), readerLookaheadIndices(500, 10, 2))
        assertEquals(listOf(11, 12, 13, 14), readerLookaheadIndices(500, 10, 4))
        assertEquals(listOf(499), readerLookaheadIndices(500, 498, 4))
        assertEquals(emptyList(), readerLookaheadIndices(500, Int.MAX_VALUE, 4))
        assertEquals(emptyList(), readerLookaheadIndices(500, 0, 100))
    }
    @Test fun prefetchSkipsVisiblePagesAndRejectsStaleViewportBounds() {
        assertEquals(listOf(14, 15), readerLookaheadIndices(5000, 10, 2, 13))
        assertEquals(listOf(12, 13), readerLookaheadIndices(5000, 10, 2, 11))
        assertEquals(emptyList(), readerLookaheadIndices(5000, 10, 2, 9))
        assertEquals(emptyList(), readerLookaheadIndices(5000, 10, 2, 5000))
        assertEquals(emptyList(), readerLookaheadIndices(5000, 4998, 4, 4999))
        assertEquals(listOf(Int.MAX_VALUE - 1), readerLookaheadIndices(Int.MAX_VALUE, Int.MAX_VALUE - 2, 4))
        assertEquals(emptyList(), readerLookaheadIndices(5000, -1, 4, 10))
        assertEquals(listOf(4998, 4999), readerLookaheadIndices(5000, 4997, 4))
        assertEquals(emptyList(), readerLookaheadIndices(Int.MAX_VALUE, Int.MAX_VALUE - 1, 4))
    }

    @Test fun conservativeImageSettingsRetainBoundedCacheOptions() {
        assertEquals(0, ImageSettings().readerPrefetchPages)
        assertEquals(32, ImageSettings().memoryCacheMiB)
        assertTrue(ImageSettings(memoryCacheMiB = 16).isValid())
        assertTrue(ImageSettings(memoryCacheMiB = 64).isValid())
        assertFalse(ImageSettings(memoryCacheMiB = 1024).isValid())
        assertFalse(ImageSettings(readerPrefetchPages = 10).isValid())
    }
    @Test fun wallpaperRequiresItsOwnCapability() {
        assertFalse(ImageExportCapabilities(true, true).supports(ImageExportAction.WALLPAPER))
        val limited = ImageExportCapabilities(save = false, share = false, wallpaper = true)
        assertTrue(limited.supports(ImageExportAction.WALLPAPER))
        assertFalse(limited.supports(ImageExportAction.SAVE))
        assertFalse(limited.supports(ImageExportAction.SHARE))
    }
    @Test fun exportFilenamesNeverContainSourceUrlsOrUnsafePaths() {
        assertEquals("evilo-cover.png", coverExportFilename("image/png"))
        assertEquals("evilo-cover.webp", coverExportFilename("image/webp"))
        assertEquals("evilo-cover.jpg", coverExportFilename("../source?private"))
        assertEquals("evilo-page-2.png", imageExportFilename(2, "image/png"))
        assertEquals("evilo-page-1.jpg", imageExportFilename(-1, "image/jpeg"))
        assertEquals("evilo-page-1000000.webp", imageExportFilename(Int.MAX_VALUE, "image/webp"))
        assertEquals("evilo-page-5.jpg", imageExportFilename(5, "../../token?secret"))
    }
}
