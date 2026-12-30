package crow.evilo.network.ktor

import crow.evilo.plugin.api.SOURCE_API_VERSION
import crow.evilo.plugin.api.SourceMetadata
import crow.evilo.plugin.api.SourceRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PluginNetworkPolicyTest {
    private val policy = PluginNetworkPolicy("test.plugin", allowHttp = false)

    @Test
    fun anyHostIsReachable() {
        for (url in listOf(
            "https://api.example.com/content/search",
            "https://anything.invalid/path",
            "https://a.b.example.org/x?y=1",
        )) assertEquals(url, policy.approve(SourceRequest(url)).url)
    }

    @Test
    fun anyMethodIsForwarded() {
        for (method in listOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE")) {
            val request = SourceRequest("https://api.example.com/content/items", method, body = "{}")
            assertEquals(method, policy.approve(request).method)
        }
    }

    @Test
    fun headersAreLowercasedAndKept() {
        val request = SourceRequest("https://api.example.com/content/items", headers = mapOf(
            "Content-Type" to "application/json", "AUTHORIZATION" to "abc",
        ))
        assertEquals(
            mapOf("content-type" to "application/json", "authorization" to "abc"),
            policy.approve(request).headers,
        )
    }

    @Test
    fun duplicateForbiddenAndMalformedHeadersAreRejected() {
        assertFailsWith<NetworkPolicyException> {
            policy.approve(SourceRequest("https://api.example.com/x", headers = mapOf("Accept" to "a", "accept" to "b")))
        }
        assertFailsWith<NetworkPolicyException> {
            policy.approve(SourceRequest("https://api.example.com/x", headers = mapOf("host" to "evil.invalid")))
        }
        assertFailsWith<NetworkPolicyException> {
            policy.approve(SourceRequest("https://api.example.com/x", headers = mapOf("accept" to "a\r\nCookie: b")))
        }
    }

    @Test
    fun requestBodyIsBoundedInBytes() {
        assertEquals("{}", policy.approve(SourceRequest("https://api.example.com/x", "POST", body = "{}")).body)
        assertFailsWith<NetworkPolicyException> {
            policy.approve(SourceRequest("https://api.example.com/x", "POST", body = "x".repeat(64 * 1024 + 1)))
        }
    }

    @Test
    fun cleartextNeedsTheSubscriptionConsent() {
        assertFailsWith<NetworkPolicyException> { policy.approve(SourceRequest("http://api.example.com/x")) }
        val permissive = PluginNetworkPolicy("test.plugin", allowHttp = true)
        assertEquals("http://api.example.com/x",
            permissive.approve(SourceRequest("http://api.example.com/x")).url.replace(":80", ""))
    }

    @Test
    fun credentialsTraversalAndNonHttpSchemesAreRejected() {
        for (url in listOf(
            "https://user@api.example.com/x",
            "https://api.example.com/%252e%252e/etc",
            "ftp://api.example.com/x",
            "not-a-url",
        )) assertFailsWith<NetworkPolicyException> { policy.approve(SourceRequest(url)) }
    }

    @Test
    fun sameOriginHttpsGetRedirectIsFollowedAndCrossOriginRedirectIsRejected() = runTest {
        val requests = mutableListOf<String>()
        val transport = BoundedHttpTransport(HttpClient(MockEngine { request ->
            requests += request.url.toString()
            when (request.url.encodedPath) {
                "/works/1" -> respond("", HttpStatusCode.Found, headersOf("Location", "/works/1/chapters"))
                "/works/1/chapters" -> respond("chapters")
                "/cross" -> respond("", HttpStatusCode.Found,
                    headersOf("Location", "https://other.example.com/works/1/chapters"))
                else -> respond("missing", HttpStatusCode.NotFound)
            }
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val metadata = SourceMetadata("test.plugin", "Test", "en", "1", SOURCE_API_VERSION)
        val http = PluginHttpClient(transport, policy)
        try {
            val redirected = http.execute(metadata, SourceRequest("https://api.example.com/works/1"))
            assertEquals("https://api.example.com/works/1", redirected.url)
            assertEquals(200, redirected.statusCode)
            assertEquals("chapters", redirected.body)
            assertEquals(listOf(
                "https://api.example.com/works/1",
                "https://api.example.com/works/1/chapters",
            ), requests)

            val failure = assertFailsWith<HttpRedirectRejectedException> {
                http.execute(metadata, SourceRequest("https://api.example.com/cross"))
            }
            assertEquals(302, failure.statusCode)
            assertEquals(3, requests.size)
        } finally { transport.close() }
    }

    @Test
    fun approvedStreamRequestAllowsSafeHeadersAndRejectsForbiddenHeaders() {
        val transport = BoundedHttpTransport(HttpClient(MockEngine { respond("") }) { followRedirects = false }, requestTimeoutMillis = 0)
        try {
            val http = PluginHttpClient(transport, policy)
            val approved = http.approvedStreamRequest(
                "https://stream.example.com/episode.m3u8",
                mapOf("User-Agent" to "evilo", "Referer" to "https://example.com/"),
            )
            assertEquals("https://stream.example.com/episode.m3u8", approved.url)
            assertEquals(mapOf("user-agent" to "evilo", "referer" to "https://example.com/"), approved.headers)
            assertFailsWith<NetworkPolicyException> {
                http.approvedStreamRequest(
                    "https://stream.example.com/episode.m3u8",
                    mapOf("Cookie" to "session=secret"),
                )
            }
        } finally { transport.close() }
    }

    @Test
    fun imageFetchUsesTheApprovedHeadersWithoutInsertingAnAppIdentity() = runTest {
        val agents = mutableListOf<String?>()
        val transport = BoundedHttpTransport(HttpClient(MockEngine { request ->
            agents += request.headers["User-Agent"]
            respond("image", HttpStatusCode.OK)
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        try {
            val client = PluginHttpClient(transport, policy)
            val url = "https://images.example.com/cover.png?size=large"
            for (headers in listOf(emptyMap(), mapOf("User-Agent" to "ExampleImages/1"))) {
                val approved = client.approvedImageRequest(url, headers)
                client.imageBytes(approved.url, approved.headers)
                assertEquals(approved.headers["user-agent"], agents.last())
            }
            assertFailsWith<NetworkPolicyException> { client.imageBytes(url, mapOf("Cookie" to "blocked")) }
            assertEquals(listOf(null, "ExampleImages/1"), agents)
        } finally { transport.close() }
    }

    @Test
    fun imageRequestFailureReportsTheStatus() = runTest {
        var requests = 0
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            requests++
            respond("denied", HttpStatusCode.Forbidden)
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        try {
            assertEquals(403, assertFailsWith<HttpStatusException> {
                PluginHttpClient(transport, policy).imageBytes("https://images.example.com/cover.png", emptyMap())
            }.statusCode)
            assertEquals(1, requests)
        } finally { transport.close() }
    }
}
