package crow.evilo.app

import crow.evilo.feature.reader.ImageFailure
import crow.evilo.feature.reader.PluginImageLimitException
import crow.evilo.feature.reader.imageFailure
import crow.evilo.network.ktor.HttpTransferProgress
import crow.evilo.network.ktor.redactedHttpOrigin
import crow.evilo.storage.StoreLock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class ImageDecodeLease : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<ImageDecodeLease>
    private val lock = StoreLock()
    private val releases = mutableListOf<() -> Unit>()
    fun retain(release: () -> Unit) = lock.withLock { releases += release }
    fun close() { lock.withLock { releases.toList().also { releases.clear() } }.forEach { it() } }
}

internal enum class ImageLoadPhase { QUEUED, DOWNLOADING, DECODING, READY, FAILED }
internal data class ImageMetadata(val width: Int, val height: Int, val mimeType: String, val byteSize: Long)
internal data class ImageLoadState(val phase: ImageLoadPhase = ImageLoadPhase.QUEUED,
    val progress: HttpTransferProgress = HttpTransferProgress(), val metadata: ImageMetadata? = null,
    val origin: String? = null, val failure: ImageFailure? = null, val pageAspectRatio: Float? = null)
internal data class OriginalImage(val bytes: ByteArray, val metadata: ImageMetadata)

/** Raw bytes live only while an active consumer holds the shared transfer, never as a chapter cache.
 * Three foreground slots are reserved independently of the single speculative slot.
 */
internal class ImageTransfers {
    private val lock = StoreLock()
    private val lifetime = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Default + lifetime)
    private val foreground = Semaphore(3)
    private val speculative = Semaphore(1)
    private val admission = Semaphore(8)
    private class Entry(val result: Deferred<OriginalImage>, var background: Boolean, var users: Int = 0)
    private val active = mutableMapOf<String, Entry>()
    private val states = linkedMapOf<String, MutableStateFlow<ImageLoadState>>()

    fun observe(key: String, url: String): MutableStateFlow<ImageLoadState> = lock.withLock {
        states.getOrPut(key) {
            if (states.size >= 256) states.keys.firstOrNull { it !in active }?.let(states::remove)
            MutableStateFlow(ImageLoadState(origin = redactedHttpOrigin(url)))
        }
    }
    // Called under lock. A cancelled prefetch can still be unwinding when its page becomes visible.
    private fun joinTransfer(key: String, background: Boolean): Entry? {
        val entry = active[key] ?: return null
        if (entry.background && entry.result.isCancelled) return null
        entry.users++
        if (!background) entry.background = false
        return entry
    }

    suspend fun obtain(key: String, url: String, background: Boolean,
        retainUntilDecoded: ((() -> Unit) -> Unit)? = null,
        fetch: suspend ((HttpTransferProgress) -> Unit) -> ByteArray): OriginalImage {
        val existing = lock.withLock {
            // A queued/running lookahead for another page cannot delay visible demand.
            if (!background) active.filter { it.key != key && it.value.background }.values.forEach { it.result.cancel() }
            joinTransfer(key, background)
        }
        val entry = existing ?: run {
            admission.acquire()
            var ownsAdmission = false
            try { lock.withLock {
                joinTransfer(key, background) ?: run {
                    check(lifetime.isActive) { "Image transfers are closed." }
                    val state = observe(key, url)
                    val deferred = scope.async(start = CoroutineStart.LAZY) {
                        (if (background) speculative else foreground).withPermit {
                            download(url, state, fetch)
                        }
                    }
                    Entry(deferred, background, 1).also { active[key] = it; ownsAdmission = true; deferred.start() }
                }
            } } finally { if (!ownsAdmission) admission.release() }
        }
        var retained = false
        try {
            val original = entry.result.await()
            if (retainUntilDecoded != null) {
                retained = true
                retainUntilDecoded { releaseEntry(key, entry) }
            }
            return original
        } finally { if (!retained) releaseEntry(key, entry) }
    }

    private suspend fun download(
        url: String,
        state: MutableStateFlow<ImageLoadState>,
        fetch: suspend ((HttpTransferProgress) -> Unit) -> ByteArray,
    ): OriginalImage {
        val owner = currentCoroutineContext().job
        // The visible replacement observes the same flow while a cancelled fetch may still be unwinding.
        fun publish(change: (ImageLoadState) -> ImageLoadState) = lock.withLock {
            if (owner.isActive) state.update(change)
        }
        publish { it.copy(phase = ImageLoadPhase.DOWNLOADING, progress = HttpTransferProgress(), failure = null) }
        val reporter = ImageProgressReporter { progress -> publish { it.copy(progress = progress) } }
        try {
            val bytes = fetch(reporter::report)
            owner.ensureActive()
            reporter.finish()
            if (bytes.size > 16 * 1024 * 1024) throw PluginImageLimitException(maxBytes = 16L * 1024 * 1024)
            val (width, height) = validatePluginImage(bytes)
            val mime = when (bytes[0]) {
                0x89.toByte() -> "image/png"
                0xff.toByte() -> "image/jpeg"
                else -> "image/webp"
            }
            val metadata = ImageMetadata(width, height, mime, bytes.size.toLong())
            publish { it.copy(phase = ImageLoadPhase.DECODING, metadata = metadata) }
            return OriginalImage(bytes, metadata)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            owner.ensureActive()
            reporter.finish()
            val error = imageFailure(failure, url)
            publish { it.copy(phase = ImageLoadPhase.FAILED, failure = error) }
            throw failure
        }
    }

    private fun releaseEntry(key: String, entry: Entry) = lock.withLock {
        entry.users--
        if (entry.users == 0) {
            // A replacement owns a separate admission permit and must stay registered.
            if (active[key] === entry) active.remove(key)
            entry.result.cancel()
            admission.release()
        }
    }
    fun decoded(key: String, url: String, pageAspectRatio: Float?) {
        observe(key, url).update {
            it.copy(phase = ImageLoadPhase.READY, failure = null, pageAspectRatio = pageAspectRatio ?: it.pageAspectRatio)
        }
    }
    fun failed(key: String, url: String, failure: Throwable) { observe(key, url).update { it.copy(phase = ImageLoadPhase.FAILED, failure = imageFailure(failure, url)) } }
    fun release(prefix: String) = lock.withLock {
        active.filterKeys { it.startsWith(prefix) }.values.forEach { it.result.cancel() }
        states.keys.filter { it.startsWith(prefix) }.forEach(states::remove)
    }
    fun clearMetadata() = lock.withLock { states.keys.filter { it !in active }.forEach(states::remove) }
    fun close() { lifetime.cancel(); lock.withLock { states.clear() } }
}
