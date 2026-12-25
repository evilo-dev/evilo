package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.ConfigurableMediaSourceSession
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaStream
import crow.evilo.model.Page
import crow.evilo.network.ktor.HttpTransferProgress
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginCredentialReference
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest

internal const val OFFLINE_SCHEME = "evilo-offline://"
internal const val OFFLINE_COVER_URL = "${OFFLINE_SCHEME}cover"

internal fun offlinePageUrl(chapterId: String, pageIndex: Int): String =
    "${OFFLINE_SCHEME}page/$pageIndex/$chapterId"

internal fun parseOfflinePageUrl(url: String): Pair<Int, String>? {
    if (!url.startsWith("${OFFLINE_SCHEME}page/")) return null
    val rest = url.removePrefix("${OFFLINE_SCHEME}page/")
    val sep = rest.indexOf('/')
    if (sep <= 0) return null
    val pageIndex = rest.substring(0, sep).toIntOrNull() ?: return null
    val chapterId = rest.substring(sep + 1)
    if (chapterId.isEmpty()) return null
    return pageIndex to chapterId
}

/**
 * Fully offline MediaSourceSession backed strictly by [OfflineDownloadStore].
 * Compatible with MediaBrowserController, EviloImages, SessionImages, and ReaderScreen.
 */
class OfflineMediaSourceSession(
    private val workKey: MediaLibraryWorkKey,
    private val store: OfflineDownloadStore,
    private val downloadedWork: OfflineDownloadedWork,
    private val initialChapters: List<OfflineDownloadedChapter>,
) : MediaSourceSession {
    override val verifiedPublisherId: String = workKey.publisherId
    override val verifiedManifestSha256: String? = null
    override val officialPublisher: Boolean = false
    override val libraryReferencesEnabled: Boolean = false

    override val source: MediaSource = object : MediaSource {
        override val descriptor = PluginDescriptor(
            id = workKey.mediaId.pluginId,
            name = downloadedWork.pluginName,
            version = "offline",
            versionCode = 1L,
            kinds = setOf(workKey.mediaId.kind),
            languages = listOf("und"),
        )

        override suspend fun execute(operation: PluginOperation): PluginResult = when (operation.operation) {
            PluginOperationKind.DETAILS -> {
                val item = if (downloadedWork.coverBytes != null) {
                    downloadedWork.item.copy(coverUrl = OFFLINE_COVER_URL)
                } else {
                    downloadedWork.item.copy(coverUrl = null)
                }
                PluginResult(details = item)
            }
            PluginOperationKind.CHAPTERS -> {
                val latest = store.chapterList(workKey).ifEmpty { initialChapters }
                PluginResult(chapters = latest.map { it.chapter }, hasNextPage = false)
            }
            PluginOperationKind.CONTENT -> {
                val chapterId = operation.chapter?.id ?: error("Missing chapter for offline content.")
                val stored = store.chapterContent(workKey, chapterId)
                    ?: error("This chapter is not downloaded for offline reading.")
                val pages = stored.pageIndices.map { index -> Page(index, offlinePageUrl(chapterId, index)) }
                PluginResult(content = MediaContent(images = pages, text = stored.chapter.textContent))
            }
            else -> PluginResult()
        }

        override suspend fun close() = Unit
    }

    override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest =
        SourceRequest(url = url, headers = emptyMap())

    override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
        if (url == OFFLINE_COVER_URL) {
            return downloadedWork.coverBytes ?: error("Offline cover is unavailable.")
        }
        val (pageIndex, chapterId) = parseOfflinePageUrl(url)
            ?: error("Offline session cannot load remote URLs.")
        return store.pageBytes(workKey, chapterId, pageIndex)
            ?: error("Offline page $pageIndex is missing.")
    }

    override fun externalStreamUrl(stream: MediaStream): String =
        error("Offline sessions do not support remote video streams.")

    override suspend fun close() = Unit
}

/**
 * Wraps an active live [MediaSourceSession] so already-downloaded chapters and their pages are
 * served directly from [OfflineDownloadStore] without hitting the network.
 */
class OfflineFirstMediaSourceSession private constructor(
    private val delegate: MediaSourceSession,
    private val installationKey: String,
    private val store: OfflineDownloadStore,
) : MediaSourceSession by delegate {
    companion object {
        /** Preserve optional live capabilities without advertising them on ordinary sessions. */
        fun wrap(delegate: MediaSourceSession, installationKey: String, store: OfflineDownloadStore): MediaSourceSession {
            val offline = OfflineFirstMediaSourceSession(delegate, installationKey, store)
            return if (delegate is ConfigurableMediaSourceSession) ConfigurableOfflineSession(offline, delegate) else offline
        }
    }

    private class ConfigurableOfflineSession(offline: MediaSourceSession,
        private val delegate: ConfigurableMediaSourceSession) : ConfigurableMediaSourceSession, MediaSourceSession by offline {
        override val configuration get() = delegate.configuration
        override fun grantCredential(actionId: String, accountId: String, secret: String) =
            delegate.grantCredential(actionId, accountId, secret)
        override fun revokeCredential(reference: PluginCredentialReference) = delegate.revokeCredential(reference)
    }

    private val publisherId: String? get() = delegate.verifiedPublisherId
    private val sourceId: String get() = installationKey.substringBefore(':')

    override val source: MediaSource = object : MediaSource by delegate.source {
        override suspend fun execute(operation: PluginOperation): PluginResult {
            if (operation.operation == PluginOperationKind.CONTENT) {
                val chapter = operation.chapter
                val pub = publisherId
                if (chapter != null && pub != null && sourceId.isNotBlank()) {
                    val key = runCatching { MediaLibraryWorkKey(sourceId, chapter.itemId, pub) }.getOrNull()
                    if (key != null) {
                        val stored = store.chapterContent(key, chapter.id)
                        if (stored != null) {
                            val pages = stored.pageIndices.map { index ->
                                val encoded = "${key.mediaId.kind.name}:${key.mediaId.value.length}:${key.mediaId.value}:${chapter.id}"
                                Page(index, offlinePageUrl(encoded, index))
                            }
                            return PluginResult(content = MediaContent(images = pages, text = stored.chapter.textContent))
                        }
                    }
                }
            }
            return delegate.source.execute(operation)
        }
    }

    override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest =
        if (url.startsWith(OFFLINE_SCHEME)) SourceRequest(url = url, headers = emptyMap())
        else delegate.approveImageRequest(url, headers)

    override suspend fun imageBytes(url: String, headers: Map<String, String>, onProgress: (HttpTransferProgress) -> Unit): ByteArray {
        // Interface delegation forwards this overload directly to the live session unless overridden.
        if (!url.startsWith(OFFLINE_SCHEME)) return delegate.imageBytes(url, headers, onProgress)
        return imageBytes(url, headers).also { onProgress(HttpTransferProgress(it.size.toLong())) }
    }

    override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
        if (!url.startsWith(OFFLINE_SCHEME)) return delegate.imageBytes(url, headers)
        val (pageIndex, payload) = parseOfflinePageUrl(url)
            ?: error("Invalid offline image reference.")
        val pub = publisherId ?: error("Missing verified publisher for offline page.")
        val firstColon = payload.indexOf(':')
        val secondColon = if (firstColon >= 0) payload.indexOf(':', firstColon + 1) else -1
        if (firstColon <= 0 || secondColon <= firstColon + 1) error("Malformed offline image reference.")
        val kind = crow.evilo.model.MediaKind.valueOf(payload.substring(0, firstColon))
        val valueLength = payload.substring(firstColon + 1, secondColon).toIntOrNull()
            ?: error("Malformed offline image reference.")
        val valueStart = secondColon + 1
        val valueEnd = valueStart + valueLength
        if (valueLength < 0 || valueEnd >= payload.length || payload[valueEnd] != ':') {
            error("Malformed offline image reference.")
        }
        val mediaValue = payload.substring(valueStart, valueEnd)
        val chapterId = payload.substring(valueEnd + 1)
        val key = MediaLibraryWorkKey(
            sourceId = sourceId,
            mediaId = crow.evilo.model.MediaId(delegate.source.descriptor.id, kind, mediaValue),
            publisherId = pub,
        )
        return store.pageBytes(key, chapterId, pageIndex)
            ?: error("Offline page $pageIndex is missing.")
    }
}
