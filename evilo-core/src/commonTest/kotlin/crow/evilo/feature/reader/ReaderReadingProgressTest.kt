@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.feature.reader

import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderReadingProgressTest {
    private fun work(source: String = "source", media: String = "work") = ReaderWorkKey(source, "plugin", media)
    private fun progress(index: Int) = ReaderReadingProgress(work(media = "work$index"), "chapter", index,
        updatedAtEpochMillis = index.toLong())

    @Test
    fun retentionIsBoundedAndKeepsOneLatestPositionPerQualifiedWork() {
        val retained = ReaderProgressLimits.normalized(List(150, ::progress))
        assertEquals(100, retained.size)
        assertEquals(149L, retained.first().updatedAtEpochMillis)
        val updated = progress(149).copy(chapterId = "other-chapter", updatedAtEpochMillis = 1000)
        assertEquals(updated, ReaderProgressLimits.save(retained, updated).first())
        val otherSource = updated.copy(work = work("another-source", "work149"))
        assertEquals(2, ReaderProgressLimits.save(listOf(updated), otherSource).size)
    }

    @Test
    fun urlAndQueryIdentifiersAreRejectedAndChangedChapterRecoveryIsExplicit() {
        assertFalse(ReaderWorkKey("source", "plugin", "https://host/work?token=secret").isValid())
        assertFailsWith<IllegalArgumentException> {
            ReaderProgressLimits.save(emptyList(), ReaderReadingProgress(work(), "chapter?token=secret"))
        }
        val saved = ReaderReadingProgress(work(), "chapter-2", imageIndex = 10, offset = 42)
        assertEquals(1, readerResumeChapter(listOf("chapter-1", "chapter-2"), saved))
        assertNull(readerResumeChapter(listOf("chapter-1"), saved))
        assertEquals(saved, ProtoBuf.decodeFromByteArray(ReaderReadingProgress.serializer(),
            ProtoBuf.encodeToByteArray(ReaderReadingProgress.serializer(), saved)))
    }

    @Test
    fun textAnchorClampsChangedTextWithoutSplittingUnicodePair() {
        val text = "a😀b"
        assertEquals(1, readerTextAnchor(text, 2))
        assertEquals(3, readerTextAnchor(text, 3))
        assertEquals(text.length, readerTextAnchor(text, 1000))
        assertEquals(0, readerTextAnchor(text, -1))
    }

    @Test
    fun guideIsVersionedAndCompletionIsSeparateFromProgress() {
        assertTrue(ReaderGuideState().needsGuide())
        assertFalse(ReaderGuideState(READER_GUIDE_VERSION).needsGuide())
        assertTrue(ReaderGuideState(READER_GUIDE_VERSION).needsGuide(READER_GUIDE_VERSION + 1))
    }

    @Test
    fun hugeChapterUsesDirectIndexingAndKeepsMixedContentOffsets() {
        val groups = ReaderDisplayGroups(2, Int.MAX_VALUE - 2, ReaderSpread.FIRST_PAGE_ALONE, true)
        assertEquals(listOf(0), groups[0])
        assertEquals(listOf(2), groups[2])
        assertEquals(listOf(3, 4), groups[3])
        assertEquals(groups.lastIndex, groups.displayIndex(Int.MAX_VALUE - 1))
        assertEquals(listOf(Int.MAX_VALUE - 2, Int.MAX_VALUE - 1), groups.last())
        assertEquals(0, groups.displayIndex(Int.MAX_VALUE))
        assertFailsWith<IndexOutOfBoundsException> { groups[groups.size] }
        assertFailsWith<IllegalArgumentException> { ReaderDisplayGroups(2, Int.MAX_VALUE, ReaderSpread.DOUBLE, true) }
    }

    @Test
    fun everySpreadHasAnInverseForOddEvenAndEmptyChapters() {
        for (images in 0..9) for (prefix in 0..3) for (wide in listOf(false, true)) for (spread in ReaderSpread.entries) {
            val groups = ReaderDisplayGroups(prefix, images, spread, wide)
            assertEquals((0 until prefix + images).toList(), groups.flatten())
            assertEquals(groups.any { it.size == 2 }, groups.hasPairs)
            groups.forEachIndexed { i, units -> units.forEach { assertEquals(i, groups.displayIndex(it)) } }
        }
    }

    @Test
    fun spreadsKeepSourceIndicesWithFirstAloneAndOddLastPage() {
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)),
            readerImageSpreads(6, ReaderSpread.FIRST_PAGE_ALONE, true))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)),
            readerImageSpreads(5, ReaderSpread.DOUBLE, true))
        assertEquals(List(5) { listOf(it) }, readerImageSpreads(5, ReaderSpread.DOUBLE, false))
        assertTrue(readerImageSpreads(0, ReaderSpread.FIRST_PAGE_ALONE, true).isEmpty())
    }

    @Test
    fun workOverrideChangesOnlyModeAndFitWithCompatibleNewGlobalDefaults() {
        val global = ReaderSettings(textSizeSp = 22, spread = ReaderSpread.FIRST_PAGE_ALONE, pageGapDp = 8)
        val effective = ReaderWorkOverride(work(), ReaderLayout.PAGED, ReaderDirection.RIGHT_TO_LEFT,
            ReaderFit.PAGE).applyTo(global)
        assertEquals(ReaderLayout.PAGED, effective.layout)
        assertEquals(ReaderDirection.RIGHT_TO_LEFT, effective.direction)
        assertEquals(ReaderFit.PAGE, effective.fit)
        assertEquals(22, effective.textSizeSp)
        assertEquals(8, effective.pageGapDp)
        assertEquals(ReaderSpread.FIRST_PAGE_ALONE, effective.spread)
        val historical = byteArrayOf(8, 1) // Field1 PAGED; all appended fields decode their defaults.
        val decoded = ProtoBuf.decodeFromByteArray(ReaderSettings.serializer(), historical)
        assertEquals(ReaderLayout.PAGED, decoded.layout)
        assertEquals(ReaderSpread.SINGLE, decoded.spread)
        assertEquals(ReaderCrop.NONE, decoded.crop)
        assertNull(decoded.brightnessPercent)
        assertEquals(100, ReaderSettings(brightnessPercent = 200, pageGapDp = 200).normalized().brightnessPercent)
        assertEquals(32, ReaderSettings(pageGapDp = 200).normalized().pageGapDp)
    }
}
