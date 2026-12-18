package crow.evilo.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.Page
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderImageLayoutTest {
    @Test fun restoreEverySourceImageAcrossLongChapterSpreadChanges() {
        val state = imageState(2000)
        for (spread in ReaderSpread.entries) {
            val groups = readerDisplayGroups(state, ReaderSettings(layout = ReaderLayout.PAGED,
                spread = spread), wideViewport = true)
            repeat(2000) { image ->
                val unit = requireNotNull(readerSourceImageUnit(state, image))
                assertTrue(unit in groups[readerDisplayIndex(groups, unit)])
            }
            assertEquals(0, readerDisplayIndex(groups, 2000))
            assertEquals(0, readerDisplayIndex(groups, -1))
        }
    }

    @Test fun sourceImageIdentitySurvivesSpreadsAndSeek() {
        val state = imageState(5)
        val groups = readerDisplayGroups(state, ReaderSettings(layout = ReaderLayout.PAGED,
            spread = ReaderSpread.FIRST_PAGE_ALONE), wideViewport = true)
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4)), groups)
        assertEquals(1, readerDisplayIndex(groups, 2))
        assertEquals((0..4).toList(), groups.flatten())
    }

    @Test fun continuousAndNarrowReadersDoNotPairSourcePages() {
        val state = imageState(3)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), readerDisplayGroups(state,
            ReaderSettings(layout = ReaderLayout.CONTINUOUS, spread = ReaderSpread.DOUBLE), true))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), readerDisplayGroups(state,
            ReaderSettings(layout = ReaderLayout.PAGED, spread = ReaderSpread.DOUBLE), false))
    }

    @Test fun textAndImagesKeepTheirOriginalUnitOffsets() {
        val state = imageState(3).copy(readerTextBlocks = listOf(ReaderTextBlock(0, 1)))
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3)), readerDisplayGroups(state,
            ReaderSettings(layout = ReaderLayout.PAGED, spread = ReaderSpread.DOUBLE), true))
    }

    @Test fun restoreMapsAStoredSourceImageRatherThanAViewportIndex() {
        val state = imageState(3).copy(readerTextBlocks = listOf(ReaderTextBlock(0, 2)))
        val unit = readerSourceImageUnit(state, 2)
        assertEquals(3, unit)
        assertEquals(ReaderUnitPosition(ReaderUnitKind.IMAGE, 2), readerUnitPosition(state, requireNotNull(unit)))
        assertNull(readerSourceImageUnit(state, 3))
    }

    @Test fun onlyItemsWithAreaInsideTheViewportAreVisible() {
        assertTrue(readerIntersectsViewport(-30, 31, 0, 100))
        assertTrue(readerIntersectsViewport(99, 10, 0, 100))
        assertFalse(readerIntersectsViewport(-30, 30, 0, 100))
        assertFalse(readerIntersectsViewport(100, 10, 0, 100))
        assertFalse(readerIntersectsViewport(50, 0, 0, 100))
    }

    @Test fun zoomClampsScaleAndPanAndResetReturnsToOrigin() {
        val size = IntSize(400, 600)
        val zoomed = ReaderZoomState().transformed(8f, Offset(1000f, -2000f), Offset(200f, 300f), size)
        assertEquals(4f, zoomed.scale)
        assertEquals(Offset(600f, -900f), zoomed.offset)
        assertEquals(ReaderZoomState(), zoomed.transformed(0.01f, Offset.Zero, Offset(200f, 300f), size))
    }

    @Test fun simultaneousPanAndZoomUsesPreviousPointerCentroid() {
        val result = ReaderZoomState().transformed(2f, Offset(10f, 0f), Offset(100f, 300f), IntSize(400, 600))
        assertEquals(Offset(110f, 0f), result.offset)
    }

    @Test fun pointerReleaseWithoutCentroidDoesNotCorruptZoom() {
        val state = ReaderZoomState(2f, Offset(10f, 20f))
        assertEquals(state, state.transformed(1f, Offset.Zero, Offset.Unspecified, IntSize(400, 600)))
        assertEquals(state, state.transformed(Float.NaN, Offset.Zero, Offset.Zero, IntSize(400, 600)))
    }

    @Test fun focalZoomKeepsTheTappedPointInTheSameScreenPosition() {
        val result = ReaderZoomState().transformed(2f, Offset.Zero, Offset(150f, 250f), IntSize(400, 600))
        assertEquals(Offset(50f, 50f), result.offset)
    }

    @Test fun workIdentityIncludesSourceAndMediaKindWithoutRequestUrls() {
        val manga = imageState(1).copy(selectedItem = MediaItem(MediaId("provider", MediaKind.MANGA, "same"), "Manga", "https://provider.invalid/work"))
        val novel = manga.copy(selectedItem = MediaItem(MediaId("provider", MediaKind.NOVEL, "same"), "Novel", "https://provider.invalid/work"))
        assertTrue(readerWorkKey("source-a:provider", manga).isValid())
        assertFalse(readerWorkKey("source-a:provider", manga) == readerWorkKey("source-a:provider", novel))
        assertFalse(readerWorkKey("source-a:provider", manga) == readerWorkKey("source-b:provider", manga))
    }

    private fun imageState(count: Int) = MediaBrowserState(MediaKind.MANGA,
        content = MediaContent(images = List(count) { Page(it, "https://images.invalid/$it.png") }))
}
