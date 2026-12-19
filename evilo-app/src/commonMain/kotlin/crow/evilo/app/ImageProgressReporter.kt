package crow.evilo.app

import crow.evilo.network.ktor.HttpTransferProgress
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** One instance per transfer. Preserve actual byte counts while bounding updates to the UI. */
internal class ImageProgressReporter(
    private val clock: TimeSource = TimeSource.Monotonic,
    private val publish: (HttpTransferProgress) -> Unit,
) {
    private var pending: HttpTransferProgress? = null
    private var lastPublished: HttpTransferProgress? = null
    private var lastCheckedBytes = 0L
    private var lastUpdate = clock.markNow()

    fun report(progress: HttpTransferProgress) {
        val previous = lastPublished
        if (progress == previous) {
            pending = null
            return
        }
        pending = progress
        val total = progress.totalBytes
        if (previous != null && previous.totalBytes == total && previous.receivedBytes > 0L &&
            progress.receivedBytes != total) {
            // For large images, sample the clock at most once per quarter percent or 32 KiB.
            // Always flush the last measurement, even when the server stops short of its declared length.
            if (total != null && total >= 1024 * 1024 &&
                progress.receivedBytes - lastCheckedBytes < minOf(total / 400, 32 * 1024L)) return
            lastCheckedBytes = progress.receivedBytes
            if (lastUpdate.elapsedNow() < 50.milliseconds) return
        }
        finish()
    }

    fun finish() {
        val progress = pending ?: return
        pending = null
        lastPublished = progress
        lastCheckedBytes = progress.receivedBytes
        lastUpdate = clock.markNow()
        publish(progress)
    }
}
