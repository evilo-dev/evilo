package crow.evilo.network.ktor

import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array

internal actual fun decodeCharsetBytes(bytes: ByteArray, charsetName: String): String? =
    try {
        val int8 = Int8Array(bytes.toTypedArray())
        val uint8 = Uint8Array(int8.buffer, int8.byteOffset, int8.byteLength)
        decodeWithBrowserTextDecoder(uint8, charsetName)
    } catch (_: Throwable) {
        null
    }

@Suppress("UNUSED_PARAMETER")
private fun decodeWithBrowserTextDecoder(bytes: Uint8Array, charsetName: String): String =
    js("new TextDecoder(charsetName, { fatal: false }).decode(bytes)")
