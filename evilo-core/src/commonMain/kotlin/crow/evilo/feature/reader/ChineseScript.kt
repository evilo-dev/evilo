package crow.evilo.feature.reader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.Serializable

/** Presentation only. Enum order is persisted by the app preferences codec. */
@Serializable
enum class ChineseScript { ORIGINAL, SIMPLIFIED, TRADITIONAL }

/** Both the character maps and the phrase exceptions preserve UTF-16 offsets. */
fun ChineseScript.display(text: String): String {
    if (this == ChineseScript.ORIGINAL || text.none { it in '\u3400'..'\u9fff' || it in '\uf900'..'\ufaff' }) return text
    return (if (this == ChineseScript.TRADITIONAL) traditionalDisplay else simplifiedDisplay).convert(text)
}

/** Yield between chunks on single-threaded hosts. A phrase can extend beyond the current chunk. */
suspend fun ChineseScript.displayChapterText(text: String): String {
    if (this == ChineseScript.ORIGINAL) return text
    return withContext(Dispatchers.Default) {
        val dictionary = if (this@displayChapterText == ChineseScript.TRADITIONAL) traditionalDisplay else simplifiedDisplay
        val result = StringBuilder(text.length)
        while (result.length < text.length) {
            yield()
            dictionary.appendUntil(text, result, minOf(result.length + 8192, text.length))
        }
        result.toString()
    }
}

private val simplifiedDisplay by lazy {
    DisplayDictionary(filterSimplifiedKeys, filterSimplifiedValues, displaySimplifiedPhrases)
}
private val traditionalDisplay by lazy {
    DisplayDictionary(filterTraditionalKeys, filterTraditionalValues, displayTraditionalPhrases)
}

private class DisplayDictionary(keys: String, values: String, tables: Array<String>) {
    private val characters = CharArray(65536).apply { for (i in keys.indices) this[keys[i].code] = values[i] }
    // A two-character key avoids allocating a substring for every character of a novel.
    // Tables are generated longest-first and a matched phrase is never converted a second time.
    private val phrases = tables.asSequence().flatMap { it.splitToSequence(' ') }.groupBy { prefix(it, 0) }

    private fun prefix(text: String, index: Int) = (text[index].code shl 16) or text[index + 1].code

    fun convert(text: String): String = buildString(text.length) { appendUntil(text, this, text.length) }

    // All entries have the same source and destination length, so no cursor translation is needed.
    fun appendUntil(text: String, output: StringBuilder, limit: Int) {
        var index = output.length
        while (index < limit) {
            val c = text[index]
            val phrase = if (c < '\u3400' || index + 1 == text.length) null else {
                phrases[prefix(text, index)]?.firstOrNull { text.regionMatches(index, it, 0, it.length / 2) }
            }
            if (phrase == null) {
                val mapped = characters[c.code]
                output.append(if (mapped == '\u0000') c else mapped)
                index++
            } else {
                val size = phrase.length / 2
                output.append(phrase, size, phrase.length)
                index += size
            }
        }
    }
}
