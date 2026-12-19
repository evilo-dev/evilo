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
        else object : ReaderSpeechEngine {
            override val supported: Boolean = true
            override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) {
                val cleaned = text.trim()
                if (cleaned.isEmpty()) {
                    onDone()
                    return
                }
                val rate = (ratePercent.coerceIn(50, 200) / 100.0)
                browserSpeechSpeak(cleaned, rate, onDone, onError)
            }

            override fun pause() = browserSpeechPause()
            override fun resume() = browserSpeechResume()
            override fun stop() = browserSpeechCancel()
            override fun close() = browserSpeechCancel()
        }
    }
    DisposableEffect(engine) { onDispose { engine.close() } }
    return engine
}
