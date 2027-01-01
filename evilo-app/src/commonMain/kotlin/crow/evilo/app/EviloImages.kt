package crow.evilo.app

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.serviceLoaderEnabled
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.request.maxBitmapSize
import coil3.request.transformations
import coil3.size.Size
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.feature.reader.PluginImageLimitException
import crow.evilo.feature.reader.PluginSessionClosedException
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.HttpStatusException
import crow.evilo.network.ktor.PluginUrlPolicy
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.StoreLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.ByteString.Companion.toByteString
import crow.evilo.feature.library.MediaLibraryWorkKey

internal class EviloImages(
    private val context: PlatformContext,
    private val transport: BoundedHttpTransport,
) {
    private val lock = StoreLock()
    private val sessions = mutableSetOf<SessionImages>()
    private var nextSession = 0L
    private var closed = false
    private val cache = MemoryCache.Builder().maxSizeBytes(32L * 1024 * 1024).weakReferencesEnabled(false).build()
    internal val transfers = ImageTransfers()
    private val mutableCacheUsage = MutableStateFlow(0L)
    val cacheUsage = mutableCacheUsage.asStateFlow()
    fun setMemoryBudget(mebibytes: Int) {
        require(mebibytes in listOf(16, 32, 64))
        cache.maxSize = mebibytes.toLong() * 1024 * 1024
        mutableCacheUsage.value = cache.size
    }
    fun clearMemoryCache() { cache.clear(); mutableCacheUsage.value = cache.size }
    fun refreshCacheUsage() { mutableCacheUsage.value = cache.size }
    internal fun loadState(request: ImageRequest): kotlinx.coroutines.flow.StateFlow<ImageLoadState>? {
        val data = request.data as? EviloImageData ?: return null
        return transfers.observe(data.transferKey(), data.url)
    }

    val loader: ImageLoader = ImageLoader.Builder(context)
        .memoryCache(cache)
        .diskCache(null)
        .serviceLoaderEnabled(false)
        .fetcherCoroutineContext(Dispatchers.Default)
        .decoderCoroutineContext(Dispatchers.Default)
        .components {
            // This interceptor runs before Coil's memory cache, including on cache hits.
            add(Interceptor { chain ->
                ensureOpen()
                val data = chain.request.data as? EviloImageData ?: error("An approved evilo image request is required.")
                try {
                    if (data is MediaImageData) data.session.withRequest { loadApproved(chain, data) }
                    else loadApproved(chain, data)
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (failure: Exception) { runCatching { transfers.failed(data.transferKey(), data.url, failure) }; throw failure }
                finally {
                    // A decoder may populate Coil's cache after close() and then lose its
                    // result to cancellation before loadApproved can inspect the cache key.
                    if (data is MediaImageData && !data.session.connected.value) {
                        evictSessionImages(data.cachePrefix)
                    }
                }
            })
            add(Fetcher.Factory<EviloImageData> { data, options, _ ->
                Fetcher {
                    ensureOpen()
                    val lease = currentCoroutineContext()[ImageDecodeLease]
                    val original = transfers.obtain(data.transferKey(), data.url, data.speculative,
                        retainUntilDecoded = lease?.let { owner -> { release -> owner.retain(release) } }) { progress -> data.bytes(transport, progress) }
                    val bytes = original.bytes
                    currentCoroutineContext().ensureActive()
                    ensureOpen()
                    data.approve()
                    if (bytes.size > data.limits.maxBytes) throw PluginImageLimitException(maxBytes = data.limits.maxBytes.toLong())
                    // The shared transfer parsed this header already. Each consumer still enforces its own limits.
                    requirePluginDimensions(original.metadata.width, original.metadata.height, data.limits.maxDimension, data.limits.maxPixels)
                    SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), mimeType = null,
                        dataSource = if (data is SavedImageData) DataSource.DISK else DataSource.NETWORK)
                }
            })
            add(PluginImageDecoderFactory())
        }
        .build()

    fun iconRequest(url: String, allowHttp: Boolean, attempt: Int = 0): ImageRequest? =
        url.takeIf { it.isNotBlank() }?.let { request(CatalogImageData(this, it, allowHttp, attempt)) }

    /** No remote URL or plugin handle can be reached from this request. */
    fun savedCoverRequest(work: MediaLibraryWorkKey, bytes: ByteArray): ImageRequest {
        require(bytes.size in 1..4 * 1024 * 1024)
        validatePluginImage(bytes)
        val content = bytes.toByteString()
        val key = "saved:${work.sourceId}:${work.publisherId}:${work.mediaId.pluginId}:${work.mediaId.kind}:"
        return request(SavedImageData(key, content)).newBuilder().size(288, 360).build()
    }

    fun sessionImages(session: MediaSourceSession): SessionImages = lock.withLock {
        if (closed) throw PluginSessionClosedException()
        check(nextSession < Long.MAX_VALUE) { "Image session identifier overflow." }
        SessionImages(this, session, "media:${++nextSession}:").also { sessions += it }
    }

    internal fun request(data: EviloImageData, naturalSize: Boolean = false): ImageRequest = ImageRequest.Builder(context)
        .data(data)
        // EviloAsyncImage owns the per-image fade; Coil must not add a second fade.
        .crossfade(false)
        .diskCachePolicy(CachePolicy.DISABLED)
        .memoryCachePolicy(if (data.attempt > 0) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
        .maxBitmapSize(Size(data.limits.maxDimension, data.limits.maxDimension))
        .apply { if (naturalSize) size(Size.ORIGINAL) }
        .build()

    private suspend fun loadApproved(chain: Interceptor.Chain, data: EviloImageData): ImageResult {
        val approved = data.approve()
        val primaryKey = data.approvedKey(approved)
        val request = chain.request.newBuilder()
            .memoryCacheKey(primaryKey)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
        val preview = request.memoryCacheKeyExtras[READER_PREVIEW_CACHE_EXTRA]
        // A previously displayed full page can serve its first preview without another
        // download or decode. Approval, session and retry generation must all match.
        val fullPageKey = MemoryCache.Key(primaryKey)
        val fullPage = if (data is MediaImageData && request.memoryCachePolicy.readEnabled &&
            request.transformations.isEmpty() && preview != null && preview.substringBeforeLast(':') == "240x360:v1" &&
            preview.substringAfterLast(':').toIntOrNull() == data.attempt) cache[fullPageKey]
                ?.takeIf { it.extras[IMAGE_RETRY_CACHE_EXTRA] == data.attempt } else null
        val lease = ImageDecodeLease()
        val result = if (fullPage != null) SuccessResult(image = fullPage.image, request = request,
            dataSource = DataSource.MEMORY_CACHE, memoryCacheKey = fullPageKey,
            isSampled = fullPage.extras["coil#is_sampled"] as? Boolean ?: false)
        else try { withContext(lease) { chain.withRequest(request).proceed() } }
            finally { lease.close() }
        try {
            currentCoroutineContext().ensureActive()
            ensureOpen()
            data.approve()
            if (result is SuccessResult) {
                requirePluginDimensions(result.image.width, result.image.height, data.limits.maxDimension, data.limits.maxPixels)
                if (result.dataSource != DataSource.MEMORY_CACHE && preview == null) {
                    result.memoryCacheKey?.let { key -> cache[key]?.let { value ->
                        cache[key] = value.copy(extras = value.extras + (IMAGE_RETRY_CACHE_EXTRA to data.attempt))
                    } }
                }
                // Preserve the actual decoded orientation for remounted pages. Thumbnails must not replace it.
                val pageRatio = if (data is MediaImageData && preview == null && request.transformations.isEmpty())
                    result.image.width.toFloat() / result.image.height else null
                transfers.decoded(data.transferKey(), data.url, pageRatio)
            } else if (result is coil3.request.ErrorResult) transfers.failed(data.transferKey(), data.url, result.throwable)
            refreshCacheUsage()
        } catch (failure: Throwable) {
            if (result is SuccessResult) result.memoryCacheKey?.let(cache::remove)
            throw failure
        }
        return result
    }

    internal fun transportForImages() = transport

    internal fun ensureOpen() = lock.withLock { if (closed) throw PluginSessionClosedException() }

    internal fun release(session: SessionImages, prefix: String) {
        lock.withLock { sessions -= session }
        transfers.release(prefix)
        evictSessionImages(prefix)
    }

    private fun evictSessionImages(prefix: String) {
        cache.keys.filter { it.key.startsWith(prefix) }.forEach(cache::remove)
        refreshCacheUsage()
    }

    fun close() {
        val active = lock.withLock {
            if (closed) return@withLock null
            closed = true
            sessions.toList().also { sessions.clear() }
        } ?: return
        active.forEach(SessionImages::close)
        transfers.close()
        loader.shutdown()
    }
}

internal class SessionImages internal constructor(
    private val images: EviloImages,
    private val session: MediaSourceSession,
    internal val cachePrefix: String,
) {
    private val lock = StoreLock()
    private var closed = false
    private val requests = mutableSetOf<Job>()
    private val mutableConnected = MutableStateFlow(true)
    val connected = mutableConnected.asStateFlow()
    val loader get() = images.loader

    fun request(url: String?, headers: Map<String, String>, attempt: Int = 0, naturalSize: Boolean = false): ImageRequest? =
        url?.takeIf { it.isNotBlank() }?.let { images.request(MediaImageData(this, it, headers.toMap(), attempt), naturalSize) }

    internal fun approve(url: String, headers: Map<String, String>): SourceRequest {
        images.ensureOpen()
        lock.withLock { if (closed) throw PluginSessionClosedException() }
        try { return session.approveImageRequest(url, headers) }
        catch (failure: PluginSessionClosedException) { close(); throw failure }
    }

    internal suspend fun bytes(url: String, headers: Map<String, String>, progress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray {
        val approved = approve(url, headers)
        return session.imageBytes(approved.url, approved.headers, progress)
    }

    fun loadState(request: ImageRequest) = images.loadState(request)
    fun approveOriginal(request: ImageRequest) {
        val data = request.data as? MediaImageData ?: error("An approved reader image is required.")
        require(data.session === this)
        data.approve()
    }
    suspend fun original(request: ImageRequest): OriginalImage = withRequest {
        val data = request.data as? MediaImageData ?: error("An approved reader image is required.")
        require(data.session === this)
        data.approve()
        images.transfers.obtain(data.transferKey(), data.url, false) { progress -> data.bytes(images.transportForImages(), progress) }
            .also { data.approve() }
    }
    fun lookaheadRequest(request: ImageRequest): ImageRequest {
        val data = request.data as? MediaImageData ?: error("An approved reader image is required.")
        require(data.session === this)
        return request.newBuilder().data(data.copy(speculative = true)).build()
    }

    internal suspend fun <T> withRequest(block: suspend () -> T): T {
        val request = SupervisorJob(currentCoroutineContext()[Job])
        try {
            lock.withLock {
                if (closed) throw PluginSessionClosedException()
                requests += request
            }
            return withContext(request) { block() }
        } finally {
            lock.withLock { requests -= request }
            request.complete()
        }
    }

    fun close() {
        val pending = lock.withLock {
            if (closed) return@withLock null
            closed = true
            mutableConnected.value = false
            requests.toList().also { requests.clear() }
        } ?: return
        pending.forEach { it.cancel() }
        images.release(this, cachePrefix)
    }
}

internal data class PluginImageLimits(val maxBytes: Int, val maxDimension: Int, val maxPixels: Long)

internal sealed class EviloImageData {
    abstract val limits: PluginImageLimits
    abstract val cachePrefix: String
    abstract val attempt: Int
    abstract val url: String
    open val speculative: Boolean get() = false
    abstract fun approve(): SourceRequest
    protected open val identityHeaders: Map<String, String> get() = emptyMap()
    abstract suspend fun bytes(transport: BoundedHttpTransport, progress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray

    // The immutable input is shared by observation, retries and fetching. Approval still runs on every load.
    val rawKey by lazy { cachePrefix + imageCacheDigest(SourceRequest(url = url, headers = identityHeaders)) }
    private val transfer by lazy { "$rawKey:$attempt" }
    fun transferKey() = transfer
    fun approvedKey(approved: SourceRequest) =
        if (approved.url == url && approved.headers == identityHeaders) rawKey
        else cachePrefix + imageCacheDigest(approved)
}

private class SavedImageData(override val cachePrefix: String, private val content: okio.ByteString) : EviloImageData() {
    override val url = "evilo-offline://artwork/${content.sha256().hex()}"
    override val limits get() = MEDIA_LIMITS
    override val attempt = 0
    override fun approve() = SourceRequest(url)
    override suspend fun bytes(transport: BoundedHttpTransport, progress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit) =
        content.toByteArray()
}

private data class CatalogImageData(val owner: EviloImages, override val url: String, val allowHttp: Boolean, override val attempt: Int) : EviloImageData() {
    override val limits get() = ICON_LIMITS
    override val cachePrefix get() = "catalog:$allowHttp:"
    override fun approve() = SourceRequest(url = PluginUrlPolicy.check(url, allowHttp).toString())
    override suspend fun bytes(transport: BoundedHttpTransport, progress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray {
        val response = transport.fetch(approve(), limits.maxBytes, progress)
        if (response.statusCode !in 200..299) throw HttpStatusException(response.statusCode)
        return response.bytes
    }
}

private data class MediaImageData(val session: SessionImages, override val url: String, val headers: Map<String, String>, override val attempt: Int, override val speculative: Boolean = false) : EviloImageData() {
    override val limits get() = MEDIA_LIMITS
    override val cachePrefix get() = session.cachePrefix
    override val identityHeaders get() = headers
    override fun approve() = session.approve(url, headers)
    override suspend fun bytes(transport: BoundedHttpTransport, progress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit) = session.bytes(url, headers, progress)
}

internal fun imageRequestLoadState(request: ImageRequest?): kotlinx.coroutines.flow.StateFlow<ImageLoadState>? =
    when (val data = request?.data) {
        is MediaImageData -> data.session.loadState(request)
        is CatalogImageData -> data.owner.loadState(request)
        else -> null
    }

private const val READER_PREVIEW_CACHE_EXTRA = "reader-preview"
private const val IMAGE_RETRY_CACHE_EXTRA = "evilo:image-attempt"

private val ICON_LIMITS = PluginImageLimits(1024 * 1024, 512, 512L * 512)
private val MEDIA_LIMITS = PluginImageLimits(16 * 1024 * 1024, 16_384, 32L * 1024 * 1024)

private fun imageCacheDigest(request: SourceRequest): String {
    val buffer = Buffer()
    fun append(value: String) {
        val bytes = value.encodeToByteArray()
        buffer.writeInt(bytes.size).write(bytes)
    }
    append(request.url)
    request.headers.entries.sortedBy { it.key }.forEach { (name, value) -> append(name); append(value) }
    return buffer.readByteString().sha256().hex()
}
