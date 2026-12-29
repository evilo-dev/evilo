package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderPageJumpTest {
    @Test
    fun acceptsOnlyWholePagesInsideTheAvailableRange() {
        assertEquals(ReaderPageJumpValidation.Empty, validateReaderPageJump("", 12))
        assertEquals(ReaderPageJumpValidation.Empty, validateReaderPageJump("   ", 12))
        listOf("abc", "-1", "1.5", "3a", "+4").forEach { value ->
            assertEquals(ReaderPageJumpValidation.NotInteger, validateReaderPageJump(value, 12), value)
        }
        listOf("0", "13", "999999999999999999").forEach { value ->
            assertEquals(ReaderPageJumpValidation.OutOfRange(12), validateReaderPageJump(value, 12), value)
        }
        assertEquals(ReaderPageJumpValidation.OutOfRange(0), validateReaderPageJump("1", 0))
        assertEquals(ReaderPageJumpValidation.Valid(1), validateReaderPageJump("1", 12))
        assertEquals(ReaderPageJumpValidation.Valid(12), validateReaderPageJump("12", 12))
        assertEquals(ReaderPageJumpValidation.Valid(7), validateReaderPageJump(" 7 ", 12))
        assertEquals(ReaderPageJumpValidation.Valid(1), validateReaderPageJump("01", 12))
    }
}
