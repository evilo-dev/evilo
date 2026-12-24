package crow.evilo.feature.reader

import androidx.compose.runtime.Composable

internal interface ReaderSpeechEngine {
    val supported: Boolean
    fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit)
    fun pause()
    fun resume()
    fun stop()
    fun close()
}

internal object UnsupportedReaderSpeechEngine : ReaderSpeechEngine {
    override val supported: Boolean = false
    override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) = onError()
    override fun pause() = Unit
    override fun resume() = Unit
    override fun stop() = Unit
    override fun close() = Unit
}

@Composable
internal expect fun rememberReaderSpeechEngine(): ReaderSpeechEngine

internal class ChunkedReaderSpeechEngine(
    private val maxChunkLength: Int = 220,
    private val speakChunk: (chunk: String, rate: Double, onChunkDone: () -> Unit, onChunkError: () -> Unit) -> Unit,
    private val pausePlayback: () -> Unit,
    private val resumePlayback: () -> Unit,
    private val cancelPlayback: () -> Unit,
) : ReaderSpeechEngine {
    override val supported: Boolean = true

    private var generation = 0L
    private var chunks: List<String> = emptyList()
    private var currentIndex = 0
    private var currentRate = 1.0
    private var paused = false
    private var closed = false
    private var activeOnDone: (() -> Unit)? = null
    private var activeOnError: (() -> Unit)? = null

    override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) {
        if (closed) {
            onError()
            return
        }
        generation++
        val activeGen = generation
        paused = false
        chunks = emptyList()
        currentIndex = 0
        activeOnDone = null
        activeOnError = null
        cancelPlayback()

        val split = splitSpeechChunks(text, maxChunkLength = maxChunkLength)
        if (split.isEmpty()) {
            onDone()
            return
        }
        chunks = split
        currentIndex = 0
        currentRate = ratePercent.coerceIn(50, 200) / 100.0
        activeOnDone = onDone
        activeOnError = onError
        speakCurrent(activeGen)
    }

    override fun pause() {
        if (closed || paused || chunks.isEmpty()) return
        paused = true
        pausePlayback()
    }

    override fun resume() {
        if (closed || !paused || chunks.isEmpty()) return
        paused = false
        resumePlayback()
    }

    override fun stop() {
        generation++
        paused = false
        chunks = emptyList()
        currentIndex = 0
        activeOnDone = null
        activeOnError = null
        cancelPlayback()
    }

    override fun close() {
        if (closed) return
        closed = true
        stop()
    }

    private fun speakCurrent(expectedGeneration: Long) {
        if (closed || expectedGeneration != generation) return
        val chunk = chunks.getOrNull(currentIndex)
        if (chunk == null) {
            val done = activeOnDone
            paused = false
            chunks = emptyList()
            currentIndex = 0
            activeOnDone = null
            activeOnError = null
            done?.invoke()
            return
        }
        speakChunk(
            chunk,
            currentRate,
            {
                if (closed || expectedGeneration != generation) return@speakChunk
                currentIndex++
                speakCurrent(expectedGeneration)
            },
            {
                if (closed || expectedGeneration != generation) return@speakChunk
                val err = activeOnError
                paused = false
                chunks = emptyList()
                currentIndex = 0
                activeOnDone = null
                activeOnError = null
                err?.invoke()
            },
        )
    }
}

private val SpeechSentenceBoundaries = charArrayOf('\n', '。', '.', '!', '?', '！', '？')
private val SpeechClauseBoundaries = charArrayOf('；', ';', '，', ',')

internal fun splitSpeechChunks(text: String, maxChunkLength: Int = 3200): List<String> {
    val limit = maxChunkLength.coerceAtLeast(1)
    val cleaned = text.trim()
    if (cleaned.isEmpty()) return emptyList()
    if (cleaned.length <= limit) return listOf(cleaned)
    val result = mutableListOf<String>()
    var start = 0
    while (start < cleaned.length) {
        var end = minOf(start + limit, cleaned.length)
        if (end < cleaned.length) {
            val minBoundary = start + limit / 3
            val sentenceBoundary = cleaned.lastIndexOfAny(SpeechSentenceBoundaries, startIndex = end - 1)
            val boundary = when {
                sentenceBoundary > minBoundary -> sentenceBoundary
                else -> {
                    val clauseBoundary = cleaned.lastIndexOfAny(SpeechClauseBoundaries, startIndex = end - 1)
                    if (clauseBoundary > minBoundary) clauseBoundary
                    else cleaned.lastIndexOf(' ', startIndex = end - 1)
                }
            }
            if (boundary > minBoundary) end = boundary + 1
        }
        val slice = cleaned.substring(start, end).trim()
        if (slice.isNotEmpty()) result += slice
        start = end
    }
    return result
}
