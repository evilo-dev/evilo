package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.HttpTransferProgress
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryOfflineDownloadStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OfflineFirstImageProgressTest {
    @Test
    fun bothOverloadsReadStoredBytesAndReportLocalCompletion() = runTest {
        for (bytes in listOf(byteArrayOf(), byteArrayOf(10, 20, 30, 40))) {
            val fixture = Fixture(bytes)
            val url = fixture.downloadedPageUrl()
            val request = fixture.session.approveImageRequest(url, mapOf("X-Image-Variant" to "fixture"))
            val progress = mutableListOf<HttpTransferProgress>()

            assertTrue(request.headers.isEmpty())
            assertContentEquals(bytes, fixture.session.imageBytes(request.url, request.headers))
            assertContentEquals(bytes, fixture.session.imageBytes(request.url, request.headers, progress::add))
            assertEquals(listOf(HttpTransferProgress(bytes.size.toLong())), progress)
            fixture.assertNoLiveRequests()
        }
    }

    @Test
    fun remoteRequestsPreserveTheLiveProgressOverloadHeadersAndCallback() = runTest {
        val fixture = Fixture()
        val headers = mapOf("Accept" to "image/png", "X-Image-Variant" to "fixture")
        val progress = mutableListOf<HttpTransferProgress>()
        val callback: (HttpTransferProgress) -> Unit = { progress += it }

        val bytes = fixture.session.imageBytes(fixture.remoteUrl, headers, callback)

        assertContentEquals(fixture.remoteBytes, bytes)
        assertEquals(listOf(SourceRequest(url = fixture.remoteUrl, headers = headers)), fixture.liveProgressRequests)
        assertTrue(fixture.liveSimpleRequests.isEmpty(), "Do not replace live streaming progress with the two-argument overload.")
        assertSame(callback, fixture.liveProgressCallback)
        assertEquals(listOf(HttpTransferProgress(1, 3), HttpTransferProgress(3, 3)), progress)
    }

    @Test
    fun aMissingOfflinePageDoesNotFallBackToLiveOrReportCompletion() = runTest {
        val fixture = Fixture()
        val url = fixture.downloadedPageUrl()
        fixture.store.deleteWork(fixture.workKey)
        val progress = mutableListOf<HttpTransferProgress>()

        val failure = assertFailsWith<IllegalStateException> {
            fixture.session.imageBytes(url, emptyMap(), progress::add)
        }

        assertEquals("Offline page 0 is missing.", failure.message)
        assertTrue(progress.isEmpty())
        fixture.assertNoLiveRequests()
    }

    @Test
    fun cancellationFromTheLocalProgressCallbackIsNotSwallowed() = runTest {
        val fixture = Fixture()
        val url = fixture.downloadedPageUrl()
        val cancelled = CancellationException("Progress callback cancelled the image request.")
        var reported: HttpTransferProgress? = null

        val failure = assertFailsWith<CancellationException> {
            fixture.session.imageBytes(url, emptyMap()) {
                reported = it
                throw cancelled
            }
        }

        assertSame(cancelled, failure)
        assertEquals(HttpTransferProgress(fixture.storedBytes.size.toLong()), reported)
        fixture.assertNoLiveRequests()
    }

    private class Fixture(val storedBytes: ByteArray = byteArrayOf(10, 20, 30, 40)) {
        val store = MemoryOfflineDownloadStore()
        private val publisher = "a".repeat(64)
        private val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "provider:work:42")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        private val item = MediaItem(mediaId, "Offline progress fixture", "https://provider.example/work/42")
        private val chapter = MediaChapter(mediaId, "ch:1", "Chapter 1", "https://provider.example/work/42/ch1")
        val remoteUrl = "https://cdn.example/page.png"
        val remoteBytes = byteArrayOf(1, 2, 3)
        val liveSimpleRequests = mutableListOf<SourceRequest>()
        val liveProgressRequests = mutableListOf<SourceRequest>()
        var liveProgressCallback: ((HttpTransferProgress) -> Unit)? = null
        private var liveContentRequests = 0
        private val live = object : MediaSourceSession {
            override val verifiedPublisherId: String = publisher
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    liveContentRequests++
                    error("Downloaded content must not reach the live source.")
                }
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url = url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
                liveSimpleRequests += SourceRequest(url = url, headers = headers)
                return remoteBytes
            }
            override suspend fun imageBytes(url: String, headers: Map<String, String>, onProgress: (HttpTransferProgress) -> Unit): ByteArray {
                liveProgressRequests += SourceRequest(url = url, headers = headers)
                liveProgressCallback = onProgress
                check(!url.startsWith(OFFLINE_SCHEME)) { "Offline image reached the live progress overload." }
                onProgress(HttpTransferProgress(1, 3))
                onProgress(HttpTransferProgress(3, 3))
                return remoteBytes
            }
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() = Unit
        }
        val session = OfflineFirstMediaSourceSession.wrap(live, "src:demo.plugin", store)

        suspend fun downloadedPageUrl(): String {
            store.saveChapter(workKey, "Demo", item, chapter, 0, null,
                listOf(OfflineChapterPage(0, remoteUrl, storedBytes)))
            val result = session.source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA, item = item, chapter = chapter))
            return assertNotNull(result.content?.images?.single()?.imageUrl)
        }

        fun assertNoLiveRequests() {
            assertTrue(liveSimpleRequests.isEmpty())
            assertTrue(liveProgressRequests.isEmpty())
            assertEquals(0, liveContentRequests)
        }
    }
}
