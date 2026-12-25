package crow.evilo.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class EviloImageErrorFormatTest {
    @Test
    fun formatImageByteLimitShowsHumanReadableUnitsAndExactBytes() {
        assertEquals("0 B", formatImageByteLimit(-10L))
        assertEquals("0 B", formatImageByteLimit(0L))
        assertEquals("512 B", formatImageByteLimit(512L))
        assertEquals("1.0 KB (1024 B)", formatImageByteLimit(1024L))
        assertEquals("16.0 MB (16777216 B)", formatImageByteLimit(16L * 1024L * 1024L))
        assertEquals("1.5 GB (1610612736 B)", formatImageByteLimit(1_610_612_736L))
    }
}
