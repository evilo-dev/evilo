package crow.evilo.feature.reader

import crow.evilo.model.MediaStream
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExternalPlaybackTest {
    @Test fun contentRouteKeepsMixedChaptersInReader() {
        val streams = listOf(MediaStream("Video", "https://media.example/video"))
        assertTrue(usesVideoPlayer(MediaKind.ANIME, null))
        assertTrue(usesVideoPlayer(MediaKind.FILM, null))
        assertTrue(usesVideoPlayer(MediaKind.NOVEL, MediaContent(streams = streams)))
        assertFalse(usesVideoPlayer(MediaKind.NOVEL, MediaContent(text = "chapter", streams = streams)))
        assertFalse(usesVideoPlayer(MediaKind.MANGA, null))
    }

    @Test fun inlineApprovalCannotGrantExternalPlayback() {
        val stream = MediaStream("Video", "https://media.example/video")
        assertEquals(stream.url, approvedPlaybackRequest(stream) { it.url })
        assertNull(externalPlaybackUrl(stream) { error("External access denied") })
        assertFailsWith<CancellationException> { externalPlaybackUrl(stream) { throw CancellationException() } }
    }

    @Test fun onlyApprovedStandaloneUrlsCanBeOpenedOrCopied() {
        val stream = MediaStream("Video", "https://media.example/video")
        assertNull(externalPlaybackUrl(null) { stream.url })
        assertNull(externalPlaybackUrl(stream) { error("Denied") })
        assertNull(externalPlaybackUrl(stream.copy(headers = mapOf("Referer" to "https://media.example/"))) { it.url })
        assertEquals("https://media.example/external", externalPlaybackUrl(stream) { "https://media.example/external" })
    }
}
