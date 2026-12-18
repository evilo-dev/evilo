package crow.evilo.feature.reader

import crow.evilo.model.MediaStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExternalPlaybackTest {
    @Test fun onlyApprovedStandaloneUrlsCanBeOpenedOrCopied() {
        val stream = MediaStream("Video", "https://media.example/video")
        assertNull(externalPlaybackUrl(null) { stream.url })
        assertNull(externalPlaybackUrl(stream) { error("Denied") })
        assertNull(externalPlaybackUrl(stream.copy(headers = mapOf("Referer" to "https://media.example/"))) { it.url })
        assertEquals("https://media.example/external", externalPlaybackUrl(stream) { "https://media.example/external" })
    }
}
