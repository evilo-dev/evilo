package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelChapterSearchTest {
    @Test
    fun blankQueriesNeverMatch() {
        listOf("", "   ", "\n\t").forEach { query ->
            val result = searchNovelChapter("The theatre and THEATRE", query)
            assertTrue(result.matches.isEmpty())
            assertFalse(result.truncated)
            assertFalse(result.active)
        }
    }

    @Test
    fun matchesIgnoreCaseAndUseUtf16Offsets() {
        // The leading emoji occupies two UTF-16 code units before the first match.
        val text = "😀 The Theatre opened; the THEATRE closed."
        val result = searchNovelChapter(text, "theatre")
        assertEquals(2, result.matches.size)
        assertEquals(7, result.matches[0].start)
        assertEquals(14, result.matches[0].endExclusive)
        assertEquals("Theatre", text.substring(result.matches[0].start, result.matches[0].endExclusive))
        assertEquals("THEATRE", text.substring(result.matches[1].start, result.matches[1].endExclusive))
        assertFalse(result.truncated)
    }

    @Test
    fun matchesDoNotOverlap() {
        val result = searchNovelChapter("aaaa", "aa")
        assertEquals(listOf(0 to 2, 2 to 4), result.matches.map { it.start to it.endExclusive })
    }

    @Test
    fun navigationWrapsAroundBothDirections() {
        val result = searchNovelChapter("x x x", "x")
        assertEquals(
            listOf(1, 2, 0, 2, 2),
            listOf(
                result.wrappedIndex(0, 1),
                result.wrappedIndex(1, 1),
                result.wrappedIndex(2, 1),
                result.wrappedIndex(0, -1),
                result.wrappedIndex(1, -2),
            ),
        )
        val single = searchNovelChapter("one", "one")
        assertEquals(0, single.wrappedIndex(0, 1))
        assertEquals(0, single.wrappedIndex(0, -1))
        assertEquals(0, NovelChapterSearchResult.Empty.wrappedIndex(0, 1))
    }

    @Test
    fun matchLimitMarksResultTruncated() {
        val result = searchNovelChapter("aaaaaa", "a", maxMatches = 2)
        assertEquals(2, result.matches.size)
        assertTrue(result.truncated)
    }

    @Test
    fun scanLimitStopsAndMarksResultTruncated() {
        val text = "alpha beta gamma delta"
        val complete = searchNovelChapter(text, "beta", maxScanCharacters = text.length)
        assertEquals(1, complete.matches.size)
        assertFalse(complete.truncated)

        val bounded = searchNovelChapter(text, "gamma", maxScanCharacters = 8)
        assertTrue(bounded.matches.isEmpty())
        assertTrue(bounded.truncated)

        val crossing = searchNovelChapter("abcdef", "cdef", maxScanCharacters = 5)
        assertTrue(crossing.matches.isEmpty())
        assertTrue(crossing.truncated)
    }

    @Test
    fun matchOverlapUsesHalfOpenRanges() {
        val match = NovelChapterSearchMatch(10, 14)
        assertTrue(match.overlaps(9, 11))
        assertTrue(match.overlaps(13, 16))
        assertFalse(match.overlaps(14, 18))
        assertFalse(match.overlaps(5, 10))
    }
}
