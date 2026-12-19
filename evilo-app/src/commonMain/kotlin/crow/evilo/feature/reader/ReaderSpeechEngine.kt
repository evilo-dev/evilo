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

internal fun splitSpeechChunks(text: String, maxChunkLength: Int = 3200): List<String> {
    val cleaned = text.trim()
    if (cleaned.isEmpty()) return emptyList()
    if (cleaned.length <= maxChunkLength) return listOf(cleaned)
    val result = mutableListOf<String>()
    var start = 0
    while (start < cleaned.length) {
        var end = minOf(start + maxChunkLength, cleaned.length)
        if (end < cleaned.length) {
            val minBoundary = start + maxChunkLength / 3
            val sentenceBoundary = cleaned.lastIndexOfAny(charArrayOf('\n', '。', '.', '!', '?', '！', '？'), startIndex = end - 1)
            val boundary = if (sentenceBoundary > minBoundary) {
                sentenceBoundary
            } else {
                cleaned.lastIndexOf(' ', startIndex = end - 1)
            }
            if (boundary > minBoundary) end = boundary + 1
        }
        val slice = cleaned.substring(start, end).trim()
        if (slice.isNotEmpty()) result += slice
        start = end
    }
    return result
}
