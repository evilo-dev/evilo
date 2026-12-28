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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

class OfflineDownloadPauseTest {
    @Test
    fun pausingActiveDownloadPreservesCompletedPagesAndResumeFetchesOnlyRemainingPages() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "a".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "pause:work")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Pause Manga", "https://provider.example/work")
        val chapter = MediaChapter(mediaId, "ch:1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val session = GatedSession(publisher, pageCount = 3)
        try {
            assertEquals(1, manager.enqueue(workKey, "Demo", item, listOf(0 to chapter), session))
            advanceUntilIdle()
            assertTrue(session.secondPageStarted.isCompleted, "Page 1 request must be in flight before pausing.")
            assertEquals(1, session.contentCalls)
            assertEquals(listOf("https://cdn.example/0.png", "https://cdn.example/1.png"), session.pageRequests)

            assertTrue(manager.pause(workKey, chapter.id))
            val paused = manager.queueState.value.tasks.single()
            assertEquals(OfflineDownloadStatus.PAUSED, paused.status)
            assertEquals(1, paused.completedPages)
            assertEquals(3, paused.totalPages)
            assertEquals(null, paused.error)
            assertFalse(paused.isActive)
            assertEquals(0, manager.queueState.value.activeCount)
            assertEquals(1, manager.queueState.value.pausedCount)
            assertTrue(store.downloadedChapterIds(workKey).first().isEmpty())
            val saved = store.pausedDownloads().single()
            assertEquals(workKey, saved.workKey)
            assertEquals(chapter.id, saved.chapter.id)
            assertEquals(1, saved.completedPages)
            assertEquals(3, saved.totalPages)
            assertEquals(1, session.contentCalls)
            assertEquals(2, session.pageRequests.size, "Paused download must not issue further page requests.")
            advanceUntilIdle()
            assertEquals(2, session.pageRequests.size, "Paused download must stay idle.")

            assertTrue(manager.resume(workKey, chapter.id))
            advanceUntilIdle()
            val completed = manager.queueState.value.tasks.single { it.chapterId == chapter.id }
            assertEquals(OfflineDownloadStatus.COMPLETED, completed.status, completed.error)
            assertEquals(3, completed.completedPages)
            assertEquals(3, completed.totalPages)
            assertEquals(1, session.contentCalls, "Resume must reuse the already fetched chapter content.")
            assertEquals(1, session.pageRequests.count { it.endsWith("/0.png") }, "Completed page 0 must not be requested again.")
            assertEquals(2, session.pageRequests.count { it.endsWith("/1.png") }, "Cancelled page 1 is fetched on resume.")
            assertEquals(1, session.pageRequests.count { it.endsWith("/2.png") })
            assertTrue(store.pausedDownloads().isEmpty())
            val content = assertNotNull(store.chapterContent(workKey, chapter.id))
            assertEquals(listOf(0, 1, 2), content.pageIndices)
            assertTrue(byteArrayOf(0).contentEquals(store.pageBytes(workKey, chapter.id, 0)))
            assertTrue(byteArrayOf(1).contentEquals(store.pageBytes(workKey, chapter.id, 1)))
            assertTrue(byteArrayOf(2).contentEquals(store.pageBytes(workKey, chapter.id, 2)))
        } finally {
            manager.close()
        }
    }

    @Test
    fun pausingQueuedTaskSkipsItUntilResumeAndClearFinishedKeepsPausedTasks() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "b".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "queued-pause")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Queued Pause", "https://provider.example/work")
        val ch1 = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val ch2 = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/ch2", number = 2.0)
        val session = GatedSession(publisher, pageCount = 1, blockFirstContent = true)
        try {
            assertEquals(2, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1, 1 to ch2), session))
            advanceUntilIdle()
            assertEquals(listOf("ch1"), session.contentRequests)

            assertTrue(manager.pause(workKey, ch2.id))
            assertEquals(OfflineDownloadStatus.PAUSED, manager.queueState.value.tasks.single { it.chapterId == ch2.id }.status)
            val saved = store.pausedDownloads().single()
            assertEquals(ch2.id, saved.chapter.id)
            assertEquals(0, saved.completedPages)
            assertEquals(0, saved.totalPages)

            session.firstContentGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("ch1"), session.contentRequests, "Paused queued task must be skipped by the worker.")
            assertEquals(OfflineDownloadStatus.COMPLETED,
                manager.queueState.value.tasks.single { it.chapterId == ch1.id }.status)
            assertEquals(OfflineDownloadStatus.PAUSED,
                manager.queueState.value.tasks.single { it.chapterId == ch2.id }.status)
            assertEquals(0, manager.queueState.value.activeCount)
            assertEquals(1, manager.queueState.value.pausedCount)

            manager.clearFinished()
            assertEquals(listOf(ch2.id), manager.queueState.value.tasks.map { it.chapterId },
                "Clear finished must retain paused tasks for resume.")

            assertTrue(manager.resume(workKey, ch2.id))
            advanceUntilIdle()
            assertEquals(listOf("ch1", "ch2"), session.contentRequests)
            assertEquals(OfflineDownloadStatus.COMPLETED,
                manager.queueState.value.tasks.single { it.chapterId == ch2.id }.status)
            assertTrue(store.pausedDownloads().isEmpty())
            assertEquals(setOf("ch1", "ch2"), store.downloadedChapterIds(workKey).first())
        } finally {
            manager.close()
        }
    }

    @Test
    fun restartRestoresPausedTaskWithoutStartingRequestsAndRequiresLiveSessionToResume() = runTest {
        val store = MemoryOfflineDownloadStore()
        val publisher = "c".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "restart-pause")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Restart Pause", "https://provider.example/work")
        val chapter = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val firstManager = OfflineDownloadManager(store, this)
        val firstSession = GatedSession(publisher, pageCount = 3)
        try {
            assertEquals(1, firstManager.enqueue(workKey, "Demo", item, listOf(0 to chapter), firstSession))
            advanceUntilIdle()
            assertTrue(firstSession.secondPageStarted.isCompleted)
            assertTrue(firstManager.pause(workKey, chapter.id))
            assertEquals(1, store.pausedDownloads().single().completedPages)
        } finally {
            firstManager.close()
        }
        val requestsBeforeRestart = firstSession.pageRequests.size
        val restoredSession = GatedSession(publisher, pageCount = 3)
        val restarted = OfflineDownloadManager(store, this)
        try {
            advanceUntilIdle()
            val restored = restarted.queueState.value.tasks.single()
            assertEquals(OfflineDownloadStatus.PAUSED, restored.status)
            assertEquals(1, restored.completedPages)
            assertEquals(3, restored.totalPages)
            assertEquals(item.title, restored.workTitle)
            assertEquals(chapter.title, restored.chapterTitle)
            assertEquals(0, restarted.queueState.value.activeCount)
            assertEquals(1, restarted.queueState.value.pausedCount)
            assertEquals(requestsBeforeRestart, firstSession.pageRequests.size)
            assertEquals(0, restoredSession.pageRequests.size)

            assertFalse(restarted.resume(workKey, chapter.id),
                "A restored paused task has no live session and must not auto-resume or start requests.")
            advanceUntilIdle()
            assertEquals(OfflineDownloadStatus.PAUSED, restarted.queueState.value.tasks.single().status)
            assertEquals(requestsBeforeRestart, firstSession.pageRequests.size)
            assertEquals(0, restoredSession.pageRequests.size)
        } finally {
            restarted.close()
        }
        assertEquals(1, store.pausedDownloads().size)
    }

    @Test
    fun cancelAndCancelAllClearPausedTasksAndTheirPersistedRows() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "d".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "cancel-pause")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Cancel Pause", "https://provider.example/work")
        val ch1 = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val ch2 = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/ch2", number = 2.0)
        val ch3 = MediaChapter(mediaId, "ch3", "Chapter 3", "https://provider.example/ch3", number = 3.0)
        val session = GatedSession(publisher, pageCount = 1, blockFirstContent = true)
        try {
            assertEquals(3, manager.enqueue(workKey, "Demo", item, listOf(0 to ch1, 1 to ch2, 2 to ch3), session))
            advanceUntilIdle()
            assertTrue(manager.pause(workKey, ch1.id))
            advanceUntilIdle()
            assertTrue(manager.pause(workKey, ch2.id))
            assertTrue(manager.pause(workKey, ch3.id))
            assertEquals(3, store.pausedDownloads().size)
            assertEquals(3, manager.queueState.value.pausedCount)

            manager.cancel(workKey, ch1.id)
            assertEquals(OfflineDownloadStatus.CANCELLED,
                manager.queueState.value.tasks.single { it.chapterId == ch1.id }.status)
            assertEquals(setOf(ch2.id, ch3.id), store.pausedDownloads().map { it.chapter.id }.toSet())

            assertEquals(2, manager.cancelAll())
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.CANCELLED })
            assertEquals(0, manager.queueState.value.pausedCount)
            assertTrue(store.pausedDownloads().isEmpty())

            manager.clearFinished()
            assertTrue(manager.queueState.value.tasks.isEmpty())
        } finally {
            manager.close()
        }
    }

    @Test
    fun storeDeletesPausedRecordsWhenChapterWorkOrAllDownloadsAreRemoved() = runTest {
        val store = MemoryOfflineDownloadStore()
        val publisher = "f".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "store-paused")
        val key = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Store Paused", "https://example.invalid/store")
        val chapter = MediaChapter(mediaId, "ch1", "Chapter 1", "https://example.invalid/1", number = 1.0)
        val paused = OfflinePausedDownload(key, "Demo", item, chapter, 0, completedPages = 1, totalPages = 2)
        store.savePausedDownload(paused)
        assertEquals(listOf(paused), store.pausedDownloads())
        store.deleteChapter(key, chapter.id)
        assertTrue(store.pausedDownloads().isEmpty())

        store.savePausedDownload(paused)
        store.deleteWork(key)
        assertTrue(store.pausedDownloads().isEmpty())

        store.savePausedDownload(paused)
        store.clearAll()
        assertTrue(store.pausedDownloads().isEmpty())

        store.savePausedDownload(paused)
        store.saveChapter(key, "Demo", item, chapter, 0, null, emptyList())
        assertTrue(store.pausedDownloads().isEmpty())
        assertFailsWith<IllegalArgumentException> {
            store.savePausedDownload(paused.copy(chapterIndex = -1))
        }
    }

    @Test
    fun pauseAllAndResumeAllPreserveProgressQueueOrderAndPersist() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "1".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "pause-all")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Pause All Manga", "https://provider.example/work")
        val chapters = (1..3).map { index ->
            MediaChapter(mediaId, "ch$index", "Chapter $index", "https://provider.example/ch$index", number = index.toDouble())
        }
        val session = GatedSession(publisher, pageCount = 2)
        try {
            assertEquals(3, manager.enqueue(workKey, "Demo", item, chapters.mapIndexed { index, chapter -> index to chapter }, session))
            advanceUntilIdle()
            assertTrue(session.secondPageStarted.isCompleted, "The first chapter must be downloading before Pause all.")
            assertEquals(2, session.pageRequests.size)

            assertEquals(3, manager.pauseAll(), "Pause all must pause the active and queued tasks.")
            val stalled = manager.queueState.value
            assertEquals(0, stalled.activeCount)
            assertEquals(3, stalled.pausedCount)
            assertTrue(stalled.tasks.all { it.status == OfflineDownloadStatus.PAUSED && it.error == null })
            val pausedFirst = stalled.tasks.single { it.chapterId == "ch1" }
            assertEquals(1, pausedFirst.completedPages)
            assertEquals(2, pausedFirst.totalPages)
            val saved = store.pausedDownloads().associateBy { it.chapter.id }
            assertEquals(setOf("ch1", "ch2", "ch3"), saved.keys)
            assertEquals(1, saved.getValue("ch1").completedPages)
            assertEquals(2, saved.getValue("ch1").totalPages)
            assertEquals(2, session.pageRequests.size, "Pause all must stop the cancelled transfer immediately.")
            advanceUntilIdle()
            assertEquals(2, session.pageRequests.size, "Paused tasks must not issue further requests.")

            manager.clearFinished()
            assertEquals(setOf("ch1", "ch2", "ch3"), manager.queueState.value.tasks.map { it.chapterId }.toSet(),
                "Clear finished must retain every paused task.")
            val queueOrder = manager.queueState.value.tasks.map { it.chapterId }
            assertEquals(3, manager.resumeAll())
            advanceUntilIdle()
            val completed = manager.queueState.value
            assertEquals(0, completed.pausedCount)
            assertTrue(completed.tasks.all { it.status == OfflineDownloadStatus.COMPLETED && it.error == null })
            assertEquals(setOf("ch1", "ch2", "ch3"), store.downloadedChapterIds(workKey).first())
            assertTrue(store.pausedDownloads().isEmpty())
            assertEquals(listOf("ch3", "ch2", "ch1"), queueOrder,
                "Paused tasks preserve their queue order.")
            assertEquals(listOf("ch1", "ch3", "ch2"), session.contentRequests,
                "Resume all must follow queue order and reuse the first chapter's fetched content.")
            assertEquals(3, session.pageRequests.count { it.endsWith("/0.png") },
                "Completed pages must not be requested again after resume.")
            assertEquals(4, session.pageRequests.count { it.endsWith("/1.png") },
                "Each resumed task fetches only its remaining page.")
            listOf("ch1", "ch2", "ch3").forEach { id ->
                assertEquals(listOf(0, 1), store.chapterContent(workKey, id)?.pageIndices)
            }
        } finally {
            manager.close()
        }
    }

    @Test
    fun resumeAllSkipsRestoredPausedTasksWithoutLiveSessionsWhileResumingAvailableTasks() = runTest {
        val store = MemoryOfflineDownloadStore()
        val publisher = "2".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "resume-all-mixed")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Mixed Session Manga", "https://provider.example/work")
        val first = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/ch1", number = 1.0)
        val second = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/ch2", number = 2.0)
        val firstManager = OfflineDownloadManager(store, this)
        val firstSession = GatedSession(publisher, pageCount = 2)
        try {
            assertEquals(1, firstManager.enqueue(workKey, "Demo", item, listOf(0 to first), firstSession))
            advanceUntilIdle()
            assertTrue(firstSession.secondPageStarted.isCompleted)
            assertEquals(1, firstManager.pauseAll())
            assertEquals(1, store.pausedDownloads().single().completedPages)
        } finally {
            firstManager.close()
        }
        val requestsBeforeRestart = firstSession.pageRequests.size
        val restarted = OfflineDownloadManager(store, this)
        val secondSession = GatedSession(publisher, pageCount = 2)
        try {
            advanceUntilIdle()
            assertEquals(OfflineDownloadStatus.PAUSED, restarted.queueState.value.tasks.single().status)
            assertEquals(0, restarted.resumeAll(), "A restored task without a live session must stay paused.")
            assertEquals(OfflineDownloadStatus.PAUSED, restarted.queueState.value.tasks.single().status)
            assertEquals(0, restarted.queueState.value.activeCount)
            assertEquals(1, store.pausedDownloads().size)

            assertEquals(1, restarted.enqueue(workKey, "Demo", item, listOf(1 to second), secondSession))
            advanceUntilIdle()
            assertTrue(secondSession.secondPageStarted.isCompleted)
            assertEquals(1, restarted.pauseAll(), "Pause all must only transition the live active task.")
            assertEquals(2, restarted.queueState.value.pausedCount)
            assertEquals(1, restarted.resumeAll(), "Only the task with a live session can resume.")
            advanceUntilIdle()
            assertEquals(OfflineDownloadStatus.COMPLETED,
                restarted.queueState.value.tasks.single { it.chapterId == "ch2" }.status)
            assertEquals(OfflineDownloadStatus.PAUSED,
                restarted.queueState.value.tasks.single { it.chapterId == "ch1" }.status)
            assertEquals(listOf("ch1"), store.pausedDownloads().map { it.chapter.id })
            assertEquals(setOf("ch2"), store.downloadedChapterIds(workKey).first())
            assertEquals(requestsBeforeRestart, firstSession.pageRequests.size)
            assertEquals(0, restarted.resumeAll(), "A task without a live session must remain non-resumable.")
            assertTrue(store.pausedDownloads().any { it.chapter.id == "ch1" })
        } finally {
            restarted.close()
        }
    }

    @Test
    fun pauseAllInteractsWithSinglePauseCancelAndClearFinished() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "3".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "pause-all-mix")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Pause Mix Manga", "https://provider.example/work")
        val chapters = (1..3).map { index ->
            MediaChapter(mediaId, "ch$index", "Chapter $index", "https://provider.example/ch$index", number = index.toDouble())
        }
        val session = GatedSession(publisher, pageCount = 2)
        try {
            assertEquals(3, manager.enqueue(workKey, "Demo", item, chapters.mapIndexed { index, chapter -> index to chapter }, session))
            advanceUntilIdle()
            val queuedThird = manager.queueState.value.tasks.first { it.chapterId == "ch3" }
            assertEquals(OfflineDownloadStatus.QUEUED, queuedThird.status)
            assertTrue(manager.pause(workKey, "ch3"))
            assertEquals(1, manager.queueState.value.pausedCount)

            assertEquals(2, manager.pauseAll(), "Pause all must leave already paused tasks untouched and pause the rest.")
            assertEquals(3, manager.queueState.value.pausedCount)
            assertEquals(3, store.pausedDownloads().size)

            manager.cancel(workKey, "ch2")
            assertEquals(OfflineDownloadStatus.CANCELLED,
                manager.queueState.value.tasks.single { it.chapterId == "ch2" }.status)
            assertEquals(setOf("ch1", "ch3"), store.pausedDownloads().map { it.chapter.id }.toSet())

            manager.clearFinished()
            assertEquals(setOf("ch1", "ch3"), manager.queueState.value.tasks.map { it.chapterId }.toSet())
            assertEquals(2, manager.resumeAll())
            advanceUntilIdle()
            assertEquals(setOf("ch1", "ch3"), store.downloadedChapterIds(workKey).first())
            assertTrue(store.pausedDownloads().isEmpty())
            assertEquals(setOf("ch1", "ch3"), manager.queueState.value.tasks.map { it.chapterId }.toSet())
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.COMPLETED })
        } finally {
            manager.close()
        }
    }

    @Test
    fun retryAllRequeuesRetryableFailedAndCancelledTasks() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "4".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "retry-all")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Retry Manga", "https://provider.example/retry")
        val chapters = (1..3).map { index ->
            MediaChapter(mediaId, "ch$index", "Chapter $index", "https://provider.example/$index", number = index.toDouble())
        }
        val session = FailingSession(publisher)
        try {
            assertEquals(3, manager.enqueue(workKey, "Demo", item, chapters.mapIndexed { index, chapter -> index to chapter }, session))
            advanceUntilIdle()
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.FAILED })
            assertEquals(3, session.contentCalls, "The first pass must attempt each failed chapter once.")

            assertEquals(3, manager.retryAll())
            val requeued = manager.queueState.value.tasks
            assertEquals(3, requeued.size)
            assertTrue(requeued.all { it.isActive }, "Every retryable failed task must return to the queue.")
            advanceUntilIdle()
            assertTrue(session.contentCalls > 3, "Retry all must retry every failed task again.")
        } finally {
            manager.close()
        }
    }

    @Test
    fun retryAllLeavesPausedAndCompletedTasksUntouched() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, this)
        val publisher = "5".repeat(64)
        val mediaId = MediaId("demo.plugin", MediaKind.MANGA, "retry-skip")
        val workKey = MediaLibraryWorkKey("src", mediaId, publisher)
        val item = MediaItem(mediaId, "Skip Manga", "https://provider.example/skip")
        val completed = MediaChapter(mediaId, "ch1", "Chapter 1", "https://provider.example/1", number = 1.0)
        val paused = MediaChapter(mediaId, "ch2", "Chapter 2", "https://provider.example/2", number = 2.0)
        val session = GatedSession(publisher, pageCount = 1)
        try {
            assertEquals(2, manager.enqueue(workKey, "Demo", item, listOf(0 to completed, 1 to paused), session))
            advanceUntilIdle()
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.COMPLETED })
            assertEquals(0, manager.retryAll())
            assertTrue(manager.queueState.value.tasks.all { it.status == OfflineDownloadStatus.COMPLETED })

            manager.clearFinished()
            assertTrue(manager.queueState.value.tasks.isEmpty())
            val fresh = OfflineDownloadManager(store, this)
            try {
                assertEquals(1, fresh.enqueue(workKey, "Demo", item, listOf(0 to paused), session))
                assertTrue(fresh.pauseAll() >= 1, "Pause all must park a queued task before its worker starts.")
                val pausedState = fresh.queueState.value.tasks
                assertTrue(pausedState.all { it.status == OfflineDownloadStatus.PAUSED })
                assertEquals(0, fresh.retryAll(), "Paused tasks are not retryable from the queue.")
                assertTrue(fresh.queueState.value.tasks.all { it.status == OfflineDownloadStatus.PAUSED })
                assertEquals(1, store.pausedDownloads().size)
            } finally {
                fresh.close()
            }
        } finally {
            manager.close()
        }
    }


    private class FailingSession(private val publisher: String) : MediaSourceSession {
        var contentCalls = 0
            private set
        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult {
                contentCalls++
                throw IllegalStateException("Network failed")
            }
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) =
            SourceRequest(url = url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }

    private class GatedSession(
        private val publisher: String,
        private val pageCount: Int,
        private val blockFirstContent: Boolean = false,
    ) : MediaSourceSession {
        val contentRequests = mutableListOf<String>()
        val pageRequests = mutableListOf<String>()
        val firstContentGate = CompletableDeferred<Unit>()
        val secondPageStarted = CompletableDeferred<Unit>()
        var contentCalls = 0
            private set
        private var heldSecondPage = false

        override val verifiedPublisherId: String = publisher
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))

            override suspend fun execute(operation: PluginOperation): PluginResult {
                if (operation.operation != PluginOperationKind.CONTENT) return PluginResult()
                val cid = operation.chapter?.id ?: error("Missing chapter")
                contentCalls++
                contentRequests += cid
                if (blockFirstContent) firstContentGate.await()
                return PluginResult(content = MediaContent(images = List(pageCount) { index ->
                    Page(index, "https://cdn.example/$index.png")
                }))
            }

            override suspend fun close() = Unit
        }

        override fun approveImageRequest(url: String, headers: Map<String, String>) =
            SourceRequest(url = url, headers = headers)

        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
            pageRequests += url
            val index = url.substringAfterLast('/').substringBefore('.').toIntOrNull()
                ?: error("Unexpected image request: $url")
            if (index == 1 && !heldSecondPage) {
                heldSecondPage = true
                secondPageStarted.complete(Unit)
                awaitCancellation()
            }
            return byteArrayOf(index.toByte())
        }

        override fun externalStreamUrl(stream: MediaStream): String = stream.url
        override suspend fun close() = Unit
    }
}
