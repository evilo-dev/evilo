package crow.evilo.feature.library

import crow.evilo.model.MediaKind
import crow.evilo.storage.storageKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Favorites use the time added, history uses the time read. Both default to the store's order. */
enum class LibrarySort { RECENT, OLDEST, TITLE }

internal fun sortLibraryFavorites(rows: List<MediaLibraryFavorite>, sort: LibrarySort) =
    rows.sortedWith(libraryOrder(sort, { it.work }, { it.addedAtEpochMillis }))

internal fun sortLibraryHistory(rows: List<MediaLibraryHistoryEntry>, sort: LibrarySort) =
    rows.sortedWith(libraryOrder(sort, { it.work }, { it.readAtEpochMillis }))

private fun <T> libraryOrder(
    sort: LibrarySort,
    work: (T) -> MediaLibraryWorkSnapshot,
    time: (T) -> Long,
): Comparator<T> {
    val order = when (sort) {
        LibrarySort.RECENT -> compareByDescending(time)
        LibrarySort.OLDEST -> compareBy(time)
        LibrarySort.TITLE -> compareBy<T> { work(it).title.trim().lowercase() }.thenByDescending(time)
    }
    return order.thenBy { work(it).key.storageKey() }
}

/** Keep the bounded default query. For other orders, sort all matches before taking the lookahead row. */
fun MediaLibraryStore.sortedFavoritesWindow(
    kind: MediaKind?,
    categoryId: Long?,
    query: String,
    sort: LibrarySort,
    limit: Int,
): Flow<LibraryMatchWindow<MediaLibraryFavorite>> {
    require(limit > 0)
    if (sort == LibrarySort.RECENT) {
        return if (query.isBlank()) favoritesWindowInCategory(kind, categoryId, limit).map { LibraryMatchWindow(it) }
        else favoritesWindowMatching(kind, categoryId, query, limit)
    }
    return favoritesWindowMatching(kind, categoryId, query, Int.MAX_VALUE).map { window ->
        LibraryMatchWindow(sortLibraryFavorites(window.rows, sort).take(limit), window.total)
    }
}

fun MediaLibraryStore.sortedHistoryWindow(
    kind: MediaKind?,
    query: String,
    sort: LibrarySort,
    limit: Int,
): Flow<LibraryMatchWindow<MediaLibraryHistoryEntry>> {
    require(limit > 0)
    if (sort == LibrarySort.RECENT) {
        return if (query.isBlank()) historyWindow(kind, limit).map { LibraryMatchWindow(it) }
        else historyWindowMatching(kind, query, limit)
    }
    return historyWindowMatching(kind, query, Int.MAX_VALUE).map { window ->
        LibraryMatchWindow(sortLibraryHistory(window.rows, sort).take(limit), window.total)
    }
}
