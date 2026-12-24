package crow.evilo.feature.settings

import crow.evilo.feature.downloads.OfflineDownloadedWork
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals

class DataSettingsSummaryTest {
    @Test
    fun summarizeOfflineStorageTotalsWorksBytesAndActiveCount() {
        assertEquals(OfflineStorageOverview(0, 0L, 0), summarizeOfflineStorage(emptyList(), activeDownloads = -2))

        val pub = "a".repeat(64)
        val id1 = MediaId("p1", MediaKind.MANGA, "w1")
        val id2 = MediaId("p1", MediaKind.NOVEL, "w2")
        val works = listOf(
            OfflineDownloadedWork(
                workKey = MediaLibraryWorkKey("src", id1, pub),
                kind = MediaKind.MANGA,
                pluginId = "p1",
                pluginName = "Demo",
                title = "Manga 1",
                authors = emptyList(),
                item = MediaItem(id1, "Manga 1", "https://example.invalid/1"),
                chapterCount = 3,
                totalBytes = 2_000_000L,
                updatedAtEpochMillis = 100L,
            ),
            OfflineDownloadedWork(
                workKey = MediaLibraryWorkKey("src", id2, pub),
                kind = MediaKind.NOVEL,
                pluginId = "p1",
                pluginName = "Demo",
                title = "Novel 2",
                authors = emptyList(),
                item = MediaItem(id2, "Novel 2", "https://example.invalid/2"),
                chapterCount = 5,
                totalBytes = 500_000L,
                updatedAtEpochMillis = 200L,
            ),
        )
        assertEquals(OfflineStorageOverview(2, 2_500_000L, 4), summarizeOfflineStorage(works, activeDownloads = 4))
    }
}
