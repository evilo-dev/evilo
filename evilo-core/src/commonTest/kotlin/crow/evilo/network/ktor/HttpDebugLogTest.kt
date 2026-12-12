package crow.evilo.network.ktor

import crow.evilo.plugin.api.SourceRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpDebugLogTest {

    private fun request(method: String = "GET", body: String? = null, headers: Map<String, String> = emptyMap()) =
        SourceRequest(url = "https://api.example.com/works?page=2&token=secret-value",
            method = method, headers = headers, body = body)

    @Test
    fun requestIsBoxedWithMethodUrlHeadersAndPrettyJson() {
        val lines = mutableListOf<String>()
        val logger = HttpDebugLogger { lines += it }
        logger.begin(request(method = "POST", body = """{"title":"Dune","ids":[1,2]}""",
            headers = mapOf("Accept" to "application/json", "Content-Type" to "application/json")))
        val output = lines.joinToString("\n")
        assertTrue(output.startsWith("[evilo-http] ┌─ HTTP Request "))
        assertTrue(output.endsWith("┘"))
        assertTrue("POST https://api.example.com/works?page=2&token=****" in output)
        assertTrue("Accept: application/json" in output)
        assertTrue("Content-Type: application/json" in output)
        assertTrue("\"title\": \"Dune\"" in output)
        assertTrue("\"ids\": [" in output)
    }

    @Test
    fun responseShowsStatusHeadersBodyAndElapsedTime() {
        val lines = mutableListOf<String>()
        val logger = HttpDebugLogger { lines += it }
        val exchange = logger.begin(request())
        lines.clear()
        exchange.response(200, "OK", mapOf("Content-Type" to "application/json"),
            """{"chapters":["one","two"]}""".encodeToByteArray(), 30, 123)
        val output = lines.joinToString("\n")
        assertTrue(output.startsWith("[evilo-http] ┌─ HTTP Response 200 OK · 123 ms "))
        assertTrue("GET https://api.example.com/works?page=2&token=****" in output)
        assertTrue("Content-Type: application/json" in output)
        assertTrue("\"chapters\": [" in output)
        assertTrue("Body · 30 B" in output)
    }

    @Test
    fun credentialsNeverReachTheLog() {
        val lines = mutableListOf<String>()
        val logger = HttpDebugLogger { lines += it }
        val exchange = logger.begin(request(headers = mapOf(
            "Authorization" to "Bearer abc.def.ghi",
            "Cookie" to "session=should-not-appear",
            "X-Api-Key" to "top-secret",
            "Accept" to "text/plain",
        )))
        exchange.response(200, "OK", mapOf("Set-Cookie" to "a=b", "X-Request-Id" to "visible"), null, 0, 1)
        val output = lines.joinToString("\n")
        assertTrue("Authorization: Bearer ****" in output)
        assertTrue("Cookie: ****" in output)
        assertTrue("X-Api-Key: ****" in output)
        assertTrue("Set-Cookie: ****" in output)
        assertTrue("X-Request-Id: visible" in output)
        assertFalse("abc.def.ghi" in output)
        assertFalse("should-not-appear" in output)
        assertFalse("top-secret" in output)
    }

    @Test
    fun binaryBodiesAreSummarisedAndLongBodiesSayTheyWereTruncated() {
        val lines = mutableListOf<String>()
        val logger = HttpDebugLogger { lines += it }
        val exchange = logger.begin(request())
        lines.clear()
        exchange.response(200, "OK", mapOf("Content-Type" to "image/png"),
            byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47), 1024, 9)
        val output = lines.joinToString("\n")
        assertTrue("<binary>" in output)
        assertTrue("Body · 1024 B (showing 4 B)" in output)
        assertFalse("�" in output)
    }

    @Test
    fun failureKeepsTheMethodUrlAndCauseChain() {
        val lines = mutableListOf<String>()
        val logger = HttpDebugLogger { lines += it }
        val exchange = logger.begin(request())
        lines.clear()
        exchange.failure(IllegalStateException("timed out", IllegalArgumentException("no route")), 30_000)
        val output = lines.joinToString("\n")
        assertTrue("HTTP Failure · 30000 ms" in output)
        assertTrue("IllegalStateException: timed out ← IllegalArgumentException: no route" in output)
    }

    @Test
    fun redirectTargetsMaskSignedQueryValuesButKeepThePath() {
        assertEquals("https://cdn.example.com/fonts.json?signature=****&expires=123",
            redactHeader("Location", "https://cdn.example.com/fonts.json?signature=abc&expires=123"))
        assertEquals("visible", redactHeader("X-Request-Id", "visible"))
    }

    @Test
    fun sensitiveQueryKeysAreMaskedButThePathStaysReadable() {
        assertEquals("https://api.example.com/works/42?page=2&sign=****&access_key=****",
            redactUrl("https://api.example.com/works/42?page=2&sign=abc&access_key=xyz"))
        assertEquals("https://api.example.com/works/42", redactUrl("https://api.example.com/works/42"))
    }
}
