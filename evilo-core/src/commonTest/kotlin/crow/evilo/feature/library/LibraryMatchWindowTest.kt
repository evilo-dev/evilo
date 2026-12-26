package crow.evilo.feature.library

import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class LibraryMatchWindowTest {
    private class MutableClock(var time: Long = 1_000L) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(time)
    }

    private fun work(index: Int, kind: MediaKind = MediaKind.MANGA) = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("src", MediaId("demo.plugin", kind, "work-$index"), "a".repeat(64)),
        "Work ${index.toString().padStart(2, '0')}",
        listOf("Author ${index.toString().padStart(2, '0')}"),
    )

    @Test
    fun matchingWindowsSearchBeyondTheLoadedPrefixAcrossAllLibraryKinds() = runTest {
        val clock = MutableClock()
        val library = MemoryMediaLibraryStore(clock)
        val works = (0 until 36).map { work(it) }
        for ((index, entry) in works.withIndex()) {
            clock.time = 10_000L + index * 1_000L
            library.setFavorite(entry, true)
            val generation = library.favorite(entry.key).first()!!.generation
            val chapter = MediaLibraryChapter("ch-bm", "Bookmark ${index.toString().padStart(2, '0')}")
            library.setBookmark(entry, chapter, true)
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

        val favorite = library.favoritesWindowMatching(kind, null, "Work 00", 31).first()
        assertEquals(listOf(works[0].key), favorite.rows.map { it.work.key })
        assertEquals(1, favorite.total)
        val byAuthor = library.favoritesWindowMatching(kind, null, "Author 02", 31).first()
        assertEquals(listOf(works[2].key), byAuthor.rows.map { it.work.key })
        assertEquals(1, byAuthor.total)

        val category = library.createCategory("Archive")
        library.setFavoriteCategories(works[0].key, setOf(category.id))
        val inCategory = library.favoritesWindowMatching(null, category.id, "Work", 31).first()
        assertEquals(listOf(works[0].key), inCategory.rows.map { it.work.key })
        assertEquals(1, inCategory.total)
        assertEquals(0, library.favoritesWindowMatching(null, category.id, "Work 05", 31).first().total)

        val bookmark = library.bookmarksWindowMatching(kind, "Bookmark 01", 31).first()
        assertEquals(listOf(works[1].key), bookmark.rows.map { it.work.key })
        assertEquals(1, bookmark.total)
        val bookmarkById = library.bookmarksWindowMatching(kind, "ch-bm", 31).first()
        assertEquals(31, bookmarkById.rows.size)
        assertEquals(36, bookmarkById.total)

        val history = library.historyWindowMatching(kind, "Work 02", 31).first()
        assertEquals(listOf(works[2].key), history.rows.map { it.work.key })
        assertEquals(1, history.total)
        val historyByAuthor = library.historyWindowMatching(kind, "Author 00", 31).first()
        assertEquals(listOf(works[0].key), historyByAuthor.rows.map { it.work.key })
        assertEquals(1, historyByAuthor.total)

        val update = library.updatesWindowMatching(kind, "New Chapter 01", 31).first()
        assertEquals(listOf(works[1].key), update.rows.map { it.work.key })
        assertEquals(1, update.total)
        val updateByTitle = library.updatesWindowMatching(kind, "Work 03", 31).first()
        assertEquals(listOf(works[3].key), updateByTitle.rows.map { it.work.key })
        assertEquals(1, updateByTitle.total)

        assertEquals(0, library.historyWindowMatching(MediaKind.NOVEL, "Work", 31).first().total)
        assertFailsWith<IllegalArgumentException> { library.historyWindowMatching(null, "", 0) }
        assertFailsWith<IllegalArgumentException> { library.bookmarksWindowMatching(kind, "", 0) }
        assertFailsWith<IllegalArgumentException> { library.favoritesWindowMatching(null, null, "", 0) }
        assertFailsWith<IllegalArgumentException> { library.updatesWindowMatching(null, "", 0) }
    }
}
