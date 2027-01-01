package crow.evilo.feature.reader

import crow.evilo.plugin.api.PluginFilterOption

/** A search index, not a translation: never change a displayed label, ID or work query. */
private fun String.mapFilterCharacters(keys: String, values: String): String = buildString(length) {
    for (char in this@mapFilterCharacters) {
        var low = 0
        var high = keys.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (keys[mid] < char) low = mid + 1 else high = mid - 1
        }
        append(if (low < keys.length && keys[low] == char) values[low] else char)
    }
}

/** Canonical comparison only. Keep provider text and source identifiers unchanged. */
fun String.simplifiedComparisonKey() = mapFilterCharacters(filterSimplifiedKeys, filterSimplifiedValues)

/** A provider may have more choices than the initial page can return. */
internal fun alternateFilterTerm(term: String): String? {
    val simplified = term.simplifiedComparisonKey()
    if (term != simplified) return simplified
    return term.mapFilterCharacters(filterTraditionalKeys, filterTraditionalValues).takeUnless { it == term }
}

/** Match original and localized labels from the same dependency snapshot. */
fun matchingFilterOptions(options: List<PluginFilterOption>, term: String): List<PluginFilterOption> {
    if (term.isBlank()) return options
    val needle = term.trim().simplifiedComparisonKey()
    fun matches(value: String) = value.simplifiedComparisonKey().contains(needle, ignoreCase = true)
    return options.filter { option ->
        matches(option.label.fallback) || option.label.localized.values.any(::matches) || option.id.contains(needle, ignoreCase = true)
    }
}
