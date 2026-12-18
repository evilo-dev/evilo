package crow.evilo.feature.library

import crow.evilo.ui.pagingWindowSize
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryWindowTest {
    @Test fun increasingDisplayLimitReusesTheQueryWithinABlock() {
        assertEquals(listOf(31, 121, 121, 121, 241), (30..150 step 30).map { pagingWindowSize(it, 30) })
        val sizes = (30..5010 step 30).map { pagingWindowSize(it, 30) }
        assertEquals(43, sizes.distinct().size)
        assertEquals(5041, sizes.last())
        assertEquals(Int.MAX_VALUE, pagingWindowSize(Int.MAX_VALUE - 1, 30))
    }
}
