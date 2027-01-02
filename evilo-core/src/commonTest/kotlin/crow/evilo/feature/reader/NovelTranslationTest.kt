package crow.evilo.feature.reader

import crow.evilo.network.ktor.BoundedHttpTransport
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelTranslationTest {
    @Test
    fun differentLengthsKeepParagraphBreaksAndMapReadingProgressToTheSource() = runTest {
        val text = "  Before\r\n\r\nAfter the end.\n"
        val output = translateChapter(text, { parts ->
            assertEquals(listOf("Before", "After the end."), parts)
            listOf("之前", "结束之后。")
        })
        assertEquals("  之前\r\n\r\n结束之后。\n", output.text)
        assertEquals(text.indexOf("After"), output.sourceOffset(output.text.indexOf("结束")))
        assertEquals(output.text.indexOf("结束"), output.displayOffset(text.indexOf("After")))
        assertEquals(text.length, output.sourceOffset(output.text.length))
        assertEquals(0, output.displayOffset(-1))
        assertTrue((0..text.length).map(output::displayOffset).zipWithNext().all { (a, b) -> a <= b })
    }

    @Test
    fun boundedBatchesPreserveEmojiAndStopAtCancellation() = runTest {
        val text = "a".repeat(2999) + "📚" + "本".repeat(3100) + "\n  \n" + "more\n".repeat(40)
        val calls = mutableListOf<Int>()
        val result = translateChapter(text, { batch ->
            assertTrue(batch.size in 1..16 && batch.sumOf(String::length) <= 3000)
            assertTrue(batch.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
            calls += batch.size
            batch
        })
        assertTrue(calls.size >= 4)
        assertEquals(text, result.text)
        var count = 0
        assertFailsWith<CancellationException> {
            translateChapter(text, { count++; throw CancellationException() })
        }
        assertEquals(1, count)
        assertFailsWith<TranslationException> { translateChapter(text, { emptyList() }) }
    }

    @Test
    fun serviceValidationNeverSendsAKeyOverCleartextOrAcceptsUrlCredentials() {
        assertTrue(validTranslationEndpoint("https://example.invalid/translate", true))
        assertTrue(validTranslationEndpoint("http://127.0.0.1:5000/translate", false))
        assertTrue(validTranslationEndpoint("http://localhost:5000/translate", false))
        assertFalse(validTranslationEndpoint("http://localhost:5000/translate", true))
        for (endpoint in listOf("http://localhost.invalid/translate", "http://example.invalid/translate",
            "https://key@example.invalid/translate", "https://example.invalid/translate?key=secret",
            "https://example.invalid/a/../translate", "https://example.invalid/translate#key")) {
            assertFalse(validTranslationEndpoint(endpoint, false), endpoint)
        }
        assertTrue(validTranslationLanguages("auto", "zh", allowAuto = true))
        assertFalse(validTranslationLanguages("auto", "zh", allowAuto = false))
        assertTrue(validTranslationLanguages("pt-BR", "zh-Hant", allowAuto = false))
        assertFalse(validTranslationLanguages("en", "EN", allowAuto = true))
        assertFalse(validTranslationLanguages("ja", "auto", allowAuto = true))
    }

    @Test
    fun serviceReceivesOnlyTheSelectedTextAndLanguageArguments() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine { request ->
            assertEquals("POST", request.method.value)
            assertEquals("https://example.invalid/translate", request.url.toString())
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            val data = Json.parseToJsonElement(body).jsonObject
            assertEquals(setOf("q", "source", "target", "format", "api_key"), data.keys)
            assertEquals("text", data.getValue("format").jsonPrimitive.content)
            assertEquals("test-value", data.getValue("api_key").jsonPrimitive.content)
            assertEquals(listOf("First", "Next"), data.getValue("q").jsonArray.map { it.jsonPrimitive.content })
            respond("""{"translatedText":["第一","第二"]}""")
        }), requestTimeoutMillis = 0, debugLogging = true)
        try {
            val client = LibreTranslateClient(transport, "https://example.invalid/translate", "en", "zh", "test-value")
            assertEquals("第一\n第二", translateChapter("First\nNext", client).text)
        } finally { transport.close() }
    }

    @Test
    fun errorsAreRedactedAndRedirectsAreNotFollowed() = runTest {
        for (status in listOf(200, 307, 403, 429, 500)) {
            var requests = 0
            val transport = BoundedHttpTransport(HttpClient(MockEngine {
                requests++
                respond("""{"error":"private text","translatedText":null}""", HttpStatusCode.fromValue(status),
                    headersOf("Location", "https://other.invalid/translate"))
            }) { followRedirects = false }, requestTimeoutMillis = 0, debugLogging = true)
            try {
                val translator = LibreTranslateClient(transport, "https://test.invalid/translate", "en", "es")
                val error = assertFailsWith<TranslationException> { translateChapter("private text", translator) }
                assertEquals(1, requests)
                assertFalse(error.toString().contains("private text"))
                assertEquals(null, error.cause)
                if (status == 403) assertEquals(TranslationFailure.ACCESS, error.reason)
                if (status == 429) assertEquals(TranslationFailure.LIMIT, error.reason)
            } finally { transport.close() }
        }
    }
}
