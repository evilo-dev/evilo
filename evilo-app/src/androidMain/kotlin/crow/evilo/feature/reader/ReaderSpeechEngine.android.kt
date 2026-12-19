package crow.evilo.feature.reader

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberReaderSpeechEngine(): ReaderSpeechEngine {
    val context = LocalContext.current.applicationContext
    val engine = remember(context) { AndroidReaderSpeechEngine(context) }
    DisposableEffect(engine) { onDispose { engine.close() } }
    return engine
}

private class AndroidReaderSpeechEngine(context: Context) : ReaderSpeechEngine {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ready = false
    private var initFailed = false
    private var closed = false
    private var paused = false
    private var generation = 0L
    private var pendingChunks: List<String> = emptyList()
    private var currentChunkIndex = 0
    private var currentRate = 100
    private var onDoneCallback: (() -> Unit)? = null
    private var onErrorCallback: (() -> Unit)? = null

    private val tts: TextToSpeech = TextToSpeech(context) { status ->
        mainHandler.post {
            if (closed) return@post
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                if (!paused && pendingChunks.isNotEmpty() && currentChunkIndex < pendingChunks.size) {
                    speakCurrentChunk()
                }
            } else {
                initFailed = true
                onErrorCallback?.invoke()
            }
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (closed || paused) return@post
                    val expected = "evilo-tts-$generation-$currentChunkIndex"
                    if (utteranceId != expected) return@post
                    currentChunkIndex++
                    if (currentChunkIndex < pendingChunks.size) {
                        speakCurrentChunk()
                    } else {
                        pendingChunks = emptyList()
                        onDoneCallback?.invoke()
                    }
                }
            }

            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                handleError(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleError(utteranceId)
            }

            private fun handleError(utteranceId: String?) {
                mainHandler.post {
                    if (closed || paused) return@post
                    val expected = "evilo-tts-$generation-$currentChunkIndex"
                    if (utteranceId != expected) return@post
                    pendingChunks = emptyList()
                    onErrorCallback?.invoke()
                }
            }
        })
    }

    override val supported: Boolean get() = !initFailed

    override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) {
        if (closed || initFailed) {
            onError()
            return
        }
        val chunks = splitSpeechChunks(text, maxChunkLength = 3500)
        if (chunks.isEmpty()) {
            onDone()
            return
        }
        generation++
        paused = false
        pendingChunks = chunks
        currentChunkIndex = 0
        currentRate = ratePercent.coerceIn(50, 200)
        onDoneCallback = onDone
        onErrorCallback = onError
        if (ready) speakCurrentChunk()
    }

    override fun pause() {
        if (closed || paused) return
        paused = true
        generation++
        runCatching { tts.stop() }
    }

    override fun resume() {
        if (closed || !paused || initFailed) return
        paused = false
        if (ready && currentChunkIndex < pendingChunks.size) {
            generation++
            speakCurrentChunk()
        }
    }

    override fun stop() {
        if (closed) return
        paused = false
        generation++
        pendingChunks = emptyList()
        currentChunkIndex = 0
        onDoneCallback = null
        onErrorCallback = null
        runCatching { tts.stop() }
    }

    override fun close() {
        if (closed) return
        stop()
        closed = true
        runCatching { tts.shutdown() }
    }

    private fun speakCurrentChunk() {
        val chunk = pendingChunks.getOrNull(currentChunkIndex) ?: return
        val id = "evilo-tts-$generation-$currentChunkIndex"
        tts.setSpeechRate(currentRate / 100f)
        val result = tts.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) {
            pendingChunks = emptyList()
            onErrorCallback?.invoke()
        }
    }
}
