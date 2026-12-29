package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadQueueFilterTest {
    private val workKey = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.MANGA, "work"), "a".repeat(64))

    private fun task(chapterId: String, status: OfflineDownloadStatus) = OfflineDownloadTask(
        workKey = workKey,
        workTitle = "Work",
        chapterId = chapterId,
        chapterTitle = "Chapter $chapterId",
        chapterIndex = chapterId.last().digitToIntOrNull() ?: 0,
        status = status,
    )

    @Test
    fun filterGroupsStatusesAndCountsMatchVisibleTasks() {
        val tasks = listOf(
            task("q1", OfflineDownloadStatus.QUEUED),
            task("d2", OfflineDownloadStatus.DOWNLOADING),
            task("p3", OfflineDownloadStatus.PAUSED),
            task("f4", OfflineDownloadStatus.FAILED),
            task("c5", OfflineDownloadStatus.CANCELLED),
            task("k6", OfflineDownloadStatus.COMPLETED),
        )
        assertEquals(tasks, filterDownloadQueueTasks(tasks, DownloadQueueFilter.ALL))
        assertEquals(listOf("q1", "d2"), filterDownloadQueueTasks(tasks, DownloadQueueFilter.ACTIVE).map { it.chapterId })
        assertEquals(listOf("p3"), filterDownloadQueueTasks(tasks, DownloadQueueFilter.PAUSED).map { it.chapterId })
        assertEquals(listOf("f4", "c5"),
            filterDownloadQueueTasks(tasks, DownloadQueueFilter.FAILED_OR_CANCELLED).map { it.chapterId })
        assertEquals(listOf("k6"), filterDownloadQueueTasks(tasks, DownloadQueueFilter.COMPLETED).map { it.chapterId })
        assertEquals(
            mapOf(
                DownloadQueueFilter.ALL to 6,
                DownloadQueueFilter.ACTIVE to 2,
                DownloadQueueFilter.PAUSED to 1,
                DownloadQueueFilter.FAILED_OR_CANCELLED to 2,
                DownloadQueueFilter.COMPLETED to 1,
            ),
            downloadQueueFilterCounts(tasks),
        )
        assertTrue(tasks[0].matchesDownloadQueueFilter(DownloadQueueFilter.ACTIVE))
        assertFalse(tasks[2].matchesDownloadQueueFilter(DownloadQueueFilter.ACTIVE))
        assertEquals(emptyList(), filterDownloadQueueTasks(emptyList(), DownloadQueueFilter.FAILED_OR_CANCELLED))
    }
}
