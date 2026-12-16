package crow.evilo.network.ktor

import java.nio.charset.Charset

internal actual fun decodeCharsetBytes(bytes: ByteArray, charsetName: String): String? =
    try {
        String(bytes, Charset.forName(charsetName))
    } catch (_: Throwable) {
        null
    }
