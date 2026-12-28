package crow.evilo.feature.reader

/** One non-overlapping, case-insensitive match using UTF-16 source offsets. */
data class NovelChapterSearchMatch(
    val start: Int,
    val endExclusive: Int,
) {
    fun overlaps(start: Int, endExclusive: Int): Boolean =
        this.start < endExclusive && start < this.endExclusive
}

/** Bounded chapter-search result. A blank query never produces matches. */
data class NovelChapterSearchResult(
    val query: String = "",
    val matches: List<NovelChapterSearchMatch> = emptyList(),
    val truncated: Boolean = false,
) {
    val active: Boolean get() = query.isNotBlank()
    val hasMatches: Boolean get() = matches.isNotEmpty()

    fun match(index: Int): NovelChapterSearchMatch? = matches.getOrNull(index)

    /** Previous/next navigation wraps around the current match list. */
    fun wrappedIndex(index: Int, delta: Int): Int {
        if (matches.isEmpty()) return 0
        val current = if (index in matches.indices) index else 0
        if (delta == 0) return current
        return ((current + delta) % matches.size + matches.size) % matches.size
    }

    companion object {
        val Empty = NovelChapterSearchResult()
    }
}

object NovelChapterSearchLimits {
    const val MAX_MATCHES = 500
    const val MAX_SCAN_CHARACTERS = 2_000_000
}

/**
 * Finds literal chapter matches without overlapping them. Scanning stops at the
 * match or character limit and marks the result as truncated instead of walking
 * arbitrarily long chapters.
 */
fun searchNovelChapter(
    text: String,
    query: String,
    maxMatches: Int = NovelChapterSearchLimits.MAX_MATCHES,
    maxScanCharacters: Int = NovelChapterSearchLimits.MAX_SCAN_CHARACTERS,
): NovelChapterSearchResult {
    if (query.isBlank() || maxMatches <= 0 || maxScanCharacters <= 0) {
        return NovelChapterSearchResult(query = query)
    }
    val matches = ArrayList<NovelChapterSearchMatch>()
    val scanEnd = minOf(text.length, maxScanCharacters)
    var cursor = 0
    var truncated = false
    while (cursor < scanEnd) {
        if (matches.size >= maxMatches) { truncated = true; break }
        val found = text.indexOf(query, cursor, ignoreCase = true)
        if (found < 0) break
        val end = found + query.length
        if (found >= scanEnd || end > scanEnd) { truncated = true; break }
        matches += NovelChapterSearchMatch(found, end)
        cursor = end
    }
    if (scanEnd < text.length) truncated = true
    return NovelChapterSearchResult(query = query, matches = matches, truncated = truncated)
}
