@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.library

import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ReaderWorkKey
import crow.evilo.feature.reader.ReaderWorkOverride
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Phase7LibraryDataTest {
    private val publisher = "a".repeat(64)
    private val mangaKey = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.MANGA, "m:1"), publisher)
    private val novelKey = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.NOVEL, "n:1"), publisher)
    private val manga = MediaLibraryWorkSnapshot(mangaKey, "Manga One", listOf("Author A"))
    private val novel = MediaLibraryWorkSnapshot(novelKey, "Novel One", listOf("Author B"))

    @Test
    fun bookshelfCategoriesFilterFavoritesAndPreserveWorksOnCategoryDelete() = runTest {
        val store = MemoryMediaLibraryStore()
        store.setFavorite(manga, true)
        store.setFavorite(novel, true)

        val action = store.createCategory("Action")
        val sciFi = store.createCategory("Sci-Fi")
        assertEquals(listOf("Action", "Sci-Fi"), store.categories().first().map { it.name })

        store.renameCategory(action.id, "Adventure")
        assertEquals("Adventure", store.categories().first().first { it.id == action.id }.name)

        store.setFavoriteCategories(mangaKey, setOf(action.id, sciFi.id))
        assertEquals(setOf(action.id, sciFi.id), store.favoriteCategoryIds(mangaKey).first())
        assertEquals(listOf(mangaKey), store.favoritesInCategory(MediaKind.MANGA, action.id).first().map { it.work.key })
        assertTrue(store.favoritesInCategory(MediaKind.NOVEL, action.id).first().isEmpty())

        store.deleteCategory(action.id)
        assertEquals(setOf(sciFi.id), store.favoriteCategoryIds(mangaKey).first())
        // Deleting a category does not unfavorite the work.
        assertEquals(1, store.favorites(MediaKind.MANGA).first().size)

        // Unfavoriting removes category assignments.
        store.removeFavorite(mangaKey)
        assertTrue(store.favoriteCategoryIds(mangaKey).first().isEmpty())
    }

    @Test
    fun readingStatsSummaryAggregatesDurationChaptersSessionsAndFourteenDayWindow() {
        val stats = listOf(
            DailyReadingStat("2026-12-18", MediaKind.MANGA, durationMillis = 120_000L, chaptersCompleted = 2, sessionsCount = 1, updatedAtEpochMillis = 1000L),
            DailyReadingStat("2026-12-19", MediaKind.MANGA, durationMillis = 60_000L, chaptersCompleted = 1, sessionsCount = 1, updatedAtEpochMillis = 2000L),
            DailyReadingStat("2026-12-19", MediaKind.NOVEL, durationMillis = 180_000L, chaptersCompleted = 3, sessionsCount = 2, updatedAtEpochMillis = 3000L),
        )
        val summary = summarizeReadingStats(stats, todayDay = "2026-12-19", recentDayCount = 14)
        assertEquals(360_000L, summary.totalDurationMillis)
        assertEquals(6, summary.totalChapters)
        assertEquals(4, summary.totalSessions)
        assertEquals(2, summary.activeDays)
        assertEquals(2, summary.byKind.size)
        assertEquals(14, summary.recentDays.size)
        assertEquals("2026-12-06", summary.recentDays.first().day)
        assertEquals("2026-12-19", summary.recentDays.last().day)
        assertEquals(240_000L, summary.recentDays.last().durationMillis)
    }

    @Test
    fun backupExportAndImportSupportsMergeIdempotencyReplaceAndValidation() = runTest {
        val sourceLibrary = MemoryMediaLibraryStore()
        val sourcePrefs = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val sourceReaderSettings = ReaderSettingsStore(sourcePrefs, this)
        val sourceSearchHistory = SearchHistoryStore(sourcePrefs, this)
        try {
            sourceLibrary.setFavorite(manga, true)
            val cat = sourceLibrary.createCategory("Favorites+")
            sourceLibrary.setFavoriteCategories(mangaKey, setOf(cat.id))
            sourceLibrary.writeReading(manga, MediaLibraryPosition("ch1", imageIndex = 3, updatedAtEpochMillis = 5000L))
            sourceLibrary.setBookmark(manga, MediaLibraryChapter("ch1", "Chapter 1"), true)
            sourceLibrary.recordReadingActivity("2026-12-19", MediaKind.MANGA, 90_000L, chaptersDelta = 2, sessionsDelta = 1, updatedAtEpochMillis = 6000L)
            sourcePrefs.setReaderSettings(ReaderSettings(textSizeSp = 22, ttsSpeechRatePercent = 135))
            sourcePrefs.replaceReaderWorkOverrides(listOf(ReaderWorkOverride(ReaderWorkKey("src", "plug", "MANGA:m:1"))))
            sourcePrefs.updateSearchHistories { listOf(SearchHistory(SearchHistoryScope.GlobalMedia, listOf("dragon"))) }

            val exporter = MediaLibraryBackupService(sourceLibrary, sourcePrefs, sourceReaderSettings, sourceSearchHistory)
            val json = exporter.exportJson()

            val targetLibrary = MemoryMediaLibraryStore()
            val targetPrefs = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
            val targetReaderSettings = ReaderSettingsStore(targetPrefs, this)
            val targetSearchHistory = SearchHistoryStore(targetPrefs, this)
            try {
                targetLibrary.setFavorite(novel, true)
                val importer = MediaLibraryBackupService(targetLibrary, targetPrefs, targetReaderSettings, targetSearchHistory)

                val before = targetLibrary.exportLibraryData()
                val settingsBefore = targetPrefs.readerSettings.first()
                val incomplete = listOf(
                    """{"exportedAtEpochMillis":1}""",
                    """{"schemaVersion":1,"exportedAtEpochMillis":1}""",
                    json.replace("\"favorites\"", "\"missingFavorites\""),
                    json.replace("\"schemaVersion\": 1,", ""),
                    json.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99"),
                )
                for (invalid in incomplete) {
                    assertFailsWith<IllegalArgumentException> {
                        importer.importJson(invalid, BackupRestoreMode.REPLACE)
                    }
                    assertEquals(before, targetLibrary.exportLibraryData())
                    assertEquals(settingsBefore, targetPrefs.readerSettings.first())
                }
                val preview = importer.prepareImport(json)
                assertEquals(1, preview.favorites)
                assertEquals(before, targetLibrary.exportLibraryData())

                // MERGE keeps existing novel and restores manga, categories, stats, and settings.
                val merge1 = importer.importJson(json, BackupRestoreMode.MERGE)
                assertEquals(1, merge1.library.favoritesImported)
                assertEquals(1, merge1.library.bookmarksImported)
                assertTrue(merge1.readerSettingsRestored)
                assertEquals(1, targetLibrary.favorites(MediaKind.MANGA).first().size)
                assertEquals(1, targetLibrary.favorites(MediaKind.NOVEL).first().size)
                assertEquals(135, targetPrefs.readerSettings.first().ttsSpeechRatePercent)
                assertEquals(90_000L, targetLibrary.readingStats().first().single().durationMillis)

                // Re-running MERGE is idempotent on stats (does not double duration).
                importer.importJson(json, BackupRestoreMode.MERGE)
                assertEquals(90_000L, targetLibrary.readingStats().first().single().durationMillis)

                // REPLACE clears novel that wasn't in backup.
                importer.restore(preview, BackupRestoreMode.REPLACE)
                assertEquals(1, targetLibrary.favorites(MediaKind.MANGA).first().size)
                assertTrue(targetLibrary.favorites(MediaKind.NOVEL).first().isEmpty())

                // Invalid schema version is rejected.
                val badSchema = json.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99")
                assertFailsWith<IllegalArgumentException> {
                    importer.importJson(badSchema, BackupRestoreMode.MERGE)
                }

                // Malformed JSON is rejected.
                assertFailsWith<Exception> {
                    importer.importJson("{not json", BackupRestoreMode.MERGE)
                }
            } finally {
                targetReaderSettings.close()
                targetSearchHistory.close()
            }
        } finally {
            sourceReaderSettings.close()
            sourceSearchHistory.close()
        }
    }
}
