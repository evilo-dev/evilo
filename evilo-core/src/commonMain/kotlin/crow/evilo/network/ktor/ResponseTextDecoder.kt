package crow.evilo.network.ktor

internal expect fun decodeCharsetBytes(bytes: ByteArray, charsetName: String): String?

/**
 * Decodes an HTTP response body into text.
 *
 * Strict UTF-8 is preferred by default; when a response explicitly declares a non-UTF-8
 * charset (for example `charset=gbk`) or contains non-UTF-8 bytes (such as CopyManga's
 * GBK-encoded light novel `.txt` files served as `binary/octet-stream`), it falls back to
 * `GB18030` before permissive UTF-8 replacement decoding.
 */
internal fun decodeHttpResponseText(bytes: ByteArray, headers: Map<String, String>): String {
    if (bytes.isEmpty()) return ""
    val declared = parseContentTypeCharset(headers)
    if (declared != null && !declared.equals("utf-8", ignoreCase = true) && !declared.equals("utf8", ignoreCase = true)) {
        decodeCharsetBytes(bytes, declared)?.let { return it }
    }
    return try {
        bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        decodeCharsetBytes(bytes, "GB18030") ?: bytes.decodeToString(throwOnInvalidSequence = false)
    }
}

internal fun parseContentTypeCharset(headers: Map<String, String>): String? {
    val contentType = headers.entries.firstOrNull { it.key.equals("content-type", ignoreCase = true) }?.value ?: return null
    for (part in contentType.split(';').drop(1)) {
        val trimmed = part.trim()
        if (trimmed.startsWith("charset=", ignoreCase = true)) {
            val value = trimmed.substringAfter('=').trim().trim('"', '\'')
            if (value.isNotEmpty()) return value
        }
    }
    return null
}
