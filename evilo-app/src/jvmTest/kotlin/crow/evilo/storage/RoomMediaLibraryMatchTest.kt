package crow.evilo.storage

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import crow.evilo.feature.library.LibrarySort
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.sortedFavoritesWindow
import crow.evilo.feature.library.sortedHistoryWindow
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath

class RoomMediaLibraryMatchTest {
    private class MutableClock(var time: Long = 1_000L) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(time)
    }

    private fun work(index: Int) = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("src", MediaId("demo.plugin", MediaKind.MANGA, "work-$index"), "a".repeat(64)),
        "Work ${index.toString().padStart(2, '0')}",
        listOf("Author ${index.toString().padStart(2, '0')}"),
    )

    @Test
    fun roomMatchingWindowsSearchBeyondTheLoadedPrefixAndReportExactTotals() = runTest {
        val directory = Files.createTempDirectory("evilo-match-window-").toString().toPath()
        val path = (directory / "catalogs.db").toString()
        val database = Room.databaseBuilder<EviloDatabase>(path, EviloDatabaseConstructor::initialize)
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
        val clock = MutableClock()
        val library = database.library()
        val works = (0 until 36).map { work(it) }
        try {
            for ((index, entry) in works.withIndex()) {
                clock.time = 10_000L + index * 1_000L
                library.setFavorite(entry, true)
                val generation = library.favorite(entry.key).first()!!.generation
                library.setBookmark(entry, MediaLibraryChapter("ch-bm", "Bookmark ${index.toString().padStart(2, '0')}"), true)
                library.writeReading(
                    entry,
                    MediaLibraryPosition("ch-read", updatedAtEpochMillis = clock.time),
                    readAtEpochMillis = clock.time,
                )
                library.applyChapterList(entry.key, generation, listOf(MediaLibraryChapter("ch-base", "Base")))
                clock.time += 1_000L
                library.applyChapterList(
                    entry.key,
                    generation,
                    listOf(
                        MediaLibraryChapter("ch-base", "Base"),
                        MediaLibraryChapter("ch-new", "New Chapter ${index.toString().padStart(2, '0')}"),
                    ),
                )
            }
            val kind = MediaKind.MANGA
            assertEquals(36, library.favoritesWindowMatching(kind, null, "", 31).first().total)
            assertEquals(31, library.favoritesWindowMatching(kind, null, "", 31).first().rows.size)
            assertEquals(36, library.bookmarksWindowMatching(kind, "", 31).first().total)
            assertEquals(36, library.historyWindowMatching(kind, "", 31).first().total)
            assertEquals(36, library.updatesWindowMatching(kind, "", 31).first().total)
            val titleSorted = library.sortedFavoritesWindow(kind, null, "", LibrarySort.TITLE, 31).first()
            assertEquals(36, titleSorted.total)
            assertEquals(works.take(31).map { it.key }, titleSorted.rows.map { it.work.key },
                "Title sorting must include older works outside the original recent prefix.")
            val oldestHistory = library.sortedHistoryWindow(kind, "", LibrarySort.OLDEST, 31).first()
            assertEquals(36, oldestHistory.total)
            assertEquals(works.take(31).map { it.key }, oldestHistory.rows.map { it.work.key })
            assertEquals(listOf(works[2].key), library.sortedHistoryWindow(kind, "Author 02", LibrarySort.TITLE, 31).first().rows.map { it.work.key })

            val favorite = library.favoritesWindowMatching(kind, null, "Author 02", 31).first()
            assertEquals(listOf(works[2].key), favorite.rows.map { it.work.key })
            assertEquals(1, favorite.total)
            val category = library.createCategory("Archive")
            library.setFavoriteCategories(works[0].key, setOf(category.id))
            val inCategory = library.favoritesWindowMatching(null, category.id, "Work", 31).first()
            assertEquals(listOf(works[0].key), inCategory.rows.map { it.work.key })
            assertEquals(1, inCategory.total)

            val bookmark = library.bookmarksWindowMatching(kind, "Bookmark 01", 31).first()
            assertEquals(listOf(works[1].key), bookmark.rows.map { it.work.key })
            assertEquals(1, bookmark.total)
            val bookmarkById = library.bookmarksWindowMatching(kind, "ch-bm", 31).first()
            assertEquals(31, bookmarkById.rows.size)
            assertEquals(36, bookmarkById.total)

            val history = library.historyWindowMatching(kind, "Work 02", 31).first()
            assertEquals(listOf(works[2].key), history.rows.map { it.work.key })
            assertEquals(1, history.total)
            val update = library.updatesWindowMatching(kind, "New Chapter 01", 31).first()
            assertEquals(listOf(works[1].key), update.rows.map { it.work.key })
            assertEquals(1, update.total)
            val updateByTitle = library.updatesWindowMatching(kind, "Author 03", 31).first()
            assertEquals(listOf(works[3].key), updateByTitle.rows.map { it.work.key })
            assertEquals(1, updateByTitle.total)
        } finally {
            database.close()
            FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }
}
