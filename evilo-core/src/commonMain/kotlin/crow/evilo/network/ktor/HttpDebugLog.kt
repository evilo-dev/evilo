package crow.evilo.network.ktor

import crow.evilo.plugin.api.SourceRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Debug-only HTTP tracing. Bodies are sampled, JSON is indented, and secrets never reach the log. */
internal const val HttpDebugBodyLimit = 4096
private const val HttpDebugBoxWidth = 112
private const val HttpDebugIndent = "  "

private val PrettyJson = Json { prettyPrint = true }
private val SensitiveHeaderNames = setOf("authorization", "proxy-authorization", "cookie", "set-cookie")
private val SensitiveHeaderFragments = listOf("token", "secret", "password", "api-key", "apikey", "auth", "session")
private val SensitiveQueryKeys = listOf("token", "secret", "password", "api_key", "apikey", "key", "sign", "signature",
    "sig", "auth", "session", "code")

internal class HttpDebugLogger(private val write: (String) -> Unit = ::println) {

    fun begin(request: SourceRequest): HttpDebugExchange {
        val url = redactUrl(request.url)
        val lines = mutableListOf<String>()
        lines += "${request.method} $url"
        lines.addHeaders(request.headers)
        request.body?.takeIf(String::isNotEmpty)?.let { body ->
            val encoded = body.encodeToByteArray()
            lines += ""
            lines += "Body · ${encoded.size} B"
            lines.addBody(encoded.copyOf(minOf(encoded.size, HttpDebugBodyLimit)), encoded.size.toLong(),
                contentTypeOf(request.headers))
        }
        write(box("HTTP Request", lines))
        return HttpDebugExchange(request.method, url, write)
    }
}

internal class HttpDebugExchange(
    private val method: String,
    private val url: String,
    private val write: (String) -> Unit,
) {

    fun response(status: Int, reason: String, headers: Map<String, String>, sample: ByteArray?,
        totalBytes: Long, elapsedMillis: Long) {
        val lines = mutableListOf<String>()
        lines += "$method $url"
        lines += ""
        lines.addHeaders(headers)
        if (sample != null) {
            lines += ""
            lines += "Body · $totalBytes B" + if (totalBytes > sample.size) " (showing ${sample.size} B)" else ""
            lines.addBody(sample, totalBytes, contentTypeOf(headers))
        }
        write(box("HTTP Response $status${if (reason.isBlank()) "" else " $reason"} · $elapsedMillis ms", lines))
    }

    fun failure(failure: Throwable, elapsedMillis: Long) {
        val chain = generateSequence<Throwable>(failure) { it.cause }.take(4)
            .joinToString(" ← ") { "${it::class.simpleName ?: "Error"}: ${it.message.orEmpty()}" }
        write(box("HTTP Failure · $elapsedMillis ms", listOf("$method $url", "", chain)))
    }
}

private fun MutableList<String>.addHeaders(headers: Map<String, String>) {
    if (headers.isEmpty()) {
        add("Headers · none")
        return
    }
    add("Headers")
    headers.entries.sortedBy { it.key.lowercase() }.forEach { (name, value) ->
        add("$HttpDebugIndent$name: ${redactHeader(name, value)}")
    }
}

private fun MutableList<String>.addBody(bytes: ByteArray, totalBytes: Long, contentType: String?) {
    val textual = contentType?.let {
        it.startsWith("text/", ignoreCase = true) || it.contains("json", ignoreCase = true) ||
            it.contains("xml", ignoreCase = true) || it.contains("javascript", ignoreCase = true) ||
            it.contains("x-www-form-urlencoded", ignoreCase = true)
    } ?: looksTextual(bytes)
    if (!textual) {
        add("$HttpDebugIndent<binary>")
        return
    }
    val decoded = bytes.decodeToString(throwOnInvalidSequence = false)
    val body = if (contentType?.contains("json", ignoreCase = true) == true) prettyJson(decoded) ?: decoded else decoded
    body.split('\n').forEach { add("$HttpDebugIndent$it") }
    if (totalBytes > bytes.size) add("$HttpDebugIndent… ${totalBytes - bytes.size} more bytes")
}

private fun looksTextual(bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return true
    val control = bytes.count { it < 0x20 && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte() }
    return control * 10 <= bytes.size
}

private fun prettyJson(value: String): String? = try {
    PrettyJson.encodeToString(JsonElement.serializer(), PrettyJson.parseToJsonElement(value))
} catch (_: Exception) {
    null
}

private fun contentTypeOf(headers: Map<String, String>): String? =
    headers.entries.firstOrNull { it.key.equals("content-type", ignoreCase = true) }?.value

internal fun redactHeader(name: String, value: String): String {
    val normalized = name.lowercase()
    val sensitive = normalized in SensitiveHeaderNames || SensitiveHeaderFragments.any { normalized.contains(it) }
    if (sensitive) {
        // Retain a credential scheme so a wrong or missing scheme is still visible.
        val scheme = value.substringBefore(' ', missingDelimiterValue = "")
        return if (scheme.isNotEmpty() && scheme.all { it.isLetter() } && value.contains(' ')) "$scheme ****" else "****"
    }
    // Redirect targets can carry short-lived signatures; keep the path, mask the credentials.
    return if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
        redactUrl(value)
    } else value
}

/** Masks query values, not paths: an approved interface stays readable, its credentials do not. */
internal fun redactUrl(url: String): String {
    val queryStart = url.indexOf('?')
    if (queryStart < 0) return url
    val queryEnd = url.indexOf('#', queryStart).let { if (it < 0) url.length else it }
    val base = url.substring(0, queryStart + 1)
    val query = url.substring(queryStart + 1, queryEnd)
    val fragment = url.substring(queryEnd)
    val redacted = query.split('&').joinToString("&") { pair ->
        val separator = pair.indexOf('=')
        if (separator <= 0) pair else {
            val key = pair.substring(0, separator)
            val normalized = key.lowercase()
            if (SensitiveQueryKeys.any { normalized.contains(it) }) "$key=****" else pair
        }
    }
    return base + redacted + fragment
}

private fun box(title: String, lines: List<String>): String {
    val innerWidth = HttpDebugBoxWidth - 4
    val wrapped = lines.flatMap { line ->
        if (line.isEmpty()) listOf("") else line.split('\n').flatMap { it.chunked(innerWidth.coerceAtLeast(1)) }
    }
    val heading = "─ $title "
    val fill = (HttpDebugBoxWidth - 2 - heading.length).coerceAtLeast(0)
    return buildString {
        append("[evilo-http] ")
        append('┌').append(heading).append("─".repeat(fill)).append("┐\n")
        wrapped.forEachIndexed { index, line ->
            append("│ ").append(line.take(innerWidth).padEnd(innerWidth)).append(" │")
            if (index != wrapped.lastIndex) append('\n')
        }
        if (wrapped.isNotEmpty()) append('\n')
        append('└').append("─".repeat(HttpDebugBoxWidth - 2)).append('┘')
    }
}
