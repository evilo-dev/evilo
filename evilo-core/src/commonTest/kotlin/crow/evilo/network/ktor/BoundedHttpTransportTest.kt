package crow.evilo.network.ktor

import kotlinx.coroutines.Dispatchers

import crow.evilo.plugin.api.SOURCE_API_VERSION
import crow.evilo.plugin.api.SourceMetadata
import crow.evilo.plugin.api.SourceRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.delay
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.launch
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

class BoundedHttpTransportTest {
    @Test
    fun responseBodiesAreBoundedEvenWithoutAContentLength() = runTest {
        val client = HttpClient(MockEngine { respond("12345") }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            val response = transport.fetch("https://example.com/", emptyMap(), 5)
            assertContentEquals("12345".encodeToByteArray(), response.bytes)
            assertFailsWith<IllegalStateException> { transport.fetch("https://example.com/", emptyMap(), 4) }
        } finally {
            transport.close()
        }
    }

    @Test
    fun redirectsAreRejectedBeforeTheirBodyIsDelivered() = runTest {
        val client = HttpClient(MockEngine { respond("redirect", HttpStatusCode.Found, headersOf("Location", "https://other.invalid/")) }) {
            followRedirects = false
        }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        var delivered = false
        try {
            assertFailsWith<IllegalStateException> {
                transport.stream("https://example.com/", emptyMap(), 1024) { _, _, _ -> delivered = true }
            }
            assertFalse(delivered)
        } finally {
            transport.close()
        }
    }

    @Test
    fun claimedOversizeResponsesFailBeforeReadingBytes() = runTest {
        val client = HttpClient(MockEngine { respond("body", headers = headersOf("Content-Length", "1000")) }) {
            followRedirects = false
        }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            assertFailsWith<IllegalStateException> { transport.fetch("https://example.com/", emptyMap(), 10) }
        } finally {
            transport.close()
        }
    }

    @Test
    fun sourceRequestsDoNotAcquireUnapprovedHeadersOrHosts() = runTest {
        var requests = 0
        val client = HttpClient(MockEngine { request ->
            requests++
            assertEquals("application/json", request.headers["accept"])
            assertFalse(request.headers.contains("Authorization"))
            respond("{}")
        }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        val policy = SourceNetworkPolicy("source", setOf("https://api.example.com"), emptySet(), "UA")
        val http = PolicySourceHttpClient(transport, policy)
        val metadata = SourceMetadata("source", "Source", "en", "1", SOURCE_API_VERSION)
        try {
            http.execute(metadata, SourceRequest("https://api.example.com/content/items", headers = mapOf("accept" to "application/json")))
            assertFailsWith<IllegalArgumentException> {
                http.execute(metadata, SourceRequest("https://other.invalid/content/items"))
            }
            assertEquals(1, requests)
        } finally {
            transport.close()
        }
    }

    @Test
    fun callerCancellationIsNotConvertedToAnHttpError() = runTest {
        val client = HttpClient(MockEngine { throw CancellationException("Cancelled HTTP.") }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            assertFailsWith<CancellationException> { transport.fetch("https://example.com/", emptyMap(), 1024) }
        } finally {
            transport.close()
        }
    }

    @Test
    fun redirectsAndByteLimitsKeepTypedStatusInformation() = runTest {
        var redirect = true
        val client = HttpClient(MockEngine {
            if (redirect) respond("redirect", HttpStatusCode.Found)
            else respond("oversized", HttpStatusCode.Forbidden)
        }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            assertEquals(302, assertFailsWith<HttpRedirectRejectedException> { transport.fetch("https://example.com/", emptyMap(), 4) }.statusCode)
            redirect = false
            val limit = assertFailsWith<HttpResponseLimitException> { transport.fetch("https://example.com/", emptyMap(), 4) }
            assertEquals(403, limit.statusCode)
            assertEquals(4L, limit.maxBytes)
        } finally { transport.close() }
    }

    @Test
    fun hostAssetRedirectsRequireApprovalAndDoNotForwardCredentials() = runTest {
        var count = 0
        val client = HttpClient(MockEngine { request ->
            count++
            assertFalse(request.headers.contains("Authorization"))
            assertFalse(request.headers.contains("Cookie"))
            if (count == 1) respond("not font data", HttpStatusCode.Found,
                headersOf("Location", "https://cdn.example.com/font.ttf"))
            else respond("font")
        }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        val progress = mutableListOf<Long>()
        try {
            val bytes = transport.download("https://example.com/font", 4,
                { it in setOf("https://example.com/font", "https://cdn.example.com/font.ttf") }, progress::add)
            assertEquals("font", bytes.decodeToString())
            assertEquals(2, count)
            assertEquals(4L, progress.last())
        } finally { transport.close() }
    }

    @Test
    fun hostAssetsRejectUnapprovedRedirectsOversizeAndStatusFailures() = runTest {
        var mode = 0
        var requests = 0
        val client = HttpClient(MockEngine {
            requests++
            when (mode) {
                0 -> respond("", HttpStatusCode.Found, headersOf("Location", "https://unapproved.example/font"))
                1 -> respond("12345")
                else -> respond("error", HttpStatusCode.Forbidden)
            }
        }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            assertFailsWith<IllegalArgumentException> {
                transport.download("https://example.com/font", 4, { it == "https://example.com/font" }) {}
            }
            assertEquals(1, requests)
            mode = 1
            assertEquals(FontDownloadRule.RESPONSE_LIMIT, assertFailsWith<FontDownloadException> {
                transport.download("https://example.com/font", 4, { true }) {}
            }.rule)
            mode = 2
            val statusFailure = assertFailsWith<FontDownloadException> {
                transport.download("https://example.com/font", 4, { true }) {}
            }
            assertEquals(FontDownloadRule.HTTP_STATUS, statusFailure.rule)
            assertEquals(403, statusFailure.statusCode)
        } finally { transport.close() }
    }

    @Test
    fun fontBodyCanTakeMoreThanThirtySecondsWithoutChangingOrdinaryRequestLimits() = runTest {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/font") {
                val timeout = request.getCapabilityOrNull(HttpTimeoutCapability)!!
                assertEquals(120_000L, timeout.requestTimeoutMillis)
                assertEquals(30_000L, timeout.connectTimeoutMillis)
                assertEquals(60_000L, timeout.socketTimeoutMillis)
                val body = ByteChannel(autoFlush = true)
                backgroundScope.launch {
                    body.writeFully("fo".encodeToByteArray())
                    delay(45_000)
                    body.writeFully("nt".encodeToByteArray())
                    body.close()
                }
                respond(body)
            } else {
                assertEquals(null, request.getCapabilityOrNull(HttpTimeoutCapability))
                delay(45_000)
                respond("data")
            }
        }
        engine.config.dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
        val transport = BoundedHttpTransport(HttpClient(engine) { followRedirects = false })
        try {
            assertEquals("font", transport.download("https://example.com/font", 4, { true }) {}.decodeToString())
            assertFailsWith<HttpTransportTimeoutException> { transport.fetch("https://example.com/data", emptyMap(), 4) }
        } finally { transport.close() }
    }

    @Test
    fun fontTransfersStillHaveABoundedTwoMinuteDeadline() = runTest {
        val engine = MockEngine {
            delay(121_000)
            respond("font")
        }
        engine.config.dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
        val transport = BoundedHttpTransport(HttpClient(engine) { followRedirects = false })
        try {
            val failure = assertFailsWith<FontDownloadException> {
                transport.download("https://example.com/font", 4, { true }) {}
            }
            assertEquals(FontDownloadRule.TIMEOUT, failure.rule)
            assertEquals(120_000L, failure.timeoutMillis)
        } finally { transport.close() }
    }

    @Test
    fun fontKtorTimeoutsKeepSafeDetailsAndDoNotBecomeCancellationOrUrlPolicyFailures() = runTest {
        var requestCancellation = false
        val client = HttpClient(MockEngine { request ->
            val timeout = HttpRequestTimeoutException(request)
            if (requestCancellation) throw CancellationException("private token", timeout)
            throw timeout
        }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        try {
            repeat(2) {
                val failure = assertFailsWith<FontDownloadException> {
                    transport.download("https://example.com/font?token=private", 4, { true }) {}
                }
                assertEquals(FontDownloadRule.TIMEOUT, failure.rule)
                assertEquals(120_000L, failure.timeoutMillis)
                assertEquals("https://example.com:443", failure.origin)
                assertFalse(failure.message.orEmpty().contains("private"))
                assertEquals(null, failure.cause)
                requestCancellation = true
            }
        } finally { transport.close() }
    }

    @Test
    fun fontCallerCancellationIsStillCancellation() = runTest {
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            throw CancellationException("User canceled")
        }), requestTimeoutMillis = 0)
        try {
            assertFailsWith<CancellationException> { transport.download("https://example.com/font", 4, { true }) {} }
        } finally { transport.close() }
    }

    @Test
    fun sinkFailuresAreNotRenamedAsNetworkFailures() = runTest {
        val client = HttpClient(MockEngine { respond("data") }) { followRedirects = false }
        val transport = BoundedHttpTransport(client, requestTimeoutMillis = 0)
        val failure = IllegalStateException("Artifact storage failed.")
        try {
            assertSame(failure, assertFailsWith<IllegalStateException> {
                transport.stream("https://example.com/", emptyMap(), 1024) { _, _, _ -> throw failure }
            })
        } finally { transport.close() }
    }

    @Test
    fun assertionErrorsPropagateWhileRecoverableEngineFailuresBecomeHttpNetworkException() = runTest {
        val assertionTransport = BoundedHttpTransport(HttpClient(MockEngine {
            throw AssertionError("Programmer invariant broken")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val networkTransport = BoundedHttpTransport(HttpClient(MockEngine {
            throw IllegalStateException("Failed to fetch")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        try {
            assertFailsWith<AssertionError> { assertionTransport.fetch("https://example.com/", emptyMap(), 1024) }
            assertFailsWith<HttpNetworkException> { networkTransport.fetch("https://example.com/", emptyMap(), 1024) }
        } finally {
            assertionTransport.close()
            networkTransport.close()
        }
    }
}
