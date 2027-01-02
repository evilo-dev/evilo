package crow.evilo.network.ktor

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.timeout
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import crow.evilo.plugin.api.SourceRequest
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource
import okio.Buffer

expect fun createEviloHttpClient(): HttpClient

expect val supportsLocalPluginManifests: Boolean

/** Browser Wasmline loads are single-threaded; native hosts retain internal runtime locks. */
expect val supportsConcurrentPluginRuntime: Boolean

/**
 * Classifies non-cancellation transport failures that may be normalized into [HttpNetworkException].
 * On JS/Wasm targets Ktor's browser fetch engine rejects with raw JavaScript `Error` / `TypeError`
 * instances, which are [Throwable] but not Kotlin [Exception].
 */
internal expect fun isPlatformNetworkThrowable(failure: Throwable): Boolean

internal fun HttpClientConfig<*>.configureEviloHttp() {
    expectSuccess = false
    followRedirects = false
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 20_000
    }
}

class BoundedHttpTransport(
    private val client: HttpClient,
    private val requestTimeoutMillis: Long = 30_000,
    maxConcurrentRequests: Int = 4,
    debugLogging: Boolean = false,
) {
    private val requests = Semaphore(maxConcurrentRequests)
    private val debug = if (debugLogging) HttpDebugLogger() else null

    init {
        // Zero disables the watchdog. Tests that drive a virtual clock pass zero because
        // the measured time would otherwise jump to the deadline while an engine resumes.
        require(requestTimeoutMillis >= 0) { "The HTTP request timeout cannot be negative." }
    }

    suspend fun fetch(url: String, headers: Map<String, String>, maxBytes: Int): HttpByteResponse {
        return fetch(SourceRequest(url = url, headers = headers), maxBytes)
    }

    suspend fun fetch(request: SourceRequest, maxBytes: Int, onProgress: suspend (HttpTransferProgress) -> Unit = {},
        returnRedirectStatus: Boolean = false): HttpByteResponse {
        val buffer = Buffer()
        val status = stream(request, maxBytes.toLong(), returnRedirectStatus = returnRedirectStatus,
            onProgress = onProgress) { bytes, offset, size -> buffer.write(bytes, offset, size) }
        return HttpByteResponse(status.statusCode, status.headers, buffer.readByteArray())
    }

    /** Do not create a trace: both the POST body and error/response samples may contain private text. */
    internal suspend fun fetchPrivate(request: SourceRequest, maxBytes: Int): HttpByteResponse {
        val buffer = Buffer()
        val status = stream(request, maxBytes.toLong(), traceEnabled = false) { bytes, offset, size ->
            buffer.write(bytes, offset, size)
        }
        return HttpByteResponse(status.statusCode, status.headers, buffer.readByteArray())
    }

    suspend fun stream(
        url: String,
        headers: Map<String, String>,
        maxBytes: Long,
        onProgress: suspend (HttpTransferProgress) -> Unit = {},
        sink: (ByteArray, Int, Int) -> Unit,
    ): HttpStreamResponse {
        return stream(SourceRequest(url = url, headers = headers), maxBytes, onProgress = onProgress, sink = sink)
    }

    /** Host-owned assets may opt into a small, explicitly approved redirect chain.
     * Existing fetch/stream callers still reject every redirect. No credentials are forwarded.
     */
    suspend fun download(url: String, maxBytes: Int, approveUrl: (String) -> Boolean, progress: (Long) -> Unit): ByteArray =
        download(url, maxBytes, approveUrl, FontDownloadOperation.FILE, progress)

    suspend fun download(
        url: String,
        maxBytes: Int,
        approveUrl: (String) -> Boolean,
        operation: FontDownloadOperation,
        progress: (Long) -> Unit,
    ): ByteArray {
        // The store's mirror deadline must not be undercut by the ordinary 30-second
        // transport/Ktor deadline. Socket timeout measures inactivity, not total body time.
        val assetTimeoutMillis = if (operation == FontDownloadOperation.FILE) 120_000L else 30_000L
        var currentUrl = url
        repeat(4) { hop ->
            val approved = try { approveUrl(currentUrl) } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
            if (!approved) throw FontDownloadException(operation, hop, redactedHttpOrigin(currentUrl), FontDownloadRule.URL_POLICY)
            val buffer = Buffer()
            val response = try { stream(SourceRequest(url = currentUrl, headers = mapOf("User-Agent" to "evilo")), maxBytes.toLong(),
                allowRedirect = true, assetTimeoutMillis = assetTimeoutMillis) { bytes, offset, size ->
                buffer.write(bytes, offset, size)
                progress(buffer.size)
            } } catch (cancelled: CancellationException) {
                // Ktor can cancel just the request with a typed timeout cause. Only
                // that timeout is recoverable; user/environment cancellation stays cancellation.
                currentCoroutineContext().ensureActive()
                val timeoutMillis = fontTimeoutMillis(cancelled, assetTimeoutMillis) ?: throw cancelled
                throw FontDownloadException(operation, hop, redactedHttpOrigin(currentUrl), FontDownloadRule.TIMEOUT,
                    timeoutMillis = timeoutMillis)
            } catch (failure: HttpTransportException) {
                val timeoutMillis = fontTimeoutMillis(failure, assetTimeoutMillis)
                throw FontDownloadException(operation, hop, redactedHttpOrigin(currentUrl), when {
                    failure is HttpDownloadStatusException -> FontDownloadRule.HTTP_STATUS
                    failure is HttpResponseLimitException -> FontDownloadRule.RESPONSE_LIMIT
                    timeoutMillis != null -> FontDownloadRule.TIMEOUT
                    else -> FontDownloadRule.NETWORK
                }, statusCode = when (failure) {
                    is HttpDownloadStatusException -> failure.statusCode
                    is HttpResponseLimitException -> failure.statusCode
                    else -> null
                }, timeoutMillis = timeoutMillis)
            }
            if (response.statusCode in 300..399) {
                if (hop >= 3) throw FontDownloadException(operation, hop, redactedHttpOrigin(currentUrl), FontDownloadRule.REDIRECT_LIMIT)
                val location = response.headers.entries.firstOrNull { it.key.equals(HttpHeaders.Location, true) }?.value
                    ?: throw FontDownloadException(operation, hop, redactedHttpOrigin(currentUrl), FontDownloadRule.MISSING_LOCATION)
                currentUrl = try { resolveApprovedAssetRedirect(currentUrl, location) }
                    catch (_: Exception) { throw FontDownloadException(operation, hop + 1, null, FontDownloadRule.URL_POLICY) }
            } else {
                check(response.statusCode in 200..299) { "Font download failed: HTTP ${response.statusCode}." }
                return buffer.readByteArray()
            }
        }
        error("Font download exceeded its redirect limit.")
    }

    private suspend fun stream(
        request: SourceRequest,
        maxBytes: Long,
        allowRedirect: Boolean = false,
        returnRedirectStatus: Boolean = false,
        assetTimeoutMillis: Long? = null,
        traceEnabled: Boolean = true,
        onProgress: suspend (HttpTransferProgress) -> Unit = {},
        sink: (ByteArray, Int, Int) -> Unit,
    ): HttpStreamResponse {
        require(maxBytes > 0) { "The HTTP response byte limit must be positive." }
        val requestHeaders = request.headers.toMap()
        val trace = if (traceEnabled) debug?.begin(request) else null
        val started = TimeSource.Monotonic.markNow()
        var sinkFailure: Throwable? = null
        try {
            val deadline: suspend () -> HttpStreamResponse = {
                requests.withPermit {
                    client.prepareRequest(request.url) {
                        method = HttpMethod.parse(request.method)
                        assetTimeoutMillis?.let { deadline ->
                            timeout {
                                requestTimeoutMillis = deadline
                                connectTimeoutMillis = 30_000
                                socketTimeoutMillis = 60_000
                            }
                        }
                        requestHeaders.forEach { (name, value) -> this.headers.append(name, value) }
                        request.body?.let { setBody(it) }
                    }.execute { response ->
                        val responseHeaders = response.headers.entries().associate { (name, values) ->
                            name to values.joinToString(", ")
                        }
                        val elapsedMillis = { started.elapsedNow().inWholeMilliseconds }
                        if (response.status.value in 300..399) {
                            trace?.response(response.status.value, response.status.description, responseHeaders,
                                null, 0, elapsedMillis())
                            if (!allowRedirect && !returnRedirectStatus) throw HttpRedirectRejectedException(response.status.value)
                            return@execute HttpStreamResponse(response.status.value, responseHeaders)
                        }
                        if (allowRedirect && response.status.value !in 200..299) {
                            trace?.response(response.status.value, response.status.description, responseHeaders,
                                null, 0, elapsedMillis())
                            throw HttpDownloadStatusException(response.status.value)
                        }
                        if (response.status.value == 0) {
                            trace?.response(response.status.value, response.status.description, responseHeaders,
                                null, 0, elapsedMillis())
                            throw HttpOpaqueResponseException()
                        }
                        val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                        if (contentLength != null && contentLength !in 0..maxBytes) {
                            trace?.response(response.status.value, response.status.description, responseHeaders,
                                null, 0, elapsedMillis())
                            throw HttpResponseLimitException(maxBytes, response.status.value)
                        }
                        val channel = response.bodyAsChannel()
                        val chunk = ByteArray(8192)
                        val traceSample = trace?.let { Buffer() }
                        var received = 0L
                        // Compressed Content-Length is not comparable to transparently decoded bytes.
                        val total = contentLength?.takeIf { response.headers[HttpHeaders.ContentEncoding].isNullOrBlank() }
                        onProgress(HttpTransferProgress(0, total))
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val size = channel.readAvailable(chunk)
                            if (size == -1) break
                            received += size
                            if (received > maxBytes) throw HttpResponseLimitException(maxBytes, response.status.value)
                            traceSample?.let { sample ->
                                val remaining = HttpDebugBodyLimit - sample.size
                                if (remaining > 0) sample.write(chunk, 0, minOf(size.toLong(), remaining).toInt())
                            }
                            try { sink(chunk, 0, size); onProgress(HttpTransferProgress(received, total?.takeIf { it >= received })) }
                            catch (failure: Throwable) { sinkFailure = failure; throw failure }
                        }
                        trace?.response(response.status.value, response.status.description, responseHeaders,
                            traceSample?.readByteArray(), received, elapsedMillis())
                        HttpStreamResponse(response.status.value, responseHeaders)
                    }
                }
            }
            val deadlineMillis = if (requestTimeoutMillis == 0L) 0L else assetTimeoutMillis ?: requestTimeoutMillis
            if (deadlineMillis == 0L) return deadline()
            return withTimeoutOrNull(deadlineMillis) { deadline() }
                ?: throw HttpTransportTimeoutException(deadlineMillis)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: HttpTransportException) {
            trace?.failure(failure, started.elapsedNow().inWholeMilliseconds)
            throw failure
        } catch (failure: Throwable) {
            if (!isPlatformNetworkThrowable(failure)) throw failure
            // Ktor may wrap a failure raised inside the response handler, so compare by
            // identity through the cause chain before renaming it a network failure.
            for (candidate in generateSequence<Throwable>(failure) { it.cause }) {
                if (candidate === sinkFailure) throw candidate
            }
            trace?.failure(failure, started.elapsedNow().inWholeMilliseconds)
            throw HttpNetworkException(failure)
        }
    }

    private fun fontTimeoutMillis(failure: Throwable, requestDeadline: Long): Long? =
        generateSequence(failure) { it.cause }.firstNotNullOfOrNull {
            when (it) {
                is HttpTransportTimeoutException -> it.timeoutMillis
                is HttpRequestTimeoutException -> requestDeadline
                is ConnectTimeoutException -> 30_000L
                is SocketTimeoutException -> 60_000L
                else -> null
            }
        }

    fun close() = client.close()
}

data class HttpStreamResponse(val statusCode: Int, val headers: Map<String, String>)

data class HttpByteResponse(val statusCode: Int, val headers: Map<String, String>, val bytes: ByteArray)
