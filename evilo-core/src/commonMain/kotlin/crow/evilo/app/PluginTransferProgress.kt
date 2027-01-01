package crow.evilo.app

import crow.evilo.network.ktor.HttpTransferProgress
import kotlin.time.TimeSource

/** Progress of the current artifact, not of verification or installation. */
data class PluginTransferProgress(val receivedBytes: Long, val totalBytes: Long?, val bytesPerSecond: Long?) {
    val fraction: Float? get() = totalBytes?.takeIf { it > 0 && receivedBytes in 0..it }
        ?.let { receivedBytes.toFloat() / it }
}

/** Sample on the network dispatcher, before switching to the UI dispatcher. */
internal class PluginTransferSampler(private val clock: TimeSource = TimeSource.Monotonic) {
    private var start = clock.markNow()
    private var previous = 0L
    private var lastSent = 0L
    private var rate: Long? = null

    fun sample(progress: HttpTransferProgress): PluginTransferProgress? {
        val bytes = progress.receivedBytes
        val elapsed = start.elapsedNow().inWholeMilliseconds
        if (bytes == 0L || bytes < lastSent) {
            start = clock.markNow()
            previous = 0L
            rate = null
        } else if (elapsed >= 200L) {
            rate = (bytes - previous) * 1000L / elapsed
            start = clock.markNow()
            previous = bytes
        } else if (lastSent > 0 && bytes != progress.totalBytes) {
            // Always send the first chunk and known end, even within one sample period.
            return null
        }
        lastSent = bytes
        return PluginTransferProgress(bytes, progress.totalBytes, rate)
    }
}
