package crow.evilo.feature.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class LibraryTimeTest {
    @Test fun dayAndClockUseTheSameLocalMidnight() {
        val instant = Instant.parse("2026-12-17T16:03:00Z").toEpochMilliseconds()
        val east = TimeZone.of("+08:00")
        assertEquals("2026-12-18", instant.libraryDay(east))
        assertEquals("00:03", instant.libraryTime(east))
        assertEquals("2026-12-17", instant.libraryDay(TimeZone.UTC))
        assertEquals("1969-12-31", 0L.libraryDay(TimeZone.of("-05:00")))
    }
}
