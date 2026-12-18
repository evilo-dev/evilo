package crow.evilo.feature.reader

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelPageLayoutTest {
    /** Deterministic stand-in for measured line geometry; UI supplies Compose TextMeasurer. */
    private fun lines(text: String, width: Int = 10, lineHeight: Int = 20): List<NovelMeasuredLine> =
        (1..((text.length + width - 1) / width)).map { line ->
            NovelMeasuredLine(minOf(line * width, text.length), (line * lineHeight).toFloat())
        }

    @Test
    fun actualViewportHeightAndWidthDetermineLineBoundaryPages() = runTest {
        val text = "x".repeat(105)
        val first = paginateNovelText(text, 60, 0) { lines(it) }
        val shorter = paginateNovelText(text, 40, 0) { lines(it) }
        val narrower = paginateNovelText(text, 60, 0) { lines(it, width = 5) }
        assertEquals(listOf(30, 60, 90, 105), first.pages.map { it.endExclusive })
        assertTrue(shorter.pages.size > first.pages.size)
        assertTrue(narrower.pages.size > first.pages.size)
        assertTrue(first.pages.all { page -> page.fragments.all { it.topPx + it.heightPx <= 60 } })
    }

    @Test
    fun repaginationFindsTheSameLogicalCharacterRatherThanTheOldPageNumber() = runTest {
        val text = "x".repeat(180)
        val wide = paginateNovelText(text, 60, 0) { lines(it) }
        val narrow = paginateNovelText(text, 60, 0) { lines(it, width = 5) }
        val anchor = 74
        assertEquals(2, wide.pageFor(anchor))
        assertEquals(4, narrow.pageFor(anchor))
        assertTrue(narrow.pages[narrow.pageFor(anchor)].let { anchor in it.start until it.endExclusive })
        assertEquals(0, narrow.pageFor(0))
        assertEquals(narrow.pages.lastIndex, narrow.pageFor(text.length))
    }

    @Test
    fun restoreUnicodeAnchorAcrossWindowBoundaryAndFontChanges() = runTest {
        val text = "文".repeat(8191) + "📖章节\r\n\n" + "后".repeat(100)
        val anchor = readerTextAnchor(text, 8192)
        assertEquals(8191, anchor)
        for (width in listOf(16, 31)) {
            val layout = paginateNovelText(text, 240, 10) { lines(it, width, lineHeight = width) }
            assertFalse(layout.error)
            val page = layout.pages[layout.pageFor(anchor)]
            assertTrue(anchor in page.start until page.endExclusive)
            assertTrue(layout.pages.all { readerTextAnchor(text, it.endExclusive) == it.endExclusive })
            assertEquals(layout.pages.lastIndex, layout.pageFor(text.length + 100))
        }
    }

    @Test
    fun blankParagraphsCrLfAndLongParagraphsPreserveEverySourceCharacter() = runTest {
        val text = "\n\r\nfirst paragraph\n\n" + "x".repeat(30_000) + "\nlast\n"
        val layout = paginateNovelText(text, 200, 12) { lines(it) }
        assertFalse(layout.error)
        val fragments = layout.pages.flatMap { it.fragments }
        assertEquals(text, fragments.joinToString("") { text.substring(it.start, it.endExclusive) })
        assertTrue(fragments.zipWithNext().all { (a, b) -> a.endExclusive == b.start })
        assertTrue(layout.pages.all { page -> page.fragments.all { it.topPx + it.heightPx <= 200 } })
    }

    @Test
    fun paragraphSpacingChangesPagesAndImpossibleViewportFailsExplicitly() = runTest {
        val text = "first\nsecond\nthird"
        val noGap = paginateNovelText(text, 60, 0) { lines(it) }
        val withGap = paginateNovelText(text, 60, 12) { lines(it) }
        assertEquals(1, noGap.pages.size)
        assertTrue(withGap.pages.size > noGap.pages.size)
        assertTrue(paginateNovelText(text, 5, 0) { lines(it) }.error)
        assertTrue(paginateNovelText("x".repeat(MAX_NOVEL_CHARACTERS + 1), 60, 0) { lines(it) }.error)
        assertTrue(paginateNovelText("", 60, 0) { lines(it) }.pages.isEmpty())
    }
}
