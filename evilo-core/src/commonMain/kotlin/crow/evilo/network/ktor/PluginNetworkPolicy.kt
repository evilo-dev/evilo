package crow.evilo.network.ktor

import crow.evilo.plugin.api.SourceHttpClient
import crow.evilo.plugin.api.SourceMetadata
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.api.SourceResponse
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.CancellationException

object PluginUrlPolicy {
    fun check(value: String, allowHttp: Boolean = false): Url {
        requireNetwork(value.length <= 4096 && (value.startsWith("https://") || value.startsWith("http://")), NetworkPolicyViolation.INVALID_URL) {
            "An absolute HTTP(S) URL is required."
        }
        requireNetwork(value.none { it <= ' ' || it == '\u007f' || it == '\\' || it == '#' }, NetworkPolicyViolation.INVALID_URL) { "Invalid characters in URL." }
        val url = try { Url(value) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { throw NetworkPolicyException(NetworkPolicyViolation.INVALID_URL, "Cannot parse the HTTP(S) URL.", failure) }
        val authority = value.substringAfter("://").substringBefore('/').substringBefore('?')
        requireNetwork(authority.isNotBlank() && url.host.isNotBlank() && url.host.length <= 253, NetworkPolicyViolation.INVALID_URL) { "Invalid or oversized hostname." }
        requireNetwork(url.user == null && '@' !in authority, NetworkPolicyViolation.URL_CREDENTIALS) { "URL credentials are not allowed." }
        requireNetwork(url.protocol == URLProtocol.HTTPS || (allowHttp && url.protocol == URLProtocol.HTTP), NetworkPolicyViolation.CLEARTEXT_NOT_APPROVED) {
            "HTTP requires explicit cleartext consent; use HTTPS where possible."
        }
        url.rawSegments.forEach { segment ->
            var decoded = segment
            repeat(3) {
                decoded = try { decoded.decodeURLPart() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { throw NetworkPolicyException(NetworkPolicyViolation.INVALID_URL, "Cannot decode the URL path.", failure) }
                requireNetwork(decoded.none { it <= ' ' || it == '\u007f' || it == '\\' } &&
                    decoded.split('/').none { it == "." || it == ".." }, NetworkPolicyViolation.URL_PATH) { "URL path traversal is not allowed." }
            }
        }
        return url
    }

    fun origin(url: Url): String = "${url.protocol.name}://${url.host.lowercase()}:${url.port}"
}

/**
 * Sanitizes plugin-supplied requests. General requests retain their existing destination
 * behavior; host-managed credentials additionally require exact session-approved grants.
 * Image and external-stream approval never inserts account credentials.
 */
class PluginNetworkPolicy(
    val pluginId: String,
    private val allowHttp: Boolean,
) {
    fun approve(request: SourceRequest): SourceRequest {
        val url = PluginUrlPolicy.check(request.url, allowHttp)
        require(request.accessRequirementId == null) { "Credential requests must pass session mediation before transport approval." }
        val body = request.body
        requireNetwork(body == null || body.encodeToByteArray().size <= MAX_REQUEST_BODY_BYTES,
            NetworkPolicyViolation.REQUEST_BODY) { "Oversized HTTP request body." }
        requireNetwork(request.headers.size <= MAX_REQUEST_HEADERS, NetworkPolicyViolation.HEADERS_NOT_APPROVED) {
            "Too many HTTP headers."
        }
        val headers = mutableMapOf<String, String>()
        request.headers.forEach { (name, value) ->
            val normalized = name.lowercase()
            val diagnosticHeader = normalized.takeIf { it.length <= 64 && HEADER_NAME.matches(it) }
            requireNetwork(normalized !in headers && normalized !in FORBIDDEN_HEADERS,
                NetworkPolicyViolation.HEADERS_NOT_APPROVED, rejectedHeader = diagnosticHeader) {
                "HTTP header '$name' is not allowed."
            }
            requireNetwork(value.length <= 4096 && value.none { it < ' ' || it == '\u007f' },
                NetworkPolicyViolation.HEADERS_NOT_APPROVED, rejectedHeader = diagnosticHeader) { "Invalid HTTP header value." }
            headers[normalized] = value
        }
        return request.copy(url = url.toString(), headers = headers)
    }
}

class PluginHttpClient(
    private val transport: BoundedHttpTransport,
    private val policy: PluginNetworkPolicy,
) : SourceHttpClient {
    override suspend fun execute(source: SourceMetadata, request: SourceRequest): SourceResponse {
        require(source.id == policy.pluginId) { "HTTP requests belong to another plugin." }
        val approved = policy.approve(request)
        return fetchApi(approved, followSameOriginRedirects = approved.method == "GET" && approved.body == null)
    }

    suspend fun executeWithCredentials(source: SourceMetadata, request: SourceRequest,
        credentials: crow.evilo.plugin.runtime.PluginSessionCredentials,
        references: Map<String, crow.evilo.plugin.api.PluginCredentialReference>): SourceResponse {
        require(source.id == policy.pluginId && credentials.pluginId == policy.pluginId) { "HTTP credential session belongs to another plugin." }
        // Validate URL/header syntax before inserting any host-held value.
        policy.approve(request.copy(accessRequirementId = null))
        val approved = policy.approve(credentials.mediate(request, references))
        val response = fetchApi(approved, followSameOriginRedirects = false)
        credentials.requireNoSecretEcho(response.body, response.headers)
        return response
    }

    private suspend fun fetchApi(approved: SourceRequest, followSameOriginRedirects: Boolean): SourceResponse {
        var current = approved
        var hops = 0
        while (true) {
            val response = transport.fetch(current, MAX_API_RESPONSE_BYTES,
                returnRedirectStatus = followSameOriginRedirects)
            if (response.statusCode !in 300..399) {
                return SourceResponse(approved.url, response.statusCode, response.headers,
                    decodeHttpResponseText(response.bytes, response.headers))
            }
            if (!followSameOriginRedirects || response.statusCode !in API_REDIRECT_STATUSES)
                throw HttpRedirectRejectedException(response.statusCode)
            if (hops >= MAX_API_REDIRECTS) throw HttpRedirectRejectedException(response.statusCode)
            val location = response.headers.entries.firstOrNull { it.key.equals("location", ignoreCase = true) }?.value
                ?: throw HttpRedirectRejectedException(response.statusCode)
            current = approved.copy(url = resolveApiRedirect(approved.url, current.url, location, response.statusCode))
            hops++
        }
    }

    private fun resolveApiRedirect(initialUrl: String, currentUrl: String, location: String, statusCode: Int): String {
        return try {
            val resolved = resolveApprovedAssetRedirect(currentUrl, location)
            val target = PluginUrlPolicy.check(resolved, allowHttp = false)
            val initial = PluginUrlPolicy.check(initialUrl, allowHttp = false)
            require(PluginUrlPolicy.origin(target) == PluginUrlPolicy.origin(initial)) {
                "API redirects must keep the initial HTTPS origin."
            }
            target.toString()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw HttpRedirectRejectedException(statusCode)
        }
    }

    suspend fun imageBytes(url: String, headers: Map<String, String>, onProgress: (HttpTransferProgress) -> Unit = {}): ByteArray {
        // Default the user agent so a plugin that omits it still gets media the CDN serves.
        val withAgent = if (headers.keys.none { it.equals("user-agent", ignoreCase = true) }) {
            mapOf("User-Agent" to "evilo") + headers
        } else {
            headers
        }
        val approved = policy.approve(SourceRequest(url = url, headers = withAgent))
        val response = transport.fetch(approved, MAX_MEDIA_RESPONSE_BYTES, onProgress)
        if (response.statusCode !in 200..299) throw HttpStatusException(response.statusCode)
        return response.bytes
    }

    fun approvedStreamUrl(url: String, headers: Map<String, String>): String =
        policy.approve(SourceRequest(url = url, headers = headers)).url

    fun approvedImageRequest(url: String, headers: Map<String, String>): SourceRequest =
        policy.approve(SourceRequest(url = url, headers = headers))

    fun approvedStreamRequest(url: String, headers: Map<String, String>): SourceRequest =
        policy.approve(SourceRequest(url = url, headers = headers))
}

private const val MAX_API_RESPONSE_BYTES = 2 * 1024 * 1024
private const val MAX_MEDIA_RESPONSE_BYTES = 16 * 1024 * 1024
private const val MAX_REQUEST_BODY_BYTES = 64 * 1024
private const val MAX_REQUEST_HEADERS = 32
private const val MAX_API_REDIRECTS = 3
private val API_REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)
private val HEADER_NAME = Regex("[a-z0-9!#$%&'*+.^_`|~-]+")
private val FORBIDDEN_HEADERS = setOf(
    "cookie", "cookie2", "host", "connection", "content-length", "transfer-encoding", "upgrade", "proxy-authorization",
    "proxy-connection", "forwarded", "x-forwarded-for", "x-forwarded-host", "origin", "access-control-request-headers",
    "access-control-request-method", "sec-fetch-site", "sec-fetch-mode", "sec-fetch-dest",
)
