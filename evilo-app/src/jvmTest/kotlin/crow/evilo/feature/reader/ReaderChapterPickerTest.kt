package crow.evilo.feature.reader

import crow.evilo.model.MediaChapter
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
}
