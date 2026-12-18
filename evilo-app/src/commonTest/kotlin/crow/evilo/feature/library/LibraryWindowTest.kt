package crow.evilo.feature.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryWindowTest {
    @Test fun increasingDisplayLimitReusesTheQueryWithinABlock() {
        assertEquals(listOf(31, 121, 121, 121, 241), (30..150 step 30).map(::libraryWindowSize))
        val sizes = (30..5010 step 30).map(::libraryWindowSize)
        assertEquals(43, sizes.distinct().size)
        assertEquals(5041, sizes.last())
        assertEquals(Int.MAX_VALUE, libraryWindowSize(Int.MAX_VALUE - 1))
    }
}
