package crow.evilo.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PaginationTest {

    @Test
    fun pagingWindowSizeRejectsNonPositiveInputs() {
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(0, 20) }
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(-1, 20) }
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(Int.MIN_VALUE, 20) }
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(20, 0) }
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(20, -1) }
        assertFailsWith<IllegalArgumentException> { pagingWindowSize(20, Int.MIN_VALUE) }
    }

    @Test
    fun nextPageLimitRejectsNonPositiveInputs() {
        assertFailsWith<IllegalArgumentException> { nextPageLimit(0, 20) }
        assertFailsWith<IllegalArgumentException> { nextPageLimit(-1, 20) }
        assertFailsWith<IllegalArgumentException> { nextPageLimit(Int.MIN_VALUE, 20) }
        assertFailsWith<IllegalArgumentException> { nextPageLimit(20, 0) }
        assertFailsWith<IllegalArgumentException> { nextPageLimit(20, -1) }
        assertFailsWith<IllegalArgumentException> { nextPageLimit(20, Int.MIN_VALUE) }
    }

    @Test
    fun firstPageFetchesLimitPlusSentinel() {
        assertEquals(2, pagingWindowSize(limit = 1, pageSize = 20))
        assertEquals(11, pagingWindowSize(limit = 10, pageSize = 20))
        assertEquals(21, pagingWindowSize(limit = 20, pageSize = 20))
        assertEquals(2, pagingWindowSize(limit = 1, pageSize = 1))
    }

    @Test
    fun laterPagesRoundUpToMultipleOfFourPagesPlusSentinel() {
        assertEquals(81, pagingWindowSize(limit = 21, pageSize = 20))
        assertEquals(81, pagingWindowSize(limit = 40, pageSize = 20))
        assertEquals(81, pagingWindowSize(limit = 60, pageSize = 20))
        assertEquals(81, pagingWindowSize(limit = 80, pageSize = 20))
        assertEquals(161, pagingWindowSize(limit = 81, pageSize = 20))
        assertEquals(161, pagingWindowSize(limit = 160, pageSize = 20))
        assertEquals(241, pagingWindowSize(limit = 161, pageSize = 20))

        assertEquals(5, pagingWindowSize(limit = 2, pageSize = 1))
        assertEquals(5, pagingWindowSize(limit = 4, pageSize = 1))
        assertEquals(9, pagingWindowSize(limit = 5, pageSize = 1))
    }

    @Test
    fun pagingWindowSizeHandlesOverflowAndSaturatesAtIntMaxValue() {
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE - 1, pageSize = Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE, pageSize = Int.MAX_VALUE))

        assertEquals(Int.MAX_VALUE - 2, pagingWindowSize(limit = Int.MAX_VALUE - 3, pageSize = 1))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE - 2, pageSize = 1))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE - 1, pageSize = 1))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE, pageSize = 1))

        assertEquals(Int.MAX_VALUE - 2, pagingWindowSize(limit = 536_870_912, pageSize = 536_870_911))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = 536_870_913, pageSize = 536_870_912))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = 600_000_001, pageSize = 600_000_000))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE, pageSize = Int.MAX_VALUE - 1))
        assertEquals(Int.MAX_VALUE, pagingWindowSize(limit = Int.MAX_VALUE - 1, pageSize = 20))
    }

    @Test
    fun nextPageLimitGrowsByOnePage() {
        assertEquals(2, nextPageLimit(limit = 1, pageSize = 1))
        assertEquals(40, nextPageLimit(limit = 20, pageSize = 20))
        assertEquals(35, nextPageLimit(limit = 10, pageSize = 25))
    }

    @Test
    fun nextPageLimitHandlesOverflowAndSaturatesLeavingRoomForSentinel() {
        assertEquals(Int.MAX_VALUE - 2, nextPageLimit(limit = Int.MAX_VALUE - 22, pageSize = 20))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE - 21, pageSize = 20))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE - 20, pageSize = 20))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE - 10, pageSize = 20))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE - 1, pageSize = 1))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE - 1, pageSize = 20))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE, pageSize = 1))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = 1, pageSize = Int.MAX_VALUE - 2))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = 1, pageSize = Int.MAX_VALUE - 1))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = 1, pageSize = Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE - 1, nextPageLimit(limit = Int.MAX_VALUE, pageSize = Int.MAX_VALUE))
    }

    @Test
    fun sequentialPaginationPreservesWindowSteppingAndSentinelAtSaturation() {
        val pageSize = 25
        var limit = pageSize
        val expectedWindows = listOf(26, 101, 101, 101, 201, 201, 201, 201, 301)

        for (expectedWindow in expectedWindows) {
            assertEquals(expectedWindow, pagingWindowSize(limit, pageSize))
            limit = nextPageLimit(limit, pageSize)
        }

        var nearMaxLimit = Int.MAX_VALUE - 30
        nearMaxLimit = nextPageLimit(nearMaxLimit, 20)
        assertEquals(Int.MAX_VALUE - 10, nearMaxLimit)
        assertEquals(Int.MAX_VALUE, pagingWindowSize(nearMaxLimit, 20))

        nearMaxLimit = nextPageLimit(nearMaxLimit, 20)
        assertEquals(Int.MAX_VALUE - 1, nearMaxLimit)
        assertEquals(nearMaxLimit + 1, pagingWindowSize(nearMaxLimit, 20))
    }
}
