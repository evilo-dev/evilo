package crow.evilo.app

import crow.evilo.network.ktor.HttpTransferProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class PluginTransferProgressTest {
    @Test fun samplesUseByteDeltasAndRestartForEachArtifact() {
        val clock = TestTimeSource()
        val sampler = PluginTransferSampler(clock)
        fun sample(received: Long, total: Long? = 4096) = sampler.sample(HttpTransferProgress(received, total))
        assertEquals(0f, sample(0)?.fraction)
        assertEquals(.125f, sample(512)?.fraction)
        clock += 100.milliseconds
        assertNull(sample(768))
        clock += 150.milliseconds
        assertEquals(4096L, sample(1024)?.bytesPerSecond)
        clock += 500.milliseconds
        assertEquals(2048L, sample(2048)?.bytesPerSecond)
        assertEquals(1f, sample(4096)?.fraction)
        assertNull(sample(0, null)?.bytesPerSecond)
        clock += 500.milliseconds
        val chunked = sample(2048, null)
        assertEquals(4096L, chunked?.bytesPerSecond)
        assertNull(chunked?.fraction)
        assertNull(PluginTransferProgress(2, 1, null).fraction)
        assertNull(PluginTransferProgress(0, 0, null).fraction)
    }
}
