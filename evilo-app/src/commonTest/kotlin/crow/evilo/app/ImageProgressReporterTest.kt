package crow.evilo.app

import crow.evilo.network.ktor.HttpTransferProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class ImageProgressReporterTest {
    private val clock = TestTimeSource()
    private val callbacks = mutableListOf<HttpTransferProgress>()
    private val reporter = ImageProgressReporter(clock, callbacks::add)

    @Test fun instantBurstOf2048ChunksEmitsOnlyHeaderFirstByteAndCompletion() {
        val chunk = 8192L
        val total = 2048 * chunk
        for (index in 0L..2048L) reporter.report(HttpTransferProgress(index * chunk, total))
        assertEquals(listOf(0L, chunk, total), callbacks.map { it.receivedBytes })
        reporter.finish()
        assertEquals(3, callbacks.size)
    }

    @Test fun firstPositiveByteResetsTheFiftyMillisecondWindow() {
        fun report(bytes: Long) = reporter.report(HttpTransferProgress(bytes, 10_000L))
        report(0)
        report(0)
        clock += 10.milliseconds
        report(1)
        clock += 49.milliseconds
        report(2)
        clock += 1.milliseconds
        report(3)
        assertEquals(listOf(0L, 1L, 3L), callbacks.map { it.receivedBytes })
    }

    @Test fun lossOfTotalEmitsImmediatelyAndFlushPreservesTheLatestMeasurementOnce() {
        reporter.finish()
        reporter.report(HttpTransferProgress(200, 1000))
        reporter.report(HttpTransferProgress(400, 1000))
        reporter.report(HttpTransferProgress(400))
        clock += 49.milliseconds
        reporter.report(HttpTransferProgress(1000))
        clock += 1.milliseconds
        reporter.report(HttpTransferProgress(1200))
        reporter.report(HttpTransferProgress(1500))
        assertEquals(3, callbacks.size)
        reporter.finish()
        reporter.finish()
        assertEquals(listOf(HttpTransferProgress(200, 1000), HttpTransferProgress(400),
            HttpTransferProgress(1200), HttpTransferProgress(1500)), callbacks)
    }

    @Test fun largeImageChecksTheClockAfterAtMost32KiBAndFlushesShortReads() {
        val total = 16 * 1024 * 1024L
        fun report(bytes: Long) = reporter.report(HttpTransferProgress(bytes, total))
        report(1)
        clock += 50.milliseconds
        report(32_768)
        assertEquals(1, callbacks.size)
        report(32_769)
        assertEquals(2, callbacks.size)
        report(32_770)
        reporter.finish()
        assertEquals(listOf(1L, 32_769L, 32_770L), callbacks.map { it.receivedBytes })
    }
}
