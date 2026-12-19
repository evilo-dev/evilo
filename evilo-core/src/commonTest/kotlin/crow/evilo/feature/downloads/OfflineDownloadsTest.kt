@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.model.Page
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryOfflineDownloadStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OfflineDownloadsTest {
    @Test
    fun downloadManagerSavesMangaAndOfflineFirstSessionServesDownloadedChapterWithoutNetwork() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "a".repeat(64)
        // Intentionally include colons in mediaId.value to verify length-prefixed offline page URLs.
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "provider:work:42")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Offline Manga", "https://provider.example/work/42", coverUrl = "https://cdn.example/cover.png", authors = listOf("Artist"))
        val ch1 = MediaChapter(mediaId, "ch:1", "Chapter 1", "https://provider.example/work/42/ch1", number = 1.0)
        val ch2 = MediaChapter(mediaId, "ch:2", "Chapter 2", "https://provider.example/work/42/ch2", number = 2.0)
        val page0Bytes = byteArrayOf(10, 20, 30, 40)
        val coverBytes = byteArrayOf(7, 8, 9)
        val requestedChapters = mutableListOf<String?>()
        var networkContentCalls = 0
        var networkImageCalls = 0

        val liveSession = object : MediaSourceSession {
            override val verifiedPublisherId: String = publisher
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    if (operation.chapter?.id == "ch:1") kotlinx.coroutines.delay(100)
                    requestedChapters += operation.chapter?.id
                    networkContentCalls++
                    return when (operation.chapter?.id) {
                        "ch:1" -> PluginResult(content = MediaContent(images = listOf(Page(0, "https://cdn.example/ch1/0.png"))))
                        "ch:2" -> PluginResult(content = MediaContent(images = listOf(Page(0, "https://cdn.example/ch2/0.png"))))
                        else -> PluginResult()
                    }
                }
                override suspend fun close() = Unit
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest = SourceRequest(url = url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
                networkImageCalls++
                return when (url) {
                    "https://cdn.example/cover.png" -> coverBytes
                    "https://cdn.example/ch1/0.png" -> page0Bytes
                    else -> byteArrayOf(99)
                }
            }
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() = Unit
        }

        try {
            // Reserve synchronously, including entries beyond the finished-task display limit.
            val batch = (0..100).map { index ->
                index to MediaChapter(mediaId, "batch:$index", "Chapter $index", "https://provider.example/$index")
            }
            assertEquals(101, manager.enqueue(workKey, "Demo", item, batch + batch.first(), liveSession))
            assertEquals(101, manager.queueState.value.activeCount)
            assertEquals(0, manager.enqueue(workKey, "Demo", item, batch, liveSession))
            batch.forEach { (_, chapter) -> manager.cancel(workKey, chapter.id) }
            assertEquals(0, manager.queueState.value.activeCount)
            manager.clearFinished()
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession))
            manager.cancel(workKey, ch1.id)
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession))
            assertEquals(0, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession), "Second enqueue must be deduplicated")
            testScheduler.runCurrent()
            assertEquals(OfflineDownloadStatus.DOWNLOADING, manager.queueState.value.tasks.single().status)
            assertEquals(0, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession))
            manager.queueState.first { state ->
                state.tasks.any { it.chapterId == "ch:1" && it.status == OfflineDownloadStatus.COMPLETED }
            }

            assertEquals(1, networkContentCalls)
            assertEquals(setOf("ch:1"), store.downloadedChapterIds(workKey).first())
            val savedWork = assertNotNull(store.work(workKey))
            assertEquals(1, savedWork.chapterCount)

            // Verify standalone OfflineMediaSourceSession serves details, chapters, content, and bytes.
            var pageReads = 0
            val observed = object : OfflineDownloadStore by store {
                override suspend fun pageBytes(workKey: MediaLibraryWorkKey, chapterId: String, pageIndex: Int): ByteArray? {
                    pageReads++
                    return store.pageBytes(workKey, chapterId, pageIndex)
                }
            }
            val offlineOnly = OfflineMediaSourceSession(workKey, observed, savedWork, store.chapterList(workKey))
            val offlineDetails = offlineOnly.source.execute(PluginOperation(PluginOperationKind.DETAILS, MediaKind.MANGA, item = item))
            assertEquals(OFFLINE_COVER_URL, offlineDetails.details?.coverUrl)
            assertTrue(coverBytes.contentEquals(offlineOnly.imageBytes(OFFLINE_COVER_URL, emptyMap())))
            val offlineContent = offlineOnly.source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA, item = item, chapter = ch1))
            assertEquals(0, pageReads)
            val offlinePageUrl = assertNotNull(offlineContent.content?.images?.single()?.imageUrl)
            assertTrue(page0Bytes.contentEquals(offlineOnly.imageBytes(offlinePageUrl, emptyMap())))

            // Verify OfflineFirstMediaSourceSession serves ch:1 locally (0 new network calls) and falls back for ch:2.
            val beforeContentCalls = networkContentCalls
            val beforeImageCalls = networkImageCalls
            val offlineFirst = OfflineFirstMediaSourceSession(liveSession, "src:demo.plugin", observed)
            val servedCh1 = offlineFirst.source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA, item = item, chapter = ch1))
            assertEquals(1, pageReads)
            val servedPageUrl = assertNotNull(servedCh1.content?.images?.single()?.imageUrl)
            assertTrue(page0Bytes.contentEquals(offlineFirst.imageBytes(servedPageUrl, emptyMap())))
            assertEquals(beforeContentCalls, networkContentCalls)
            assertEquals(beforeImageCalls, networkImageCalls)
            assertEquals(2, pageReads)

            // Undownloaded chapter ch:2 falls back to live session.
            val servedCh2 = offlineFirst.source.execute(PluginOperation(PluginOperationKind.CONTENT, MediaKind.MANGA, item = item, chapter = ch2))
            assertEquals("https://cdn.example/ch2/0.png", servedCh2.content?.images?.single()?.imageUrl)
            assertEquals(beforeContentCalls + 1, networkContentCalls)

            // A mixed batch must keep its first occurrence and preserve FIFO while a chapter runs.
            requestedChapters.clear()
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession))
            testScheduler.runCurrent()
            manager.cancel(workKey, ch1.id)
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1), liveSession))
            testScheduler.runCurrent()
            val mixed = listOf(0 to ch1, 1 to ch2, 2 to ch2)
            assertEquals(1, manager.enqueue(workKey, "Demo", item, mixed, liveSession))
            assertEquals(0, manager.enqueue(workKey, "Demo", item, mixed, liveSession))
            testScheduler.advanceUntilIdle()
            assertEquals(listOf<String?>("ch:1", "ch:2"), requestedChapters)
            assertEquals(0, manager.queueState.value.activeCount)
        } finally {
            manager.close()
        }
    }
}
