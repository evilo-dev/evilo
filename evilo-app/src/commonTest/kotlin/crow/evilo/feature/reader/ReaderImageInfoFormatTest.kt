package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderImageInfoFormatTest {
    @Test
    fun formatReaderImageBytesFormatsBinaryUnitsCleanly() {
        assertEquals("0 B", formatReaderImageBytes(-5L))
        assertEquals("0 B", formatReaderImageBytes(0L))
        assertEquals("512 B", formatReaderImageBytes(512L))
        assertEquals("1.0 KB", formatReaderImageBytes(1024L))
        assertEquals("1.5 KB", formatReaderImageBytes(1536L))
        assertEquals("1.8 MB", formatReaderImageBytes(1_843_291L))
        assertEquals("1.0 GB", formatReaderImageBytes(1024L * 1024L * 1024L))
    }
}
