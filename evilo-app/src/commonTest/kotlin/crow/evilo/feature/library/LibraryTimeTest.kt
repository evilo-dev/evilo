package crow.evilo.feature.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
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

    @Test fun dayGroupLabelsDistinguishTodayYesterdayAndDates() {
        val today = LocalDate(2026, 12, 27)
        assertEquals(LibraryDayLabel.Today, libraryDayLabelKind("2026-12-27", today))
        assertEquals(LibraryDayLabel.Yesterday, libraryDayLabelKind("2026-12-26", today))
        assertEquals(LibraryDayLabel.Date(2026, 12, 25), libraryDayLabelKind("2026-12-25", today))
        assertEquals(LibraryDayLabel.Date(2025, 1, 2), libraryDayLabelKind("2025-01-02", today))
        assertEquals(LibraryDayLabel.Today, libraryDayLabelKind("2026-01-01", LocalDate(2026, 1, 1)))
        assertEquals(LibraryDayLabel.Yesterday, libraryDayLabelKind("2025-12-31", LocalDate(2026, 1, 1)))
        assertNull(libraryDayLabelKind("not-a-date", today))
    }
}
