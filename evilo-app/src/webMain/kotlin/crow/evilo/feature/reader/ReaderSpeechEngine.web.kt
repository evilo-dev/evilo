package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

internal expect fun browserSupportsSpeechSynthesis(): Boolean
internal expect fun browserSpeechSpeak(text: String, rate: Double, onDone: () -> Unit, onError: () -> Unit)
internal expect fun browserSpeechPause()
internal expect fun browserSpeechResume()
internal expect fun browserSpeechCancel()

@Composable
internal actual fun rememberReaderSpeechEngine(): ReaderSpeechEngine {
    val engine = remember {
        if (!browserSupportsSpeechSynthesis()) UnsupportedReaderSpeechEngine
        else ChunkedReaderSpeechEngine(
            maxChunkLength = 220,
            speakChunk = ::browserSpeechSpeak,
            pausePlayback = ::browserSpeechPause,
            resumePlayback = ::browserSpeechResume,
            cancelPlayback = ::browserSpeechCancel,
        )
    }
    DisposableEffect(engine) { onDispose { engine.close() } }
    return engine
}
