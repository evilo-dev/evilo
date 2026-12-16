@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package crow.evilo.network.ktor

import kotlin.js.JsArray
import kotlin.js.JsNumber
import kotlin.js.set
import kotlin.js.toJsNumber

internal actual fun decodeCharsetBytes(bytes: ByteArray, charsetName: String): String? =
    try {
        val array = JsArray<JsNumber>()
        for (i in bytes.indices) {
            array[i] = (bytes[i].toInt() and 0xFF).toJsNumber()
        }
        decodeWithWasmTextDecoder(array, charsetName)
    } catch (_: Throwable) {
        null
    }

private fun decodeWithWasmTextDecoder(bytes: JsArray<JsNumber>, charsetName: String): String =
    js("new TextDecoder(charsetName, { fatal: false }).decode(new Uint8Array(bytes))")
