package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderSpeechChunkTest {
    @Test
    fun splitSpeechChunksHandlesBlankShortAndLongTextAtSentenceBoundaries() {
        assertTrue(splitSpeechChunks("   ").isEmpty())
        assertEquals(listOf("Hello world."), splitSpeechChunks(" Hello world. ", maxChunkLength = 50))

        val sentenceA = "First sentence ends here."
        val sentenceB = "Second sentence also ends here."
        val combined = "$sentenceA $sentenceB"
        val chunks = splitSpeechChunks(combined, maxChunkLength = 35)
        assertEquals(2, chunks.size)
        assertEquals(sentenceA, chunks[0])
        assertEquals(sentenceB, chunks[1])
    }
}
