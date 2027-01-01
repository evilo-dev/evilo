@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.feature.reader.PluginSessionClosedException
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
            val offlineFirst = OfflineFirstMediaSourceSession.wrap(liveSession, "src:demo.plugin", observed)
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

    @Test
    fun retainedSessionLeaseSurvivesBrowserSessionCloseAndFetchesCoverOnce() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "b".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "work:lease")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Lease Manga", "https://provider.example/work/lease", coverUrl = "https://cdn.example/cover.png")
        val ch1 = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val ch2 = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/ch2", number = 2.0)
        val ch3 = MediaChapter(mediaId, "ch3", "Chapter 3", "https://provider.example/ch3", number = 3.0)
        val coverBytes = byteArrayOf(1, 2, 3, 4)

        var coverFetchCount = 0
        var browserClosed = false
        var retainCount = 0
        var retainedLeaseCloseCount = 0

        fun fakeSession(isClosed: () -> Boolean, onClose: () -> Unit): MediaSourceSession = object : MediaSourceSession {
            override val verifiedPublisherId: String = publisher
            override val source: MediaSource = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    if (isClosed()) throw PluginSessionClosedException()
                    kotlinx.coroutines.delay(50)
                    if (isClosed()) throw PluginSessionClosedException()
                    val cid = operation.chapter?.id ?: error("Missing chapter")
                    return PluginResult(content = MediaContent(images = listOf(Page(0, "https://cdn.example/$cid/0.png"))))
                }
                override suspend fun close() = onClose()
            }
            override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest {
                if (isClosed()) throw PluginSessionClosedException()
                return SourceRequest(url = url, headers = headers)
            }
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
                if (isClosed()) throw PluginSessionClosedException()
                return if (url == "https://cdn.example/cover.png") {
                    coverFetchCount++
                    coverBytes
                } else {
                    byteArrayOf(42)
                }
            }
            override fun externalStreamUrl(stream: MediaStream): String = stream.url
            override suspend fun close() = onClose()
        }

        val browserSession = fakeSession(isClosed = { browserClosed }, onClose = { browserClosed = true })

        try {
            // 1. Retained lease outlives browserSession.close() and closes once after all chapters complete.
            val added = manager.enqueue(
                workKey = workKey,
                pluginName = "Demo",
                item = item,
                chapters = listOf(0 to ch1, 1 to ch2),
                session = browserSession,
                retainSession = {
                    retainCount++
                    var leaseClosed = false
                    fakeSession(
                        isClosed = { leaseClosed },
                        onClose = {
                            if (!leaseClosed) {
                                leaseClosed = true
                                retainedLeaseCloseCount++
                            }
                        },
                    )
                },
            )
            assertEquals(2, added)
            assertEquals(1, retainCount)

            // Simulate user navigating away from MediaDetails immediately after enqueuing.
            browserSession.close()
            assertTrue(browserClosed)

            testScheduler.advanceUntilIdle()
            assertEquals(setOf("ch1", "ch2"), store.downloadedChapterIds(workKey).first())
            assertEquals(1, retainedLeaseCloseCount, "Retained batch lease must close exactly once after finishing")
            assertEquals(1, coverFetchCount, "Cover must be downloaded only once for a multi-chapter work")
            assertTrue(coverBytes.contentEquals(assertNotNull(store.work(workKey)).coverBytes))
            assertTrue(coverBytes.contentEquals(store.cover(workKey)))
            assertTrue(store.works().first().single().coverBytes == null)

            // 2. Enqueueing when retainSession throws leaves queue untouched and returns 0.
            assertEquals(
                0,
                manager.enqueue(
                    workKey = workKey,
                    pluginName = "Demo",
                    item = item,
                    chapters = listOf(2 to ch3),
                    session = browserSession,
                    retainSession = { throw PluginSessionClosedException() },
                ),
            )
            assertEquals(0, manager.queueState.value.activeCount)

            // 3. Cancelling a queued batch before execution still releases its retained lease.
            val cancelledCount = manager.enqueue(
                workKey = workKey,
                pluginName = "Demo",
                item = item,
                chapters = listOf(2 to ch3),
                session = browserSession,
                retainSession = {
                    retainCount++
                    var leaseClosed = false
                    fakeSession(
                        isClosed = { leaseClosed },
                        onClose = {
                            if (!leaseClosed) {
                                leaseClosed = true
                                retainedLeaseCloseCount++
                            }
                        },
                    )
                },
            )
            assertEquals(1, cancelledCount)
            assertEquals(2, retainCount)
            manager.cancel(workKey, ch3.id)
            testScheduler.advanceUntilIdle()
            assertEquals(2, retainedLeaseCloseCount, "Cancelled queued task must release its retained lease")

            // 4. Closing manager while a chapter is actively downloading releases the retained lease.
            val activeAdded = manager.enqueue(
                workKey = workKey,
                pluginName = "Demo",
                item = item,
                chapters = listOf(2 to ch3),
                session = browserSession,
                retainSession = {
                    retainCount++
                    var leaseClosed = false
                    fakeSession(
                        isClosed = { leaseClosed },
                        onClose = {
                            if (!leaseClosed) {
                                leaseClosed = true
                                retainedLeaseCloseCount++
                            }
                        },
                    )
                },
            )
            assertEquals(1, activeAdded)
            assertEquals(3, retainCount)
            testScheduler.runCurrent()
            manager.close()
            assertEquals(3, retainedLeaseCloseCount, "Closing manager must release active retained leases")
        } finally {
            manager.close()
        }
    }

    @Test
    fun cancelAllReleasesAllLeasesAndRetryRequeuesFailedOrCancelledChapters() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "c".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "work:retry")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Retry Manga", "https://provider.example/work/retry")
        val ch1 = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val ch2 = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/ch2", number = 2.0)

        var failCh1Once = true
        var sessionAvailable = true
        var leaseClosedCount = 0

        fun buildSession(): MediaSourceSession {
            var closed = false
            return object : MediaSourceSession {
                override val verifiedPublisherId: String = publisher
                override val source: MediaSource = object : MediaSource {
                    override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                    override suspend fun execute(operation: PluginOperation): PluginResult {
                        kotlinx.coroutines.delay(50)
                        val cid = operation.chapter?.id ?: error("Missing chapter")
                        if (cid == "ch1" && failCh1Once) {
                            failCh1Once = false
                            error("Transient network drop")
                        }
                        return PluginResult(content = MediaContent(images = listOf(Page(0, "https://cdn.example/$cid/0.png"))))
                    }
                    override suspend fun close() {
                        if (!closed) {
                            closed = true
                            leaseClosedCount++
                        }
                    }
                }
                override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url = url, headers = headers)
                override suspend fun imageBytes(url: String, headers: Map<String, String>) = byteArrayOf(1, 2, 3)
                override fun externalStreamUrl(stream: MediaStream) = stream.url
                override suspend fun close() = source.close()
            }
        }

        val fallbackSession = buildSession()
        val retain: () -> MediaSourceSession = {
            if (!sessionAvailable) throw PluginSessionClosedException()
            buildSession()
        }

        try {
            // 1. Enqueue 2 chapters, start ch1, then cancelAll -> cancels both & releases retained lease.
            assertEquals(2, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1, 1 to ch2), fallbackSession, retain))
            testScheduler.runCurrent()
            assertEquals(2, manager.cancelAll())
            assertEquals(0, manager.queueState.value.activeCount)
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.CANCELLED && it.canRetry })
            testScheduler.advanceUntilIdle()
            assertEquals(1, leaseClosedCount, "cancelAll must release the retained batch lease once active job finishes.")

            // 2. Retry ch1 -> fails first time (canRetry stays true), retry again -> completes (canRetry becomes false).
            assertTrue(manager.retry(workKey, ch1.id))
            testScheduler.advanceUntilIdle()
            val failedTask = manager.queueState.value.tasks.single { it.chapterId == ch1.id }
            assertEquals(OfflineDownloadStatus.FAILED, failedTask.status)
            assertTrue(failedTask.canRetry)
            assertEquals(2, leaseClosedCount)

            assertTrue(manager.retry(workKey, ch1.id))
            testScheduler.advanceUntilIdle()
            val completedTask = manager.queueState.value.tasks.single { it.chapterId == ch1.id }
            assertEquals(OfflineDownloadStatus.COMPLETED, completedTask.status)
            assertEquals(false, completedTask.canRetry)
            assertEquals(setOf("ch1"), store.downloadedChapterIds(workKey).first())
            assertEquals(3, leaseClosedCount)

            // 3. When underlying session is gone, retrying ch2 returns false and clears canRetry.
            sessionAvailable = false
            assertEquals(false, manager.retry(workKey, ch2.id))
            val staleTask = manager.queueState.value.tasks.single { it.chapterId == ch2.id }
            assertEquals(false, staleTask.canRetry)
        } finally {
            manager.close()
        }
    }
}
