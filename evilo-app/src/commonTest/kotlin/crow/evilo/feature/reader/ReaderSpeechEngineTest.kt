package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderSpeechEngineTest {
    @Test
    fun splitSpeechChunksRespectsSentenceAndClauseBoundaries() {
        assertEquals(emptyList(), splitSpeechChunks("   \n  "))
        assertEquals(listOf("Short line."), splitSpeechChunks("  Short line.  ", maxChunkLength = 220))

        val chinese = "第一句很长的中文小说内容，包含了很多细节描写，用来测试浏览器语音分片逻辑；第二句继续推进剧情发展。第三句结尾。"
        val chunks = splitSpeechChunks(chinese, maxChunkLength = 28)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 28 })
        assertEquals(chinese, chunks.joinToString(""))
        // Should break cleanly at punctuation rather than mid-word.
        assertTrue(chunks.first().endsWith("，") || chunks.first().endsWith("；") || chunks.first().endsWith("。"))
    }

    @Test
    fun chunkedSpeechEngineSpeaksSequentiallyAndIgnoresStaleCallbacks() {
        val spoken = mutableListOf<Pair<String, Double>>()
        val pendingDone = mutableListOf<() -> Unit>()
        val pendingError = mutableListOf<() -> Unit>()
        var pauseCount = 0
        var resumeCount = 0
        var cancelCount = 0

        val engine = ChunkedReaderSpeechEngine(
            maxChunkLength = 20,
            speakChunk = { chunk, rate, onDone, onError ->
                spoken += chunk to rate
                pendingDone += onDone
                pendingError += onError
            },
            pausePlayback = { pauseCount++ },
            resumePlayback = { resumeCount++ },
            cancelPlayback = { cancelCount++ },
        )

        var doneCount = 0
        var errorCount = 0
        engine.speak("First sentence. Second sentence. Third part.", ratePercent = 125, onDone = { doneCount++ }, onError = { errorCount++ })
        assertEquals(1, spoken.size)
        assertEquals(1.25, spoken[0].second)
        assertEquals(1, cancelCount)

        // Pause and resume only invoke underlying hooks once per state transition.
        engine.pause()
        engine.pause()
        assertEquals(1, pauseCount)
        engine.resume()
        engine.resume()
        assertEquals(1, resumeCount)

        // Advance through every chunk until completion.
        while (pendingDone.isNotEmpty() && doneCount == 0) {
            pendingDone.removeFirst().invoke()
        }
        assertEquals(1, doneCount)
        assertEquals(0, errorCount)
        assertTrue(spoken.size >= 2)

        // Restarting mid-speech invalidates stale callbacks from the previous generation.
        spoken.clear()
        pendingDone.clear()
        pendingError.clear()
        var staleDone = 0
        var freshDone = 0
        engine.speak("Alpha sentence. Beta sentence.", ratePercent = 100, onDone = { staleDone++ }, onError = { errorCount++ })
        val oldDoneCallback = pendingDone.removeFirst()
        val oldErrorCallback = pendingError.removeFirst()

        engine.speak("Fresh short text.", ratePercent = 150, onDone = { freshDone++ }, onError = { errorCount++ })
        oldDoneCallback.invoke()
        oldErrorCallback.invoke()
        assertEquals(0, staleDone)
        assertEquals(0, errorCount)

        pendingDone.removeFirst().invoke()
        assertEquals(1, freshDone)

        // Error in a chunk aborts remaining chunks and fires onError once.
        pendingDone.clear()
        pendingError.clear()
        var chunkErr = 0
        engine.speak("Chunk one. Chunk two. Chunk three.", ratePercent = 100, onDone = { doneCount++ }, onError = { chunkErr++ })
        pendingError.removeFirst().invoke()
        assertEquals(1, chunkErr)

        // Closing cancels playback and rejects future speak() calls via onError.
        var closedErr = 0
        engine.close()
        engine.speak("After close", ratePercent = 100, onDone = { doneCount++ }, onError = { closedErr++ })
        assertEquals(1, closedErr)
    }
}
