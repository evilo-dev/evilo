package crow.evilo.feature.reader

import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.PluginUrlPolicy
import crow.evilo.plugin.api.SourceRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The reader supplies plain text and language codes, never a guest operation or credentials. */
fun interface TextTranslator {
    suspend fun translate(paragraphs: List<String>): List<String>
}

enum class TranslationFailure { UNAVAILABLE, ACCESS, LIMIT, INVALID_RESPONSE }
class TranslationException(val reason: TranslationFailure) : Exception(reason.name)

private const val MAX_TEXT = 2_000_000
private const val MAX_SEGMENTS = 32_000
private const val BATCH_CHARS = 3_000
private const val BATCH_PARTS = 16
private val languageTag = Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8}){0,2}")

fun validTranslationLanguages(source: String, target: String, allowAuto: Boolean): Boolean =
    (allowAuto && source == "auto" || source.matches(languageTag)) && target.matches(languageTag) &&
        !source.equals(target, ignoreCase = true)

/** Custom services require HTTPS. The sole exception is keyless loopback for local model hosts. */
fun validTranslationEndpoint(endpoint: String, hasKey: Boolean): Boolean {
    if (endpoint.length !in 1..1024 || '?' in endpoint || '#' in endpoint || '%' in endpoint ||
        endpoint.any { it.code !in 33..126 }) return false
    val authority = endpoint.substringAfter("://", "").substringBefore('/')
    val local = !hasKey && authority.matches(Regex("(localhost|127\\.0\\.0\\.1|\\[::1])(:[0-9]{1,5})?"))
    return try {
        val url = PluginUrlPolicy.check(endpoint, allowHttp = local)
        url.port in 1..65535 && url.rawSegments.any { it.isNotBlank() }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { false }
}

/** Single-use configuration. Deliberately not a data class: no generated string representation of the key. */
class LibreTranslateClient(
    private val transport: BoundedHttpTransport,
    private val endpoint: String,
    private val source: String,
    private val target: String,
    private val apiKey: String = "",
) : TextTranslator {
    init {
        require(validTranslationEndpoint(endpoint, apiKey.isNotEmpty()))
        require(validTranslationLanguages(source, target, allowAuto = true))
        require(apiKey.length <= 512 && apiKey.none { it.isISOControl() })
    }

    override suspend fun translate(paragraphs: List<String>): List<String> {
        require(paragraphs.size in 1..BATCH_PARTS && paragraphs.sumOf { it.length } <= BATCH_CHARS)
        val body = buildJsonObject {
            put("q", if (paragraphs.size == 1) JsonPrimitive(paragraphs.single()) else JsonArray(paragraphs.map(::JsonPrimitive)))
            put("source", source)
            put("target", target)
            put("format", "text")
            if (apiKey.isNotEmpty()) put("api_key", apiKey)
        }
        try {
            val response = transport.fetchPrivate(SourceRequest(endpoint, "POST",
                mapOf("Content-Type" to "application/json", "Accept" to "application/json"), body.toString()), 128 * 1024)
            when (response.statusCode) {
                401, 403 -> throw TranslationException(TranslationFailure.ACCESS)
                413, 429 -> throw TranslationException(TranslationFailure.LIMIT)
                200 -> Unit
                else -> throw TranslationException(TranslationFailure.UNAVAILABLE)
            }
            val result = Json.parseToJsonElement(response.bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject["translatedText"]
            val values = if (result is JsonArray) result else listOf(result)
            if (values.size != paragraphs.size) throw TranslationException(TranslationFailure.INVALID_RESPONSE)
            return values.map { value ->
                if (value !is JsonPrimitive || !value.isString || value.content.isBlank()) {
                    throw TranslationException(TranslationFailure.INVALID_RESPONSE)
                }
                value.content
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: TranslationException) { throw failure }
        catch (_: Exception) {
            // Server error messages, parse failures and HTTP exceptions can echo the text or key.
            throw TranslationException(TranslationFailure.UNAVAILABLE)
        }
    }
}

/** Paragraph boundaries are exact. Within a translated paragraph, estimate the original character proportionally. */
class TranslatedChapter internal constructor(
    val text: String,
    private val sourceEnds: IntArray,
    private val displayEnds: IntArray,
) {
    fun sourceOffset(display: Int): Int = map(display, displayEnds, sourceEnds)
    fun displayOffset(source: Int): Int = readerTextAnchor(text, map(source, sourceEnds, displayEnds))

    private fun map(position: Int, from: IntArray, to: IntArray): Int {
        val value = position.coerceIn(0, from.last())
        var low = 0
        var high = from.lastIndex
        while (low < high) {
            val mid = (low + high) ushr 1
            if (from[mid] < value) low = mid + 1 else high = mid
        }
        val i = low
        if (from[i] == value) return to[i]
        val progress = (value - from[i - 1]).toLong() * (to[i] - to[i - 1])
        return to[i - 1] + (progress / (from[i] - from[i - 1])).toInt()
    }
}

/** Preserve blank lines, indentation and CRLF. Split very long paragraphs without splitting a surrogate pair. */
private fun translationRanges(text: String): List<IntRange> = buildList {
    var start = 0
    while (start < text.length) {
        while (start < text.length && text[start].isWhitespace()) start++
        if (start == text.length) break
        if (size >= MAX_SEGMENTS) throw TranslationException(TranslationFailure.LIMIT)
        val limit = readerTextAnchor(text, minOf(text.length, start + BATCH_CHARS))
        var end = start
        var lastBreak = -1
        while (end < limit && text[end] != '\r' && text[end] != '\n') {
            if (text[end].isWhitespace() || text[end] in "。！？.!?") lastBreak = end + 1
            end++
        }
        if (end == limit && end < text.length && lastBreak > start + BATCH_CHARS / 2) end = lastBreak
        while (end > start && text[end - 1].isWhitespace()) end--
        add(start until end)
        start = end
    }
}

suspend fun translateChapter(
    original: String,
    translator: TextTranslator,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
): TranslatedChapter {
    if (original.length > MAX_TEXT) throw TranslationException(TranslationFailure.LIMIT)
    val ranges = translationRanges(original)
    val output = StringBuilder()
    val sourceEnds = mutableListOf(0)
    val displayEnds = mutableListOf(0)
    fun append(end: Int, value: String) {
        if (output.length + value.length > MAX_TEXT) throw TranslationException(TranslationFailure.LIMIT)
        output.append(value)
        sourceEnds.add(end)
        displayEnds.add(output.length)
    }
    fun whitespace(until: Int) {
        if (until > sourceEnds.last()) append(until, original.substring(sourceEnds.last(), until))
    }
    var done = 0
    onProgress(0, ranges.size)
    while (done < ranges.size) {
        currentCoroutineContext().ensureActive()
        val batch = ArrayList<String>(BATCH_PARTS)
        var length = 0
        while (batch.size < BATCH_PARTS && done + batch.size < ranges.size) {
            val range = ranges[done + batch.size]
            length += range.last - range.first + 1
            if (length > BATCH_CHARS) break
            batch.add(original.substring(range))
        }
        val translated = translator.translate(batch)
        currentCoroutineContext().ensureActive()
        if (translated.size != batch.size || translated.any { it.isBlank() }) {
            throw TranslationException(TranslationFailure.INVALID_RESPONSE)
        }
        for (part in translated) {
            val range = ranges[done++]
            whitespace(range.first)
            append(range.last + 1, part.trim())
        }
        onProgress(done, ranges.size)
    }
    whitespace(original.length)
    return TranslatedChapter(output.toString(), sourceEnds.toIntArray(), displayEnds.toIntArray())
}
