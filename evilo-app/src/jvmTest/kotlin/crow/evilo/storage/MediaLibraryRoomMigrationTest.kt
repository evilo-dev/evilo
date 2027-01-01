package crow.evilo.storage

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import crow.evilo.feature.downloads.OfflineChapterPage
import crow.evilo.feature.downloads.OfflinePausedDownload
import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.EviloBackupDocument
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryBookmark
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryReopenReference
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.reader.ReaderExperienceStore
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ReaderReadingProgress
import crow.evilo.search.SearchHistoryStore
import crow.evilo.feature.reader.ReaderWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath

class MediaLibraryRoomMigrationTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun backupExportWaitsForReaderWritesAndPersistsTheExportedRoomData() = runTest {
        val directory = Files.createTempDirectory("evilo-export-queue-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val base = Clock.System.now().toEpochMilliseconds().let { it - it % 60_000L }
        val expected = MediaLibraryPosition("live", imageIndex = 2, updatedAtEpochMillis = base + 2000L)
        val key = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "export"), "a".repeat(64))
        try {
            val database = open(path)
            val backend = database.library()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var snapshots = 0
            val delayed = object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) { entered.complete(Unit); release.await() }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
                override suspend fun exportLibraryData(): crow.evilo.feature.library.MediaLibraryExportData {
                    snapshots++
                    return backend.exportLibraryData()
                }
            }
            val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
            val reader = ReaderExperienceStore(preferences, this, library = delayed)
            val settings = ReaderSettingsStore(preferences, this)
            val histories = SearchHistoryStore(preferences, this)
            val clock = object : Clock { override fun now() = kotlin.time.Instant.fromEpochMilliseconds(base + 2500L) }
            val service = MediaLibraryBackupService(delayed, preferences, settings, histories, clock, experienceStore = reader)
            val work = MediaLibraryWorkSnapshot(key, "Export Work")
            try {
                assertNull(backend.position(key).first()) // Open Room before testing the blocked writer.
                reader.recordReading(work, "live", base + 1000L, imageIndex = 1)
                reader.recordReading(work, "live", base + 2000L, imageIndex = 2)
                reader.flushLibraryWrites()
                runCurrent()
                assertTrue(entered.isCompleted)
                val exporting = async { service.exportJson() }
                try {
                    runCurrent()
                    assertTrue(!exporting.isCompleted)
                    assertEquals(0, snapshots, "No Room snapshot may start before the queued reader write finishes.")
                    release.complete(Unit)
                    val document = Json.decodeFromString(EviloBackupDocument.serializer(), exporting.await())
                    assertEquals(1, snapshots)
                    assertEquals(2, document.positions.single().imageIndex)
                    assertEquals(base + 2000L, document.positions.single().updatedAtEpochMillis)
                    assertEquals(base + 2000L, document.history.single().readAtEpochMillis)
                    assertEquals(1000L, document.readingStats.single().durationMillis)
                } finally { release.complete(Unit); exporting.cancelAndJoin() }
                assertEquals(expected, backend.position(key).first())
                assertEquals(1000L, backend.readingStats().first().single().durationMillis)
            } finally {
                release.complete(Unit)
                reader.close()
                settings.close()
                histories.close()
                database.close()
            }
            val reopened = open(path)
            try {
                assertEquals(expected, reopened.library().position(key).first())
                assertEquals(base + 2000L, reopened.library().history().first().single().readAtEpochMillis)
                assertEquals(1000L, reopened.library().readingStats().first().single().durationMillis)
            } finally { reopened.close() }
        } finally { FileSystem.SYSTEM.deleteRecursively(directory) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun backupReplacementSerializesReaderWritesAndPersistsTheRestoredRoomData() = runTest {
        val directory = Files.createTempDirectory("evilo-replacement-queue-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val database = open(path)
        val backend = database.library()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayed = object : MediaLibraryStore by backend {
            override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                if (!release.isCompleted) {
                    entered.complete(Unit)
                    release.await()
                }
                backend.writeReading(work, position, readAtEpochMillis)
            }
        }
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val reader = ReaderExperienceStore(preferences, this, library = delayed)
        val settings = ReaderSettingsStore(preferences, this)
        val histories = SearchHistoryStore(preferences, this)
        val clock = object : Clock { override fun now() = kotlin.time.Instant.fromEpochMilliseconds(2500L) }
        val service = MediaLibraryBackupService(delayed, preferences, settings, histories, clock, experienceStore = reader)
        val key = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "replacement"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Restored Work")
        val restored = MediaLibraryPosition("restored", imageIndex = 7, updatedAtEpochMillis = 500L)
        try {
            backend.writeReading(work, restored)
            backend.recordReadingActivity("2026-12-01", MediaKind.MANGA, 100L, updatedAtEpochMillis = 500L)
            val prepared = service.prepareImport(service.exportJson())
            reader.recordReading(work, "live", 1000L, imageIndex = 1)
            reader.recordReading(work, "live", 2000L, imageIndex = 2)
            reader.flushLibraryWrites()
            runCurrent()
            assertTrue(entered.isCompleted)
            val restoring = async { service.restore(prepared, BackupRestoreMode.REPLACE) }
            runCurrent()
            assertTrue(!restoring.isCompleted)
            release.complete(Unit)
            restoring.await()
            reader.recordReading(work, "late", 2200L, imageIndex = 9)
            reader.flushLibraryWrites()
            runCurrent()
            reader.close()
            assertEquals(restored, backend.position(key).first())
            assertEquals(500L, backend.history().first().single().readAtEpochMillis)
            assertEquals(100L, backend.readingStats().first().single().durationMillis)
        } finally {
            release.complete(Unit)
            reader.close()
            settings.close()
            histories.close()
            database.close()
        }
        try {
            val reopened = open(path)
            try {
                assertEquals(restored, reopened.library().position(key).first())
                assertEquals(100L, reopened.library().readingStats().first().single().durationMillis)
            } finally { reopened.close() }
        } finally { FileSystem.SYSTEM.deleteRecursively(directory) }
    }

    @Test
    fun largeLibraryWindowsStayOrderedAcrossPageBoundariesAndDeletion() = runTest {
        val directory = Files.createTempDirectory("evilo-large-library-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val kind = MediaKind.MANGA
        try {
            val initial = open(path)
            try { initial.library().history().first() } finally { initial.close() }
            BundledSQLiteDriver().open(path).use { db ->
                db.execSQL("""
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<5000)
                    INSERT INTO media_library_works(workKey, kind, title, authorsJson, reopenUrl, snapshotAtEpochMillis)
                    SELECT 'source:plugin:MANGA:${"a".repeat(64)}:' || n, 'MANGA', 'Work ' || n, '[]', NULL, n FROM seq
                """)
                db.execSQL("INSERT INTO media_library_favorites SELECT workKey, snapshotAtEpochMillis, snapshotAtEpochMillis, 1 FROM media_library_works")
                db.execSQL("INSERT INTO media_library_positions SELECT workKey, 'ch', 0, 0, 0, snapshotAtEpochMillis, NULL, NULL, 0 FROM media_library_works")
                db.execSQL("INSERT INTO media_library_history SELECT workKey, snapshotAtEpochMillis FROM media_library_works")
                db.execSQL("INSERT INTO media_library_chapters SELECT workKey, 'ch', 'Chapter', snapshotAtEpochMillis FROM media_library_works")
                db.execSQL("INSERT INTO media_library_bookmarks SELECT workKey, 'ch', 'Chapter', snapshotAtEpochMillis FROM media_library_works")
            }
            val db = open(path)
            try {
                val library = db.library()
                for (size in listOf(500, 1000, 5000)) {
                    val rows = library.historyWindow(kind, size).first()
                    assertEquals((5000 downTo 5001 - size).map { it.toString() }, rows.map { it.work.key.mediaId.value })
                }
                val favorites = library.favoritesWindow(kind, 501).first()
                assertEquals(library.favorites(kind, 1, 500).first().single(), favorites.last())
                assertEquals(501, library.bookmarksWindow(kind, 501).first().size)
                assertEquals(501, library.updatesWindow(kind, 501).first().size)
                library.removeHistory(favorites.first().work.key)
                val moved = library.historyWindow(kind, 501).first()
                assertEquals("4999", moved.first().work.key.mediaId.value)
                assertEquals("4499", moved.last().work.key.mediaId.value)
                assertTrue(library.historyWindow(MediaKind.NOVEL, 501).first().isEmpty())
            } finally { db.close() }
        } finally { FileSystem.SYSTEM.deleteRecursively(directory) }
    }

    @Test
    fun freshDatabasePersistsLibraryData() = runTest { checkLibrary(startVersion = 0) }

    @Test
    fun versionOneMigratesThroughVersionTwoWithoutLosingPlugins() = runTest { checkLibrary(startVersion = 1) }

    @Test
    fun versionTwoMigratesWithoutLosingPluginsOrCachedManifest() = runTest { checkLibrary(startVersion = 2) }

    @Test
    fun versionThreePreservesLibraryDataAndPersistsIndependentBookmarks() = runTest {
        val directory = Files.createTempDirectory("evilo-library-v3-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val key = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Work", authors = listOf("Author"))
        val publicReference = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/work"))
        val novel = MediaLibraryWorkSnapshot(key.copy(mediaId = MediaId("plugin", MediaKind.NOVEL, "novel")), "Novel",
            reopenReference = publicReference)
        val discovered = MediaLibraryChapter("chapter:2", "Discovered")
        val bookmarked = discovered.copy(title = "Bookmarked")
        val original = MediaLibraryPosition("baseline", imageIndex = 0, offset = 17, updatedAtEpochMillis = 1000)
        val novelRead = novel.copy(key = novel.key.copy(mediaId = novel.key.mediaId.copy(value = "reading")))
        val novelPosition = MediaLibraryPosition("prologue", textCharacter = 12, updatedAtEpochMillis = 999)
        try {
            createLegacyFile(path, version = 3)
            val storedKey = "source:plugin:MANGA:${key.publisherId}:provider:id"
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedKey', 'MANGA', 'Work', '["Author"]', NULL, 1000)""")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$storedKey', 900, 7, 1)")
                connection.execSQL("INSERT INTO media_library_positions VALUES ('$storedKey', 'baseline', 0, 0, 17, 1000)")
                connection.execSQL("INSERT INTO media_library_history VALUES ('$storedKey', 1000)")
                connection.execSQL("INSERT INTO media_library_chapters VALUES ('$storedKey', 'baseline', NULL, NULL)")
                connection.execSQL("INSERT INTO media_library_chapters VALUES ('$storedKey', 'chapter:2', 'Discovered', 950)")
                connection.execSQL("INSERT INTO media_library_state VALUES ('favorite-generation', 7)")
            }

            val first = open(path)
            val saved: MediaLibraryBookmark
            try {
                val library = first.library()
                val favorite = library.favoritesForRefresh().single()
                assertEquals(work, favorite.work)
                assertEquals(7L, favorite.generation)
                assertEquals(original, library.history().first().single().position)
                assertEquals(discovered, library.updates().first().single().chapter)
                assertTrue(library.bookmarks(MediaKind.MANGA).first().isEmpty())
                library.setBookmark(work.copy(reopenReference = publicReference), bookmarked, true)
                library.removeBookmark(key, bookmarked.id)
                assertEquals(favorite, library.favorite(key).first())
                assertEquals(discovered, library.updates().first().single().chapter)
                library.setBookmark(work.copy(reopenReference = publicReference), bookmarked, true)
                library.setBookmark(novel, bookmarked, true)
                saved = assertNotNull(library.bookmark(key, bookmarked.id).first())
                assertEquals(work, saved.work)
                assertEquals(bookmarked, saved.chapter)
                assertEquals(listOf(favorite), library.favoritesForRefresh())
                assertNull(library.position(novel.key).first())
                library.writeReading(novelRead, novelPosition)
                library.clearHistory(MediaKind.MANGA)
                assertEquals(listOf(novelRead.key), library.history().first().map { it.work.key })
                assertEquals(original, library.position(key).first())
            } finally {
                first.close()
            }

            val second = open(path)
            try {
                val library = second.library()
                assertEquals(listOf(saved), library.bookmarks(MediaKind.MANGA).first())
                assertEquals(novel, library.bookmarks(MediaKind.NOVEL).first().single().work)
                library.writeReading(work, original.copy(updatedAtEpochMillis = 1001))
                library.writeReading(novelRead, novelPosition.copy(updatedAtEpochMillis = 1001))
                assertEquals(1001L, library.position(key).first()?.updatedAtEpochMillis)
                assertTrue(library.history(MediaKind.MANGA).first().isEmpty())
                assertEquals(1001L, library.history(MediaKind.NOVEL).first().single().readAtEpochMillis)
                library.removeFavorite(key)
                library.removeFavorite(novel.key)
                assertTrue(library.favoritesForRefresh().isEmpty())
                assertTrue(library.updates().first().isEmpty())
                assertEquals(novel, library.snapshot(novel.key).first())
                assertEquals(bookmarked, library.bookmark(key, bookmarked.id).first()?.chapter)
                library.removeBookmark(key, bookmarked.id)
                library.setBookmark(novel, bookmarked, false)
                assertEquals(work, library.snapshot(key).first()) // The position still uses it.
                assertNull(library.snapshot(novel.key).first())
                assertTrue(library.bookmarks(MediaKind.NOVEL).first().isEmpty())
            } finally {
                second.close()
            }
            assertLegacyRows(path, 3)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    @Test
    fun versionFourPreservesReadingDataAndPersistsVideoProgressClearAndReopen() = runTest {
        val directory = Files.createTempDirectory("evilo-library-v4-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val publisher = "a".repeat(64)
        val mangaKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), publisher)
        val manga = MediaLibraryWorkSnapshot(mangaKey, "Work", authors = listOf("Author"))
        val animeUrl = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/anime"))
        val filmUrl = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/film"))
        val animeKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.ANIME, "anime:1"), publisher)
        val anime = MediaLibraryWorkSnapshot(animeKey, "Anime", authors = listOf("Studio"), reopenReference = animeUrl)
        val filmKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.FILM, "film:1"), publisher)
        val film = MediaLibraryWorkSnapshot(filmKey, "Film", reopenReference = filmUrl)
        val mangaPosition = MediaLibraryPosition("baseline", imageIndex = 0, offset = 17, updatedAtEpochMillis = 1000)
        val bookmarked = MediaLibraryChapter("chapter:2", "Bookmarked")
        val discoveredEpisode = MediaLibraryChapter("ep:2", "Episode 2")
        val animeOpening = MediaLibraryPosition("ep:1", updatedAtEpochMillis = 1100, videoPositionMs = 45_000L, videoDurationMs = 1_440_000L)
        val animeCompleted = MediaLibraryPosition("ep:1", updatedAtEpochMillis = 1200,
            videoPositionMs = 1_440_000L, videoDurationMs = 1_440_000L, videoCompleted = true)
        val filmOpening = MediaLibraryPosition("feature", updatedAtEpochMillis = 1150, videoPositionMs = 1_800_000L)
        try {
            createLegacyFile(path, version = 4)
            val storedManga = "source:plugin:MANGA:$publisher:provider:id"
            val storedAnime = "source:plugin:ANIME:$publisher:anime:1"
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedManga', 'MANGA', 'Work', '["Author"]', NULL, 1000)""")
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedAnime', 'ANIME', 'Anime', '["Studio"]', '${animeUrl.value}', 950)""")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$storedManga', 900, 7, 1)")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$storedAnime', 950, 8, 1)")
                connection.execSQL("INSERT INTO media_library_positions VALUES ('$storedManga', 'baseline', 0, 0, 17, 1000)")
                connection.execSQL("INSERT INTO media_library_history VALUES ('$storedManga', 1000)")
                connection.execSQL("INSERT INTO media_library_chapters VALUES ('$storedAnime', 'ep:1', NULL, NULL)")
                connection.execSQL("INSERT INTO media_library_chapters VALUES ('$storedAnime', 'ep:2', 'Episode 2', 960)")
                connection.execSQL("INSERT INTO media_library_bookmarks VALUES ('$storedManga', 'chapter:2', 'Bookmarked', 980)")
                connection.execSQL("INSERT INTO media_library_state VALUES ('favorite-generation', 8)")
            }

            val beforeClear = Clock.System.now().toEpochMilliseconds()
            val first = open(path)
            try {
                val library = first.library()
                assertEquals(mangaPosition, library.position(mangaKey).first())
                assertEquals(mangaPosition, library.history(MediaKind.MANGA).first().single().position)
                assertEquals(bookmarked, library.bookmarks(MediaKind.MANGA).first().single().chapter)
                assertEquals(8L, library.favorite(animeKey).first()?.generation)
                assertEquals(discoveredEpisode, library.updates(MediaKind.ANIME).first().single().chapter)
                assertNull(library.position(animeKey).first())

                assertFailsWith<IllegalArgumentException> { library.writeReading(anime, mangaPosition) }
                assertFailsWith<IllegalArgumentException> { library.writeReading(film, mangaPosition) }
                assertFailsWith<IllegalArgumentException> { library.writeReading(manga, animeOpening) }

                library.writeReading(anime, animeOpening)
                library.writeReading(film, filmOpening)
                assertEquals(animeOpening, library.history(MediaKind.ANIME).first().single().position)
                assertEquals(filmOpening, library.history(MediaKind.FILM).first().single().position)

                library.writeReading(anime, animeCompleted)
                library.writeReading(anime, animeOpening.copy(updatedAtEpochMillis = 1190, videoPositionMs = 10_000L), readAtEpochMillis = 1201)
                assertEquals(animeCompleted, library.position(animeKey).first())
                assertEquals(1201L, library.history(MediaKind.ANIME).first().single().readAtEpochMillis)

                library.clearHistory(MediaKind.ANIME)
                library.removeHistory(filmKey)
                assertEquals(listOf(mangaKey), library.history().first().map { it.work.key })
                assertEquals(animeCompleted, library.position(animeKey).first())
                assertEquals(filmOpening, library.position(filmKey).first())
                assertEquals(anime, library.snapshot(animeKey).first())
                assertEquals(film, library.snapshot(filmKey).first())
            } finally {
                first.close()
            }

            val second = open(path)
            try {
                val library = second.library()
                assertEquals(mangaPosition, library.position(mangaKey).first())
                assertEquals(bookmarked, library.bookmarks(MediaKind.MANGA).first().single().chapter)
                assertEquals(animeCompleted, library.position(animeKey).first())
                assertEquals(filmOpening, library.position(filmKey).first())
                assertEquals(anime, library.snapshot(animeKey).first())
                assertEquals(film, library.snapshot(filmKey).first())
                assertEquals(listOf(mangaKey), library.history().first().map { it.work.key })

                val queuedFilm = MediaLibraryPosition("feature", updatedAtEpochMillis = 1300, videoPositionMs = 2_400_000L, videoCompleted = true)
                library.writeReading(film, queuedFilm, readAtEpochMillis = 1300)
                assertEquals(queuedFilm, library.position(filmKey).first())
                assertTrue(library.history(MediaKind.FILM).first().isEmpty())

                val reopenedAt = maxOf(beforeClear, Clock.System.now().toEpochMilliseconds()) + 60_000L
                val reopenedAnime = MediaLibraryPosition("ep:2", updatedAtEpochMillis = reopenedAt,
                    videoPositionMs = 0L, videoDurationMs = 1_450_000L, videoCompleted = false)
                library.writeReading(anime, reopenedAnime, readAtEpochMillis = reopenedAt)
                val entry = library.history(MediaKind.ANIME).first().single()
                assertEquals(anime, entry.work)
                assertEquals(reopenedAt, entry.readAtEpochMillis)
                assertEquals(reopenedAnime, entry.position)
            } finally {
                second.close()
            }
            assertLegacyRows(path, 4)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    @Test
    fun versionFiveMigratesToSixAndPersistsCategoriesStatsAndOfflineDownloads() = runTest {
        val directory = Files.createTempDirectory("evilo-library-v5-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val publisher = "a".repeat(64)
        val mangaKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), publisher)
        val manga = MediaLibraryWorkSnapshot(mangaKey, "Manga Work", authors = listOf("Author"))
        val item = MediaItem(mangaKey.mediaId, "Manga Work", "https://provider.example/work", authors = listOf("Author"))
        val chapter = MediaChapter(mangaKey.mediaId, "ch:1", "Chapter 1", "https://provider.example/work/ch1", number = 1.0)
        try {
            createLegacyFile(path, version = 5)
            val storedKey = "source:plugin:MANGA:$publisher:provider:id"
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedKey', 'MANGA', 'Manga Work', '["Author"]', NULL, 1000)""")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$storedKey', 900, 1, 1)")
                connection.execSQL("INSERT INTO media_library_positions VALUES ('$storedKey', 'ch:1', 0, 2, 10, 1000, NULL, NULL, 0)")
                connection.execSQL("INSERT INTO media_library_history VALUES ('$storedKey', 1000)")
            }

            val first = open(path)
            val categoryId: Long
            try {
                val library = first.library()
                val downloads = first.downloads()
                assertEquals(1, library.favorites(MediaKind.MANGA).first().size)
                assertEquals(2, library.position(mangaKey).first()?.imageIndex)

                val created = library.createCategory("Action")
                categoryId = created.id
                library.renameCategory(categoryId, "Shonen")
                library.setFavoriteCategories(mangaKey, setOf(categoryId))
                assertEquals(listOf("Shonen"), library.categories().first().map { it.name })
                assertEquals(setOf(categoryId), library.favoriteCategoryIds(mangaKey).first())
                assertEquals(listOf(mangaKey), library.favoritesInCategory(MediaKind.MANGA, categoryId).first().map { it.work.key })
                assertEquals(listOf(mangaKey), library.favoritesWindowInCategory(MediaKind.MANGA, categoryId, 10).first().map { it.work.key })

                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 45_000L, chaptersDelta = 1, sessionsDelta = 1, updatedAtEpochMillis = 2000L)
                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 15_000L, chaptersDelta = 1, sessionsDelta = 0, updatedAtEpochMillis = 3000L)
                val stat = library.readingStats().first().single()
                assertEquals(60_000L, stat.durationMillis)
                assertEquals(2, stat.chaptersCompleted)
                assertEquals(1, stat.sessionsCount)

                val pageBytes = byteArrayOf(1, 2, 3, 4)
                downloads.saveChapter(
                    workKey = mangaKey,
                    pluginName = "Test Plugin",
                    item = item,
                    chapter = chapter,
                    chapterIndex = 0,
                    textContent = null,
                    pages = listOf(
                        OfflineChapterPage(1, "https://cdn.example/p2.png", byteArrayOf(5)),
                        OfflineChapterPage(0, "https://cdn.example/p1.png", pageBytes),
                    ),
                    coverBytes = byteArrayOf(9, 8),
                )
                assertEquals(setOf("ch:1"), downloads.downloadedChapterIds(mangaKey).first())
                assertTrue(pageBytes.contentEquals(downloads.pageBytes(mangaKey, "ch:1", 0)))
                assertTrue(pageBytes.contentEquals(downloads.pageBytesByUrl(mangaKey, "ch:1", "https://cdn.example/p1.png")))
            } finally {
                first.close()
            }

            val second = open(path)
            try {
                val library = second.library()
                val downloads = second.downloads()
                assertEquals(listOf("Shonen"), library.categories().first().map { it.name })
                assertEquals(listOf(mangaKey), library.favoritesInCategory(MediaKind.MANGA, categoryId).first().map { it.work.key })
                assertEquals(60_000L, library.readingStats().first().single().durationMillis)
                val exported = library.exportLibraryData()
                assertEquals(1, exported.favorites.size)
                assertEquals(1, exported.categories.size)
                assertEquals(1, exported.readingStats.size)
                val merged = library.importLibraryData(exported, BackupRestoreMode.MERGE)
                // Re-merging existing data is idempotent: 0 duplicate favorites added, stats not doubled.
                assertEquals(0, merged.favoritesImported)
                assertEquals(1, library.favorites(MediaKind.MANGA).first().size)
                assertEquals(60_000L, library.readingStats().first().single().durationMillis)
                val replaced = library.importLibraryData(exported, BackupRestoreMode.REPLACE)
                assertEquals(1, replaced.favoritesImported)
                assertEquals(60_000L, library.readingStats().first().single().durationMillis)
                val restoredCategoryId = library.categories().first().single().id

                val savedWork = assertNotNull(downloads.work(mangaKey))
                assertEquals(1, savedWork.chapterCount)
                assertTrue(byteArrayOf(9, 8).contentEquals(downloads.cover(mangaKey)))
                assertTrue(byteArrayOf(9, 8).contentEquals(library.workCover(mangaKey)))
                assertNull(downloads.works().first().single().coverBytes, "Do not bring BLOBs into the list query")
                val savedContent = assertNotNull(downloads.chapterContent(mangaKey, "ch:1"))
                assertEquals(listOf(0, 1), savedContent.pageIndices)
                assertTrue(byteArrayOf(5).contentEquals(downloads.pageBytes(mangaKey, "ch:1", 1)))
                downloads.deleteChapter(mangaKey, "ch:1")
                assertNull(downloads.work(mangaKey))

                library.deleteCategory(restoredCategoryId)
                assertTrue(library.categories().first().isEmpty())
                // Deleting a category keeps the favorite itself.
                assertEquals(1, library.favorites(MediaKind.MANGA).first().size)
                val oldStatsGeneration = library.readingStatsReset.generation
                library.clearReadingStats()
                assertTrue(library.readingStats().first().isEmpty())
                assertEquals(oldStatsGeneration + 1L, library.readingStatsReset.generation)
                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 5000L, updatedAtEpochMillis = 4000L,
                    resetGeneration = oldStatsGeneration)
                assertTrue(library.readingStats().first().isEmpty(), "An old queued generation must not restore Room statistics.")
                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 2500L, chaptersDelta = 1, sessionsDelta = 1,
                    updatedAtEpochMillis = 4000L, resetGeneration = library.readingStatsReset.generation)
                assertEquals(2500L, library.readingStats().first().single().durationMillis)
                assertEquals(2, library.position(mangaKey).first()?.imageIndex)
                val currentStatsGeneration = library.readingStatsReset.generation
                library.clearReadingStats()
                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 9000L, updatedAtEpochMillis = 5000L,
                    resetGeneration = currentStatsGeneration)
                assertTrue(library.readingStats().first().isEmpty())
                // Immediate writes remain compatible after a reset; no schema fields are added for runtime generations.
                library.recordReadingActivity("2026-12-19", MediaKind.MANGA, 300L, updatedAtEpochMillis = 5500L)
                assertEquals(300L, library.readingStats().first().single().durationMillis)
                library.clearReadingStats()
                assertTrue(library.readingStats().first().isEmpty())
            } finally {
                second.close()
            }
            assertLegacyRows(path, 5)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    @Test
    fun versionSixMigratesToSevenPreservingRecordsAndPersistsChapterReadStates() = runTest {
        val directory = Files.createTempDirectory("evilo-library-v6-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val publisher = "a".repeat(64)
        val mangaKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), publisher)
        val novelKey = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.NOVEL, "novel:id"), publisher)
        val chapterId = "chapter:1"
        val secondChapter = "chapter:2"
        val storedManga = "source:plugin:MANGA:$publisher:provider:id"
        val storedNovel = "source:plugin:NOVEL:$publisher:novel:id"
        try {
            createLegacyFile(path, version = 6)
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedManga', 'MANGA', 'Manga Work', '["Author"]', NULL, 1000)""")
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedNovel', 'NOVEL', 'Novel Work', '[]', NULL, 900)""")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$storedManga', 900, 3, 1)")
                connection.execSQL("INSERT INTO media_library_positions VALUES ('$storedManga', 'chapter:1', 0, 2, 10, 1000, NULL, NULL, 0)")
                connection.execSQL("INSERT INTO media_library_history VALUES ('$storedManga', 1000)")
                connection.execSQL("INSERT INTO media_library_chapters VALUES ('$storedManga', 'chapter:1', 'Chapter 1', 950)")
                connection.execSQL("INSERT INTO media_library_bookmarks VALUES ('$storedManga', 'chapter:1', 'Chapter 1', 950)")
                connection.execSQL("INSERT INTO media_library_categories VALUES (7, 'Archive', 0, 800)")
                connection.execSQL("INSERT INTO media_library_state VALUES ('favorite-generation', 3)")
                connection.execSQL("INSERT INTO media_library_reading_stats VALUES ('2026-12-20', 'MANGA', 5000, 1, 1, 1200)")
            }
            val first = open(path)
            try {
                val library = first.library()
                assertEquals("Manga Work", library.snapshot(mangaKey).first()?.title)
                assertEquals(2, library.position(mangaKey).first()?.imageIndex)
                assertEquals(listOf(mangaKey), library.history().first().map { it.work.key })
                assertEquals(3L, library.favorite(mangaKey).first()?.generation)
                assertEquals("chapter:1", library.bookmarks(MediaKind.MANGA).first().single().chapter.id)
                assertEquals(listOf("Archive"), library.categories().first().map { it.name })
                assertEquals(5000L, library.readingStats().first().single().durationMillis)
                assertTrue(library.chapterReads(mangaKey).first().isEmpty())
                assertFalse(library.chapterRead(mangaKey, chapterId).first())

                library.setChapterRead(mangaKey, chapterId, true)
                library.setChapterRead(mangaKey, chapterId, true)
                assertEquals(setOf(chapterId), library.chapterReads(mangaKey).first())
                assertTrue(library.chapterRead(mangaKey, chapterId).first())
                library.setChapterRead(mangaKey, chapterId, false)
                library.setChapterRead(mangaKey, chapterId, false)
                assertTrue(library.chapterReads(mangaKey).first().isEmpty())
                assertFalse(library.chapterRead(mangaKey, chapterId).first())
                assertFailsWith<IllegalArgumentException> {
                    library.setChapterRead(mangaKey, "https://provider.example/chapter", true)
                }
                assertFalse(library.chapterRead(mangaKey, "https://provider.example/chapter").first())

                library.setChapterRead(mangaKey, chapterId, true)
                library.setChapterRead(mangaKey, secondChapter, true)
                library.setChapterRead(novelKey, "prologue", true)
                library.clearChapterReads(mangaKey)
                assertTrue(library.chapterReads(mangaKey).first().isEmpty())
                assertEquals(setOf("prologue"), library.chapterReads(novelKey).first())

                val exported = library.exportLibraryData()
                assertEquals(setOf("prologue"), exported.chapterReads[novelKey])
                library.setChapterRead(mangaKey, secondChapter, true)
                val merged = library.importLibraryData(exported, BackupRestoreMode.MERGE)
                assertEquals(1, merged.chapterReadsImported)
                assertEquals(setOf("prologue"), library.chapterReads(novelKey).first())
                assertEquals(setOf(secondChapter), library.chapterReads(mangaKey).first())
                library.importLibraryData(exported, BackupRestoreMode.REPLACE)
                assertTrue(library.chapterReads(mangaKey).first().isEmpty())
                assertEquals(setOf("prologue"), library.chapterReads(novelKey).first())
                library.setChapterRead(mangaKey, chapterId, true)
                library.setChapterRead(mangaKey, secondChapter, true)
            } finally {
                first.close()
            }
            val second = open(path)
            try {
                val library = second.library()
                assertEquals(setOf(chapterId, secondChapter), library.chapterReads(mangaKey).first())
                assertEquals(setOf("prologue"), library.chapterReads(novelKey).first())
                assertEquals(2, library.position(mangaKey).first()?.imageIndex)
            } finally {
                second.close()
            }
            assertLegacyRows(path, 6)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    @Test
    fun versionSevenMigratesToEightPreservingOfflineAndReadRecordsAndPersistsPausedDownloads() = runTest {
        val directory = Files.createTempDirectory("evilo-library-v7-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val publisher = "a".repeat(64)
        val key = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), publisher)
        val storedKey = "source:plugin:MANGA:$publisher:provider:id"
        val item = MediaItem(key.mediaId, "Manga Work", "https://provider.example/work", authors = listOf("Author"))
        val chapter = MediaChapter(key.mediaId, "ch:1", "Chapter 1", "https://provider.example/work/ch1", number = 1.0)
        val itemJson = crow.evilo.plugin.api.PluginJson.encodeToString(item)
        val chapterJson = crow.evilo.plugin.api.PluginJson.encodeToString(chapter)
        try {
            createLegacyFile(path, version = 7)
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$storedKey', 'MANGA', 'Manga Work', '["Author"]', NULL, 1000)""")
                connection.execSQL("INSERT INTO media_library_chapter_reads VALUES ('$storedKey', 'ch:read')")
                connection.execSQL(
                    "INSERT INTO offline_works VALUES ('$storedKey', 'MANGA', 'plugin', 'Demo', 'Manga Work', '[\"Author\"]', NULL, '${itemJson.replace("'", "''")}', 1000)",
                )
                connection.execSQL(
                    "INSERT INTO offline_chapters VALUES ('$storedKey', 'ch:1', 0, 'Chapter 1', '${chapterJson.replace("'", "''")}', NULL, 1, 4, 1000)",
                )
                connection.execSQL("INSERT INTO offline_chapter_pages VALUES ('$storedKey', 'ch:1', 0, 'https://cdn.example/0.png', X'01020304')")
            }
            val first = open(path)
            try {
                val library = first.library()
                val downloads = first.downloads()
                assertEquals(setOf("ch:read"), library.chapterReads(key).first())
                assertEquals(setOf("ch:1"), downloads.downloadedChapterIds(key).first())
                assertTrue(byteArrayOf(1, 2, 3, 4).contentEquals(downloads.pageBytes(key, "ch:1", 0)))
                assertTrue(downloads.pausedDownloads().isEmpty())

                val paused = OfflinePausedDownload(key, "Demo", item, chapter, 0, completedPages = 1, totalPages = 3)
                downloads.savePausedDownload(paused)
                assertEquals(listOf(paused), downloads.pausedDownloads())

                // Saving the completed chapter consumes its paused record.
                downloads.saveChapter(key, "Demo", item, chapter, 0, null,
                    listOf(OfflineChapterPage(0, "https://cdn.example/0.png", byteArrayOf(1, 2, 3, 4))))
                assertTrue(downloads.pausedDownloads().isEmpty())

                downloads.savePausedDownload(paused.copy(completedPages = 0, totalPages = 0))
                assertEquals(1, downloads.pausedDownloads().size)
            } finally {
                first.close()
            }
            val second = open(path)
            try {
                val downloads = second.downloads()
                val restored = downloads.pausedDownloads().single()
                assertEquals(key, restored.workKey)
                assertEquals(chapter.id, restored.chapter.id)
                assertEquals(0, restored.completedPages)
                assertEquals(0, restored.totalPages)
                downloads.deletePausedDownload(key, chapter.id)
                assertTrue(downloads.pausedDownloads().isEmpty())
                downloads.savePausedDownload(OfflinePausedDownload(key, "Demo", item, chapter, 0))
                downloads.deleteWork(key)
                assertTrue(downloads.pausedDownloads().isEmpty())
                assertTrue(second.library().chapterReads(key).first().isNotEmpty())
                downloads.savePausedDownload(OfflinePausedDownload(key, "Demo", item, chapter, 0))
                downloads.clearAll()
                assertTrue(downloads.pausedDownloads().isEmpty())
            } finally {
                second.close()
            }
            assertLegacyRows(path, 7)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    @Test
    fun versionEightKeepsOldWorksAndStoresCoversOnlyForTheirVerifiedOwner() = runTest {
        val directory = Files.createTempDirectory("evilo-covers-v8-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val publisher = "b".repeat(64)
        val key = MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "m:1"), publisher)
        val id = "source:plugin:MANGA:$publisher:m:1"
        try {
            createLegacyFile(path, 8)
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("""INSERT INTO media_library_works VALUES ('$id','MANGA','Pass','["Min"]',NULL,123)""")
                connection.execSQL("INSERT INTO media_library_favorites VALUES ('$id',123,1,0)")
            }
            val db = open(path)
            val bytes = byteArrayOf(7, 1, 2)
            try {
                val library = db.library()
                val work = library.favorites().first().single().work
                assertEquals(listOf("Min"), work.authors)
                assertNull(work.pluginName)
                library.setFavorite(work.copy(pluginName = "Novel source"), true)
                library.saveWorkCover(key, bytes)
            } finally { db.close() }
            val reopened = open(path)
            try {
                val library = reopened.library()
                assertEquals("Novel source", library.favorites().first().single().work.pluginName)
                assertTrue(bytes.contentEquals(library.workCover(key)))
                assertNull(library.workCover(key.copy(publisherId = "c".repeat(64))))
                assertNull(library.workCover(key.copy(sourceId = "other")))
                library.removeFavorite(key)
                library.saveWorkCover(key, bytes)
                assertNull(library.workCover(key))
            } finally { reopened.close() }
            assertLegacyRows(path, 8)
        } finally { FileSystem.SYSTEM.deleteRecursively(directory) }
    }

    private suspend fun checkLibrary(startVersion: Int) {
        val directory = Files.createTempDirectory("evilo-library-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val work = MediaLibraryWorkSnapshot(
            MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "provider:id"), "a".repeat(64)),
            title = "Work", authors = listOf("Author"),
            reopenReference = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/work/id")),
        )
        val baseline = MediaLibraryChapter("baseline", "Baseline")
        val newChapter = MediaLibraryChapter("chapter:2", "New chapter")
        val original = MediaLibraryPosition("baseline", imageIndex = 0, offset = 17, updatedAtEpochMillis = 1000)
        val legacy = ReaderReadingProgress(ReaderWorkKey("source", "plugin", "NOVEL:old:id"), "text",
            textCharacter = 27, updatedAtEpochMillis = 999)
        val legacyKey = work.key.copy(mediaId = MediaId("plugin", MediaKind.NOVEL, "old:id"))
        try {
            if (startVersion > 0) createLegacyFile(path, startVersion)
            val first = open(path)
            val generation: Long
            try {
                val library = first.library()
                assertTrue(library.history().first().isEmpty())
                library.setFavorite(work, true)
                generation = library.favoritesForRefresh().single().generation
                assertEquals(0, library.applyChapterList(work.key, generation, listOf(baseline)))
                assertEquals(1, library.applyChapterList(work.key, generation, listOf(newChapter, baseline)))
                library.writeReading(work, original)
                assertEquals(original, library.history().first().single().position)
                library.clearHistory()
                assertEquals(0, library.importLegacyPositions(listOf(legacy)))
                assertEquals(1, library.importLegacyPositions(listOf(legacy)) { work.key.publisherId })
            } finally {
                first.close()
            }

            val second = open(path)
            try {
                val library = second.library()
                assertEquals(work, library.snapshot(work.key).first())
                assertEquals(original, library.position(work.key).first())
                val favorite = assertNotNull(library.favorite(work.key).first())
                assertEquals(generation, favorite.generation)
                assertEquals(newChapter, library.updates().first().single().chapter)
                assertEquals(0, library.applyChapterList(work.key, generation, listOf(baseline, newChapter)))
                assertEquals(27, library.position(legacyKey).first()?.textCharacter)
                assertEquals(0, library.importLegacyPositions(listOf(legacy)) { "b".repeat(64) })
                assertNull(library.position(legacyKey.copy(publisherId = "b".repeat(64))).first())

                val queued = original.copy(chapterId = newChapter.id, imageIndex = null, updatedAtEpochMillis = favorite.addedAtEpochMillis)
                library.writeReading(work.copy(reopenReference = null), queued, readAtEpochMillis = 1001)
                assertTrue(library.history().first().isEmpty())
                assertEquals(queued, library.position(work.key).first())
                assertNull(library.snapshot(work.key).first()?.reopenReference)
                library.removeFavorite(work.key)
                assertTrue(library.updates().first().isEmpty())
                library.setFavorite(work, true)
                assertNotEquals(generation, library.favorite(work.key).first()?.generation)
                assertNull(library.applyChapterList(work.key, generation, listOf(newChapter)))
            } finally {
                second.close()
            }
            if (startVersion > 0) assertLegacyRows(path, startVersion)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }

    private fun open(path: String): EviloDatabase = Room.databaseBuilder<EviloDatabase>(path, EviloDatabaseConstructor::initialize)
        .addMigrations(
            EviloDatabase.MIGRATION_1_2,
            EviloDatabase.MIGRATION_2_3,
            EviloDatabase.MIGRATION_3_4,
            EviloDatabase.MIGRATION_4_5,
            EviloDatabase.MIGRATION_5_6,
            EviloDatabase.MIGRATION_6_7,
            EviloDatabase.MIGRATION_7_8,
            EviloDatabase.MIGRATION_8_9,
        )
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.Default).build()

    private suspend fun createLegacyFile(path: String, version: Int) = BundledSQLiteDriver().open(path).use { connection ->
        listOf(
            "CREATE TABLE catalog_sources (id TEXT NOT NULL PRIMARY KEY, url TEXT NOT NULL, allowHttp INTEGER NOT NULL, enabled INTEGER NOT NULL)",
            "CREATE TABLE catalog_cache (sourceId TEXT NOT NULL PRIMARY KEY, catalogJson TEXT NOT NULL)",
            "CREATE TABLE plugin_installations (sourceId TEXT NOT NULL, pluginId TEXT NOT NULL, versionCode TEXT NOT NULL, installationJson TEXT NOT NULL, PRIMARY KEY(sourceId, pluginId))",
            "CREATE INDEX index_plugin_installations_pluginId ON plugin_installations (pluginId)",
            "CREATE TABLE plugin_update_floors (`key` TEXT NOT NULL PRIMARY KEY, versionCode TEXT NOT NULL)",
            "CREATE TABLE plugin_data_deletions (pluginId TEXT NOT NULL PRIMARY KEY)",
            "INSERT INTO catalog_sources VALUES ('source', 'https://provider.example/plugins.json', 0, 1)",
            "INSERT INTO catalog_cache VALUES ('source', 'cached')",
            "INSERT INTO plugin_installations VALUES ('source', 'plugin', '7', 'installed')",
            "INSERT INTO plugin_update_floors VALUES ('source:plugin', '6')",
            "INSERT INTO plugin_data_deletions VALUES ('previous-plugin')",
            "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)",
            "PRAGMA user_version = $version",
        ).forEach { connection.execSQL(it) }
        if (version >= 2) {
            connection.execSQL("CREATE TABLE plugin_manifest_cache (manifestSha256 TEXT NOT NULL PRIMARY KEY, bytes BLOB NOT NULL, sizeBytes INTEGER NOT NULL, lastUsedEpochMillis INTEGER NOT NULL)")
            connection.execSQL("INSERT INTO plugin_manifest_cache VALUES ('cached-manifest', X'0102', 2, 99)")
        }
        if (version >= 3) EviloDatabase.MIGRATION_2_3.migrate(connection)
        if (version >= 4) EviloDatabase.MIGRATION_3_4.migrate(connection)
        if (version >= 5) EviloDatabase.MIGRATION_4_5.migrate(connection)
        if (version >= 6) EviloDatabase.MIGRATION_5_6.migrate(connection)
        if (version >= 7) EviloDatabase.MIGRATION_6_7.migrate(connection)
        if (version >= 8) EviloDatabase.MIGRATION_7_8.migrate(connection)
        val hash = when (version) {
            1 -> "5453681f4426a4c5a98e7a196794fff7"
            2 -> "dc0bd90e86698c0a40b0a864951c7551"
            3 -> "dc967dd516d450f7c1be57d6fb41c6bd"
            4 -> "a1ff349036d4bdd52a6d0cd0da4e6236"
            5 -> "aeb4eb0d8129f9a82d6f407a3475b8af"
            6 -> "140f98ebb8519e13392ee3280c854876"
            7 -> "6b03d7f33102ac7a85b244234e758f31"
            8 -> "f881e1ba1aa22bc1ef93c3176a09129a"
            else -> error("No legacy fixture for version $version")
        }
        connection.execSQL("INSERT INTO room_master_table VALUES (42, '$hash')")
    }

    private fun assertLegacyRows(path: String, startVersion: Int) = BundledSQLiteDriver().open(path).use { connection ->
        connection.prepare("PRAGMA user_version").use {
            assertTrue(it.step())
            assertEquals(9L, it.getLong(0))
        }
        for ((table, expression, expected) in listOf(
            Triple("catalog_sources", "url", "https://provider.example/plugins.json"),
            Triple("catalog_cache", "catalogJson", "cached"),
            Triple("plugin_installations", "versionCode || ':' || installationJson", "7:installed"),
            Triple("plugin_update_floors", "versionCode", "6"),
            Triple("plugin_data_deletions", "pluginId", "previous-plugin"),
        )) connection.prepare("SELECT $expression FROM $table").use {
            assertTrue(it.step())
            assertEquals(expected, it.getText(0))
        }
        connection.prepare("SELECT hex(bytes) FROM plugin_manifest_cache").use {
            assertEquals(startVersion >= 2, it.step())
            if (startVersion >= 2) assertEquals("0102", it.getText(0))
        }
    }
}
