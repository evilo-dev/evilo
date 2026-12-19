package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import javax.swing.SwingUtilities

@Composable
internal actual fun rememberReaderSpeechEngine(): ReaderSpeechEngine {
    val engine = remember { JvmReaderSpeechEngine() }
    DisposableEffect(engine) { onDispose { engine.close() } }
    return engine
}

private class JvmReaderSpeechEngine : ReaderSpeechEngine {
    private val os = System.getProperty("os.name").orEmpty().lowercase()
    private val lock = Any()
    private var process: Process? = null
    private var worker: Thread? = null
    private var generation = 0L
    private var chunks: List<String> = emptyList()
    private var index = 0
    private var ratePercent = 100
    private var paused = false
    private var closed = false
    private var onDone: (() -> Unit)? = null
    private var onError: (() -> Unit)? = null

    override val supported: Boolean = os.contains("win") || os.contains("mac") || hasLinuxSpeech()

    override fun speak(text: String, ratePercent: Int, onDone: () -> Unit, onError: () -> Unit) {
        if (!supported || closed) {
            onError()
            return
        }
        val list = splitSpeechChunks(text, maxChunkLength = 2400)
        if (list.isEmpty()) {
            onDone()
            return
        }
        val token = synchronized(lock) {
            stopProcessLocked()
            generation++
            this.chunks = list
            this.index = 0
            this.ratePercent = ratePercent.coerceIn(50, 200)
            this.paused = false
            this.onDone = onDone
            this.onError = onError
            generation
        }
        startWorker(token)
    }

    override fun pause() {
        synchronized(lock) {
            if (closed || paused) return
            paused = true
            generation++
            stopProcessLocked()
        }
    }

    override fun resume() {
        val token = synchronized(lock) {
            if (closed || !paused || index >= chunks.size) return
            paused = false
            generation++
            generation
        }
        startWorker(token)
    }

    override fun stop() {
        synchronized(lock) {
            generation++
            paused = false
            chunks = emptyList()
            index = 0
            onDone = null
            onError = null
            stopProcessLocked()
        }
    }

    override fun close() {
        synchronized(lock) { closed = true }
        stop()
    }

    private fun startWorker(token: Long) {
        val thread = Thread {
            while (true) {
                val (chunk, rate) = synchronized(lock) {
                    if (closed || paused || token != generation) return@Thread
                    if (index >= chunks.size) {
                        val cb = onDone
                        chunks = emptyList()
                        SwingUtilities.invokeLater { cb?.invoke() }
                        return@Thread
                    }
                    chunks[index] to ratePercent
                }
                val proc = try {
                    launchSpeechProcess(chunk, rate)
                } catch (_: Exception) {
                    synchronized(lock) {
                        if (token == generation && !paused && !closed) {
                            val cb = onError
                            chunks = emptyList()
                            SwingUtilities.invokeLater { cb?.invoke() }
                        }
                    }
                    return@Thread
                }
                synchronized(lock) {
                    if (closed || paused || token != generation) {
                        proc.destroyForcibly()
                        return@Thread
                    }
                    process = proc
                }
                val code = try {
                    proc.waitFor()
                } catch (_: InterruptedException) {
                    proc.destroyForcibly()
                    return@Thread
                }
                synchronized(lock) {
                    if (process === proc) process = null
                    if (closed || paused || token != generation) return@Thread
                    if (code != 0) {
                        val cb = onError
                        chunks = emptyList()
                        SwingUtilities.invokeLater { cb?.invoke() }
                        return@Thread
                    }
                    index++
                }
            }
        }
        thread.isDaemon = true
        synchronized(lock) { worker = thread }
        thread.start()
    }

    private fun stopProcessLocked() {
        process?.destroyForcibly()
        process = null
        worker?.interrupt()
        worker = null
    }

    private fun launchSpeechProcess(text: String, ratePercent: Int): Process {
        return when {
            os.contains("win") -> {
                // System.Speech Rate is -10..10 (0 = 100%).
                val sapiRate = (((ratePercent - 100) / 10).coerceIn(-8, 8))
                val script =
                    "Add-Type -AssemblyName System.Speech; " +
                        "\$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                        "\$s.Rate = $sapiRate; " +
                        "\$text = [Console]::In.ReadToEnd(); " +
                        "\$s.Speak(\$text)"
                ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script)
                    .redirectErrorStream(true)
                    .start()
                    .also { proc ->
                        proc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                    }
            }
            os.contains("mac") -> {
                val wpm = (180 * ratePercent / 100).coerceIn(90, 360)
                ProcessBuilder("say", "-r", wpm.toString(), text).redirectErrorStream(true).start()
            }
            else -> {
                val wpm = (175 * ratePercent / 100).coerceIn(80, 350)
                ProcessBuilder("espeak", "-s", wpm.toString(), text).redirectErrorStream(true).start()
            }
        }
    }

    private fun hasLinuxSpeech(): Boolean = try {
        val proc = ProcessBuilder("which", "espeak").start()
        proc.waitFor() == 0
    } catch (_: Exception) {
        false
    }
}
