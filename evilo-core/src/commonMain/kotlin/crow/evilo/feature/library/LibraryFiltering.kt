package crow.evilo.feature.library

/** Shared local-filter semantics for work rows in bookmarks, history and updates. */
fun libraryWorkMatchesFilter(work: MediaLibraryWorkSnapshot, rawQuery: String): Boolean {
    val needle = rawQuery.trim()
    if (needle.isEmpty()) return true
    return work.title.contains(needle, ignoreCase = true) ||
        work.pluginName?.contains(needle, ignoreCase = true) == true ||
        work.authors.any { it.contains(needle, ignoreCase = true) }
}

fun libraryBookmarkMatchesFilter(bookmark: MediaLibraryBookmark, rawQuery: String): Boolean {
    val needle = rawQuery.trim()
    if (needle.isEmpty()) return true
    return libraryWorkMatchesFilter(bookmark.work, needle) ||
        bookmark.chapter.title.contains(needle, ignoreCase = true) ||
        bookmark.chapter.id.contains(needle, ignoreCase = true)
}

fun libraryUpdateMatchesFilter(update: MediaLibraryUpdate, rawQuery: String): Boolean {
    val needle = rawQuery.trim()
    if (needle.isEmpty()) return true
    return libraryWorkMatchesFilter(update.work, needle) ||
        update.chapter.title.contains(needle, ignoreCase = true) ||
        update.chapter.id.contains(needle, ignoreCase = true)
}
