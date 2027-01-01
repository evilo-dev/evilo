package crow.evilo.ui

import androidx.compose.runtime.staticCompositionLocalOf
import crow.evilo.search.SearchHistoryStore
import crow.evilo.feature.reader.simplifiedComparisonKey

/** Preview components need no persistence; production App supplies its owned store. */
internal val LocalEviloSearchHistory = staticCompositionLocalOf<SearchHistoryStore?> { null }

/** Match stored terms locally. Picking one still submits its original spelling. */
internal fun matchingSearchHistory(terms: List<String>, query: String): List<String> {
    fun normalized(value: String) = value.filterNot(Char::isWhitespace).lowercase().simplifiedComparisonKey()
    val needle = normalized(query)
    if (needle.isEmpty()) return emptyList()
    return terms.map { it to normalized(it) }.filter { (_, key) -> key != needle && needle in key }
        .sortedByDescending { (_, key) -> key.startsWith(needle) }.take(5).map { it.first }
}
