package crow.evilo.feature.reader

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaChapterGroup
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderChapterPickerTest {
    private val itemId = MediaId("demo.plugin", MediaKind.NOVEL, "novel-1")

    private fun sampleEntries(): List<ChapterEntry> {
        val chapters = listOf(
            MediaChapter(itemId, "c1", "Prologue: Dawn", "https://example.invalid/1", number = 1.0),
            MediaChapter(itemId, "c2", "The Long Road", "https://example.invalid/2", number = 2.0),
            MediaChapter(itemId, "c3", "Interlude 2.5", "https://example.invalid/2.5", number = 2.5),
            MediaChapter(itemId, "c4", "Final Horizon", "https://example.invalid/42", number = 42.0),
        )
        return chapterGroups(chapters).entries
    }

    @Test
    fun filterAndOrderChaptersPreservesOriginalSourceIndices() {
        val entries = sampleEntries()

        // Default order keeps original order and indices.
        val asc = filterAndOrderChapters(entries, rawQuery = "", reversed = false, useDisplayTitle = false)
        assertEquals(listOf(0, 1, 2, 3), asc.map { it.sourceIndex })

        // Reversed order reverses display sequence while preserving exact sourceIndex values.
        val desc = filterAndOrderChapters(entries, rawQuery = "", reversed = true, useDisplayTitle = false)
        assertEquals(listOf(3, 2, 1, 0), desc.map { it.sourceIndex })

        // Title search matches case-insensitively.
        val byTitle = filterAndOrderChapters(entries, rawQuery = "  horizon ", reversed = false, useDisplayTitle = false)
        assertEquals(listOf(3), byTitle.map { it.sourceIndex })

        // Chapter number search matches numeric chapter even when title lacks the number.
        val byNumber = filterAndOrderChapters(entries, rawQuery = "42", reversed = false, useDisplayTitle = false)
        assertEquals(listOf(3), byNumber.map { it.sourceIndex })

        // Fractional chapter numbers format without trailing .0 on integers and keep decimals on halves.
        val byFraction = filterAndOrderChapters(entries, rawQuery = "2.5", reversed = true, useDisplayTitle = false)
        assertEquals(listOf(2), byFraction.map { it.sourceIndex })
        assertEquals("1", chapterDisplayNumber(entries[0]))
        assertEquals("2.5", chapterDisplayNumber(entries[2]))

        // Non-matching query returns empty list cleanly.
        assertEquals(emptyList(), filterAndOrderChapters(entries, rawQuery = "nonexistent", reversed = true, useDisplayTitle = false))
    }

    @Test
    fun filterAndOrderChaptersCombinesReadStatusQueryAndOrder() {
        val entries = sampleEntries()
        val read = setOf("c2")

        assertEquals(listOf(0, 1, 2, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.ALL, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(0, 2, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(1),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.READ, readChapterIds = read).map { it.sourceIndex })

        // Reversal happens after read/query filtering and keeps original source indices.
        assertEquals(listOf(3, 2, 0),
            filterAndOrderChapters(entries, "", reversed = true, useDisplayTitle = false,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read).map { it.sourceIndex })
        assertEquals(emptyList(),
            filterAndOrderChapters(entries, "horizon", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.READ, readChapterIds = read))
        assertEquals(listOf(3),
            filterAndOrderChapters(entries, " horizon ", reversed = true, useDisplayTitle = false,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(2),
            filterAndOrderChapters(entries, "2.5", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read + "unknown-chapter").map { it.sourceIndex })

        assertEquals(listOf(0, 1, 2, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false).map { it.sourceIndex })
    }

    @Test
    fun filterAndOrderChaptersStaysWithinSelectedGroupAndPreservesSourceIndex() {
        val chapters = listOf(
            MediaChapter(itemId, "g1", "First in one", "https://example.invalid/g1", number = 1.0,
                group = MediaChapterGroup("v1", "Volume 1")),
            MediaChapter(itemId, "g2", "Second in one", "https://example.invalid/g2", number = 2.0,
                group = MediaChapterGroup("v1", "Volume 1")),
            MediaChapter(itemId, "g3", "First in two", "https://example.invalid/g3", number = 3.0,
                group = MediaChapterGroup("v2", "Volume 2")),
            MediaChapter(itemId, "g4", "Second in two", "https://example.invalid/g4", number = 4.0,
                group = MediaChapterGroup("v2", "Volume 2")),
            MediaChapter(itemId, "g5", "Third in two", "https://example.invalid/g5", number = 5.0,
                group = MediaChapterGroup("v2", "Volume 2")),
        )
        val projection = chapterGroups(chapters)
        val groupTwo = projection.entriesFor(projection.groups.last().id)
        val read = setOf("g3")

        assertEquals(listOf(3, 4),
            filterAndOrderChapters(groupTwo, "", reversed = false, useDisplayTitle = true,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(2),
            filterAndOrderChapters(groupTwo, "", reversed = false, useDisplayTitle = true,
                readFilter = ChapterReadFilter.READ, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(4, 3),
            filterAndOrderChapters(groupTwo, "", reversed = true, useDisplayTitle = true,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read).map { it.sourceIndex })
        assertEquals(listOf(2, 3, 4),
            filterAndOrderChapters(groupTwo, "", reversed = false, useDisplayTitle = true,
                readFilter = ChapterReadFilter.ALL, readChapterIds = read).map { it.sourceIndex })
    }

    @Test
    fun filterAndOrderChaptersCombinesDownloadedReadStatusQueryAndOrder() {
        val entries = sampleEntries()
        val downloaded = setOf("c1", "c4")
        val read = setOf("c2")

        assertEquals(listOf(0, 1, 2, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false).map { it.sourceIndex })
        assertEquals(listOf(0, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
        assertEquals(listOf(3, 0),
            filterAndOrderChapters(entries, "", reversed = true, useDisplayTitle = false,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
        assertEquals(listOf(0, 3),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.UNREAD, readChapterIds = read,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
        assertEquals(emptyList(),
            filterAndOrderChapters(entries, "", reversed = false, useDisplayTitle = false,
                readFilter = ChapterReadFilter.READ, readChapterIds = read,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
        assertEquals(listOf(3),
            filterAndOrderChapters(entries, " horizon ", reversed = false, useDisplayTitle = false,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
        assertEquals(emptyList(),
            filterAndOrderChapters(entries, "road", reversed = false, useDisplayTitle = false,
                onlyDownloaded = true, downloadedChapterIds = downloaded).map { it.sourceIndex })
    }
}