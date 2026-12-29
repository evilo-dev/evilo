package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChapterReadFilterTest {
    @Test
    fun matchesUsesOnlyKnownReadIdsAndKeepsUnreadAsDefault() {
        val readIds = setOf("read-1", "missing-chapter")
        assertTrue(ChapterReadFilter.ALL.matches("read-1", readIds))
        assertTrue(ChapterReadFilter.ALL.matches("unread-1", readIds))
        assertTrue(ChapterReadFilter.ALL.matches("anything", emptySet()))

        assertFalse(ChapterReadFilter.UNREAD.matches("read-1", readIds))
        assertTrue(ChapterReadFilter.UNREAD.matches("unread-1", readIds))
        assertTrue(ChapterReadFilter.UNREAD.matches("anything", emptySet()))

        assertTrue(ChapterReadFilter.READ.matches("read-1", readIds))
        assertFalse(ChapterReadFilter.READ.matches("unread-1", readIds))
        assertFalse(ChapterReadFilter.READ.matches("missing-chapter", emptySet()))
    }
}
