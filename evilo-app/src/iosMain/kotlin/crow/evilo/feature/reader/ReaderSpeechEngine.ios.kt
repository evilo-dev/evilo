@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlinx.cinterop.ObjCSignatureOverride
import platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryImmediate
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMaximumSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMinimumSpeechRate
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
internal actual fun rememberReaderSpeechEngine(): ReaderSpeechEngine {
    val engine = remember { IosReaderSpeechEngine() }
    DisposableEffect(engine) {
        onDispose { engine.close() }
    }
    return engine
}

private class IosReaderSpeechEngine : ReaderSpeechEngine {
    override val supported: Boolean = true

    private val synthesizer = AVSpeechSynthesizer()
    private val queue = ArrayDeque<String>()
    private var activeUtterance: AVSpeechUtterance? = null
    private var activeRatePercent: Int = 100
    private var activeOnDone: (() -> Unit)? = null
    private var activeOnError: (() -> Unit)? = null
    private var closed = false

    private val delegate = object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        @ObjCSignatureOverride
        override fun speechSynthesizer(
            synthesizer: AVSpeechSynthesizer,
            didFinishSpeechUtterance: AVSpeechUtterance,
        ) {
            dispatch_async(dispatch_get_main_queue()) {
                if (closed || activeUtterance !== didFinishSpeechUtterance) return@dispatch_async
                activeUtterance = null
                speakNextChunk()
            }
        }
    }

    init {
        synthesizer.delegate = delegate
    }

    override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) {
        if (closed) {
            onError()
            return
        }
        stop()
        val chunks = splitSpeechChunks(text)
        if (chunks.isEmpty()) {
            onDone()
            return
        }
        queue.addAll(chunks)
        activeRatePercent = ratePercent.coerceIn(50, 200)
        activeOnDone = onDone
        activeOnError = onError
        speakNextChunk()
    }

    private fun speakNextChunk() {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            val done = activeOnDone
            activeOnDone = null
            activeOnError = null
            done?.invoke()
            return
        }
        val utterance = AVSpeechUtterance.speechUtteranceWithString(next)
        utterance.rate = mapSpeechRate(activeRatePercent)
        activeUtterance = utterance
        synthesizer.speakUtterance(utterance)
    }

    override fun pause() {
        if (!closed) synthesizer.pauseSpeakingAtBoundary(AVSpeechBoundaryImmediate)
    }

    override fun resume() {
        if (!closed) synthesizer.continueSpeaking()
    }

    override fun stop() {
        activeUtterance = null
        queue.clear()
        activeOnDone = null
        activeOnError = null
        synthesizer.stopSpeakingAtBoundary(AVSpeechBoundaryImmediate)
    }

    override fun close() {
        if (closed) return
        closed = true
        stop()
        synthesizer.delegate = null
    }

    private fun mapSpeechRate(ratePercent: Int): Float {
        val defaultRate = AVSpeechUtteranceDefaultSpeechRate
        val mapped = if (ratePercent <= 100) {
            defaultRate * (ratePercent.coerceIn(50, 100) / 100f)
        } else {
            defaultRate + (AVSpeechUtteranceMaximumSpeechRate - defaultRate) *
                ((ratePercent.coerceIn(100, 200) - 100) / 150f)
        }
        return mapped.coerceIn(AVSpeechUtteranceMinimumSpeechRate, AVSpeechUtteranceMaximumSpeechRate)
    }
}
