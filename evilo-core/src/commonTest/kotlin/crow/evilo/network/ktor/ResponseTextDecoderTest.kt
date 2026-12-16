package crow.evilo.network.ktor

import kotlin.test.Test
import kotlin.test.assertEquals

class ResponseTextDecoderTest {
    @Test
    fun decodesUtf8ByDefault() {
        val text = "第一卷 序 Hello AO3"
        assertEquals(text, decodeHttpResponseText(text.encodeToByteArray(), mapOf("Content-Type" to "text/plain; charset=utf-8")))
    }

    @Test
    fun decodesGbkNovelBytesWhenServedAsOctetStream() {
        // GBK bytes for "第一卷 序"
        val gbkBytes = byteArrayOf(
            0xB5.toByte(), 0xDA.toByte(), // 第
            0xD2.toByte(), 0xBB.toByte(), // 一
            0xBE.toByte(), 0xED.toByte(), // 卷
            0x20.toByte(),                // ' '
            0xD0.toByte(), 0xF2.toByte(), // 序
        )
        assertEquals(
            "第一卷 序",
            decodeHttpResponseText(gbkBytes, mapOf("Content-Type" to "binary/octet-stream")),
        )
    }

    @Test
    fun parsesExplicitCharsetFromContentType() {
        assertEquals("gbk", parseContentTypeCharset(mapOf("Content-Type" to "text/plain; charset=\"gbk\"")))
        assertEquals("utf-8", parseContentTypeCharset(mapOf("content-type" to "text/html; charset=utf-8")))
        assertEquals(null, parseContentTypeCharset(mapOf("Content-Type" to "application/json")))
    }
}
