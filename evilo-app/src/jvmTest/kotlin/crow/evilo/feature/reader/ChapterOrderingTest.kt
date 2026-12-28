package crow.evilo.feature.reader

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ChapterOrderingTest {
    private val itemId = MediaId("demo.plugin", MediaKind.MANGA, "manga-1")

    @Test
    fun orderDetailChaptersPreservesTrueOrdinalAndSourceIndexWhenReversed() {
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "Chapter 1", "https://example.invalid/1"),
            MediaChapter(itemId, "ch-2", "Chapter 2", "https://example.invalid/2"),
            MediaChapter(itemId, "ch-3", "Chapter 3", "https://example.invalid/3"),
            MediaChapter(itemId, "ch-4", "Chapter 4", "https://example.invalid/4"),
        )
        val entries = chapterGroups(chapters).entries

        val ascending = orderDetailChapters(entries, reversed = false)
        assertEquals(listOf(0, 1, 2, 3), ascending.map { it.entry.sourceIndex })
        assertEquals(listOf(1, 2, 3, 4), ascending.map { it.ordinal })

        val descending = orderDetailChapters(entries, reversed = true)
        assertEquals(listOf(3, 2, 1, 0), descending.map { it.entry.sourceIndex })
        assertEquals(listOf(4, 3, 2, 1), descending.map { it.ordinal })
        assertEquals("ch-4", descending.first().entry.chapter.id)
        assertEquals("ch-1", descending.last().entry.chapter.id)
    }

    @Test
    fun orderDetailChaptersHandlesGroupedSubsetAndEmptyList() {
        assertEquals(emptyList(), orderDetailChapters(emptyList(), reversed = true))

        val subset = listOf(
            ChapterEntry(sourceIndex = 10, chapter = MediaChapter(itemId, "sp-1", "Extra 1", "https://example.invalid/10"), groupId = null, displayTitle = "Extra 1"),
            ChapterEntry(sourceIndex = 11, chapter = MediaChapter(itemId, "sp-2", "Extra 2", "https://example.invalid/11"), groupId = null, displayTitle = "Extra 2"),
        )
        val reversed = orderDetailChapters(subset, reversed = true)
        assertEquals(listOf(11, 10), reversed.map { it.entry.sourceIndex })
        assertEquals(listOf(2, 1), reversed.map { it.ordinal })
    }

    @Test
    fun filterAndOrderDetailChaptersFiltersByTitleAndOrdinalWhilePreservingTrueOrdinalsAndOrder() {
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "Prologue", "https://example.invalid/1"),
            MediaChapter(itemId, "ch-2", "Forest Trial", "https://example.invalid/2"),
            MediaChapter(itemId, "ch-3", "Final Forest", "https://example.invalid/3"),
            MediaChapter(itemId, "ch-4", "Epilogue", "https://example.invalid/4"),
        )
        val entries = chapterGroups(chapters).entries

        val byTitleReversed = filterAndOrderDetailChapters(entries, "  forest ", reversed = true)
        assertEquals(listOf("ch-3", "ch-2"), byTitleReversed.map { it.entry.chapter.id })
        assertEquals(listOf(3, 2), byTitleReversed.map { it.ordinal })
        assertEquals(listOf(2, 1), byTitleReversed.map { it.entry.sourceIndex })

        val byPaddedOrdinal = filterAndOrderDetailChapters(entries, "04", reversed = false)
        assertEquals(listOf("ch-4"), byPaddedOrdinal.map { it.entry.chapter.id })
        assertEquals(listOf(4), byPaddedOrdinal.map { it.ordinal })

        val noMatch = filterAndOrderDetailChapters(entries, "nonexistent", reversed = false)
        assertEquals(emptyList(), noMatch)
    }

    @Test
    fun filterAndOrderDetailChaptersCombinesReadStatusAndQueryWithoutRenumbering() {
        val chapters = listOf(
            MediaChapter(itemId, "ch-1", "Prologue", "https://example.invalid/1"),
            MediaChapter(itemId, "ch-2", "Forest Trial", "https://example.invalid/2"),
            MediaChapter(itemId, "ch-3", "Final Forest", "https://example.invalid/3"),
            MediaChapter(itemId, "ch-4", "Epilogue", "https://example.invalid/4"),
        )
        val entries = chapterGroups(chapters).entries
        val read = setOf("ch-2")

        val readOnly = filterAndOrderDetailChapters(entries, rawQuery = "", reversed = false,
            readFilter = ChapterReadFilter.READ, readChapterIds = read)
        assertEquals(listOf("ch-2"), readOnly.map { it.entry.chapter.id })
        assertEquals(listOf(2), readOnly.map { it.ordinal })

        val unread = filterAndOrderDetailChapters(entries, rawQuery = "", reversed = true,
            readFilter = ChapterReadFilter.UNREAD, readChapterIds = read)
        assertEquals(listOf("ch-4", "ch-3", "ch-1"), unread.map { it.entry.chapter.id })
        assertEquals(listOf(4, 3, 1), unread.map { it.ordinal })
        assertEquals(listOf(3, 2, 0), unread.map { it.entry.sourceIndex })

        val combined = filterAndOrderDetailChapters(entries, rawQuery = " forest ", reversed = false,
            readFilter = ChapterReadFilter.UNREAD, readChapterIds = read)
        assertEquals(listOf("ch-3"), combined.map { it.entry.chapter.id })
        assertEquals(listOf(3), combined.map { it.ordinal })

        val excluded = filterAndOrderDetailChapters(entries, rawQuery = "Final", reversed = false,
            readFilter = ChapterReadFilter.READ, readChapterIds = read)
        assertEquals(emptyList(), excluded)

        assertEquals(listOf("ch-1", "ch-2", "ch-3", "ch-4"),
            filterAndOrderDetailChapters(entries, rawQuery = "", reversed = false).map { it.entry.chapter.id })
    }
}
