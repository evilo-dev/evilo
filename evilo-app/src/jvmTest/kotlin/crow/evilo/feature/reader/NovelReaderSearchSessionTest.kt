package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelReaderSearchSessionTest {
    @Test
    fun queryUpdatesJumpToFirstMatchAndWrap() {
        val session = NovelReaderSearchSession("one star two star three star")
        session.openSearch()
        assertTrue(session.open)
        assertTrue(session.result.matches.isEmpty())
        assertNull(session.target)

        session.updateQuery("star")
        assertEquals(3, session.result.matches.size)
        assertEquals(0, session.index)
        val firstTarget = assertNotNull(session.target)
        assertEquals(session.result.matches[0].start, firstTarget.character)

        session.step(1)
        assertEquals(1, session.index)
        val secondTarget = assertNotNull(session.target)
        assertEquals(session.result.matches[1].start, secondTarget.character)
        assertTrue(secondTarget.revision > firstTarget.revision)

        session.step(1)
        session.step(1)
        assertEquals(0, session.index, "Next wraps to the first match.")
        assertEquals(session.result.matches[0].start, session.target?.character)
        assertTrue(session.target!!.revision > secondTarget.revision)

        session.step(-1)
        assertEquals(2, session.index, "Previous wraps to the last match.")
        assertEquals(session.result.matches[2].start, session.target?.character)
    }

    @Test
    fun blankAndMissingQueriesClearTargets() {
        val session = NovelReaderSearchSession("one star two star")
        session.openSearch()
        session.updateQuery("star")
        assertEquals(2, session.result.matches.size)
        assertNotNull(session.target)

        session.updateQuery("   ")
        assertTrue(session.result.matches.isEmpty())
        assertEquals(0, session.index)
        assertNull(session.target)

        session.updateQuery("star")
        assertNotNull(session.target)
        session.updateQuery("missing")
        assertTrue(session.result.matches.isEmpty())
        assertEquals(0, session.index)
        assertNull(session.target)

        session.step(1)
        assertEquals(0, session.index)
        assertNull(session.target)
    }

    @Test
    fun closeClearsStateAndNewChapterStartsClean() {
        val session = NovelReaderSearchSession("star star")
        session.openSearch()
        session.updateQuery("star")
        session.step(1)
        assertNotNull(session.target)

        session.close()
        assertFalse(session.open)
        assertEquals("", session.query)
        assertEquals(0, session.index)
        assertNull(session.target)
        assertTrue(session.result.matches.isEmpty())

        session.close()
        session.step(1)
        assertNull(session.target)

        session.openSearch()
        session.step(1)
        assertNull(session.target, "No old query may produce a target after reopening.")

        val nextChapter = NovelReaderSearchSession("star in another chapter")
        assertFalse(nextChapter.open)
        assertEquals("", nextChapter.query)
        assertEquals(0, nextChapter.index)
        assertNull(nextChapter.target)
        assertTrue(nextChapter.result.matches.isEmpty())
    }

    @Test
    fun closedSessionIgnoresStepsAndRepeatedQueriesKeepTarget() {
        val session = NovelReaderSearchSession("star star")
        session.step(1)
        assertNull(session.target)
        assertFalse(session.open)

        session.openSearch()
        session.updateQuery("star")
        val target = assertNotNull(session.target)
        session.updateQuery("star")
        assertEquals(target, session.target)

        session.close()
        session.updateQuery("star")
        assertNull(session.target, "Queries outside an open panel never schedule a jump.")
    }
}
