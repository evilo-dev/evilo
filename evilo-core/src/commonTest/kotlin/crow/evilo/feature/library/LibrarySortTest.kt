package crow.evilo.feature.library

import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class LibrarySortTest {
    private fun work(index: Int, title: String = "Work ${index.toString().padStart(2, '0')}") = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "work-$index"), "a".repeat(64)), title, listOf("Author $index"))

    @Test
    fun sortUsesTimeOrCaseInsensitiveTitleAndPreservesQualifiedIdentities() {
        val works = listOf(work(0, "Cedar"), work(1, "alpha"), work(2, "Birch"))
        val favorites = works.mapIndexed { i, w -> MediaLibraryFavorite(w, listOf(2L, 3L, 1L)[i], i.toLong()) }
        val history = favorites.map { MediaLibraryHistoryEntry(it.work, it.addedAtEpochMillis, MediaLibraryPosition("chapter", updatedAtEpochMillis = it.addedAtEpochMillis)) }
        for ((sort, order) in listOf(LibrarySort.RECENT to listOf("alpha", "Cedar", "Birch"),
            LibrarySort.OLDEST to listOf("Birch", "Cedar", "alpha"), LibrarySort.TITLE to listOf("alpha", "Birch", "Cedar"))) {
            assertEquals(order, sortLibraryFavorites(favorites, sort).map { it.work.title })
            assertEquals(order, sortLibraryHistory(history, sort).map { it.work.title })
            assertEquals(works.map { it.key }.toSet(), sortLibraryFavorites(favorites, sort).map { it.work.key }.toSet())
        }
        assertEquals(emptyList(), sortLibraryHistory(emptyList(), LibrarySort.TITLE))
        assertEquals(listOf("Cedar", "alpha", "Birch"), favorites.map { it.work.title })
    }

    @Test
    fun sortedWindowsOrderTheCompleteSetBeforePaginationAndCombineCategorySearch() = runTest {
        var time = 1000L
        val library = MemoryMediaLibraryStore(object : Clock { override fun now() = Instant.fromEpochMilliseconds(time) })
        val works = (0..64).map { work(it) }
        for ((index, work) in works.withIndex()) {
            time = 1000L + index * 100
            library.setFavorite(work, true)
            library.writeReading(work, MediaLibraryPosition("chapter", updatedAtEpochMillis = time), time)
        }
        val category = library.createCategory("Archive")
        library.setFavoriteCategories(works[0].key, setOf(category.id))
        library.setFavoriteCategories(works[62].key, setOf(category.id))
        val before = library.exportLibraryData()
        val recent = library.sortedFavoritesWindow(MediaKind.MANGA, null, "", LibrarySort.RECENT, 31).first()
        assertEquals(works.asReversed().take(31).map { it.key }, recent.rows.map { it.work.key })
        assertEquals(null, recent.total, "The ordinary recent window must remain bounded.")
        for (sort in listOf(LibrarySort.TITLE, LibrarySort.OLDEST)) {
            val first = library.sortedFavoritesWindow(MediaKind.MANGA, null, "", sort, 31).first()
            assertEquals(65, first.total)
            assertEquals(works.take(31).map { it.key }, first.rows.map { it.work.key })
            val next = library.sortedHistoryWindow(MediaKind.MANGA, "", sort, 61).first()
            assertEquals(65, next.total)
            assertEquals(works.take(61).map { it.key }, next.rows.map { it.work.key })
        }
        val filtered = library.sortedFavoritesWindow(MediaKind.MANGA, category.id, "Work", LibrarySort.TITLE, 1).first()
        assertEquals(2, filtered.total)
        assertEquals(listOf(works[0].key), filtered.rows.map { it.work.key })
        val search = library.sortedHistoryWindow(MediaKind.MANGA, "Author 2", LibrarySort.OLDEST, 31).first()
        assertEquals(listOf(2) + (20..29).toList(), search.rows.map { it.work.key.mediaId.value.removePrefix("work-").toInt() })
        assertTrue(library.sortedHistoryWindow(MediaKind.NOVEL, "", LibrarySort.TITLE, 31).first().rows.isEmpty())
        assertEquals(before, library.exportLibraryData())
    }

    @Test
    fun equalFieldsUseStableKeysRatherThanIncomingListOrder() {
        val a = MediaLibraryFavorite(work(0, "Same"), 100L, 1L)
        val b = a.copy(work = a.work.copy(key = a.work.key.copy(sourceId = "other")))
        for (sort in LibrarySort.entries) assertEquals(sortLibraryFavorites(listOf(a, b), sort), sortLibraryFavorites(listOf(b, a), sort))
    }
}
