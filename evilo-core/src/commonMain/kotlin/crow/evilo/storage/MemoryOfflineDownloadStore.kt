package crow.evilo.storage

import crow.evilo.feature.downloads.OfflineChapterContent
import crow.evilo.feature.downloads.OfflineChapterPage
import crow.evilo.feature.downloads.OfflineDownloadStore
import crow.evilo.feature.downloads.OfflineDownloadedChapter
import crow.evilo.feature.downloads.OfflineDownloadedWork
import crow.evilo.feature.downloads.OfflinePausedDownload
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MemoryOfflineDownloadStore(private val clock: Clock = Clock.System) : OfflineDownloadStore {
    private data class StoredWork(
        val workKey: MediaLibraryWorkKey,
        val pluginName: String,
        val item: MediaItem,
        val updatedAtEpochMillis: Long,
        val coverBytes: ByteArray?,
    )

    private data class State(
        val works: Map<MediaLibraryWorkKey, StoredWork> = emptyMap(),
        val chapters: Map<MediaLibraryWorkKey, Map<String, OfflineDownloadedChapter>> = emptyMap(),
        val pages: Map<Pair<MediaLibraryWorkKey, String>, List<OfflineChapterPage>> = emptyMap(),
        val paused: Map<Pair<MediaLibraryWorkKey, String>, OfflinePausedDownload> = emptyMap(),
    )

    private val operations = Mutex()
    private val state = MutableStateFlow(State())

    private fun <T> observe(read: (State) -> T): Flow<T> = state.map(read).distinctUntilChanged()

    private fun State.summary(key: MediaLibraryWorkKey): OfflineDownloadedWork? {
        val work = works[key] ?: return null
        val chapterList = chapters[key]?.values.orEmpty()
        if (chapterList.isEmpty()) return null
        return OfflineDownloadedWork(
            workKey = key,
            kind = key.mediaId.kind,
            pluginId = key.mediaId.pluginId,
            pluginName = work.pluginName,
            title = work.item.title,
            authors = work.item.authors,
            item = work.item,
            chapterCount = chapterList.size,
            totalBytes = chapterList.sumOf { it.totalBytes },
            updatedAtEpochMillis = work.updatedAtEpochMillis,
            coverBytes = work.coverBytes,
        )
    }

    override suspend fun cover(workKey: MediaLibraryWorkKey) = state.value.works[workKey]?.coverBytes?.copyOf()
    override suspend fun hasCover(workKey: MediaLibraryWorkKey) = state.value.works[workKey]?.coverBytes != null

    override fun works(): Flow<List<OfflineDownloadedWork>> = observe { current ->
        current.works.keys.mapNotNull { current.summary(it)?.copy(coverBytes = null) }
            .sortedWith(compareByDescending<OfflineDownloadedWork> { it.updatedAtEpochMillis }
                .thenBy { it.workKey.storageKey() })
    }

    override fun chapters(workKey: MediaLibraryWorkKey): Flow<List<OfflineDownloadedChapter>> = observe { current ->
        current.chapters[workKey]?.values.orEmpty()
            .sortedWith(compareBy<OfflineDownloadedChapter> { it.chapterIndex }.thenBy { it.chapterId })
    }

    override fun downloadedChapterIds(workKey: MediaLibraryWorkKey): Flow<Set<String>> = observe { current ->
        current.chapters[workKey]?.keys.orEmpty()
    }

    override suspend fun work(workKey: MediaLibraryWorkKey): OfflineDownloadedWork? =
        operations.withLock { state.value.summary(workKey) }

    override suspend fun chapterList(workKey: MediaLibraryWorkKey): List<OfflineDownloadedChapter> =
        operations.withLock {
            state.value.chapters[workKey]?.values.orEmpty()
                .sortedWith(compareBy<OfflineDownloadedChapter> { it.chapterIndex }.thenBy { it.chapterId })
        }

    override suspend fun chapterContent(workKey: MediaLibraryWorkKey, chapterId: String): OfflineChapterContent? =
        operations.withLock {
            val chapter = state.value.chapters[workKey]?.get(chapterId) ?: return@withLock null
            val pages = state.value.pages[workKey to chapterId].orEmpty()
            OfflineChapterContent(chapter, pages.map { it.pageIndex }.sorted())
        }

    override suspend fun pageBytes(workKey: MediaLibraryWorkKey, chapterId: String, pageIndex: Int): ByteArray? =
        operations.withLock {
            state.value.pages[workKey to chapterId]?.firstOrNull { it.pageIndex == pageIndex }?.bytes
        }

    override suspend fun pageBytesByUrl(workKey: MediaLibraryWorkKey, chapterId: String, imageUrl: String): ByteArray? =
        operations.withLock {
            state.value.pages[workKey to chapterId]?.firstOrNull { it.imageUrl == imageUrl }?.bytes
        }

    override suspend fun saveChapter(
        workKey: MediaLibraryWorkKey,
        pluginName: String,
        item: MediaItem,
        chapter: MediaChapter,
        chapterIndex: Int,
        textContent: String?,
        pages: List<OfflineChapterPage>,
        coverBytes: ByteArray?,
    ) {
        require(workKey.mediaId.kind == MediaKind.MANGA || workKey.mediaId.kind == MediaKind.NOVEL) {
            "Offline downloads only support manga and novel works."
        }
        require(chapterIndex >= 0) { "Invalid chapter index." }
        operations.withLock {
            val current = state.value
            val now = libraryNow(clock)
            val totalBytes = (textContent?.encodeToByteArray()?.size?.toLong() ?: 0L) +
                pages.sumOf { it.bytes.size.toLong() }
            val preservedCover = coverBytes ?: current.works[workKey]?.coverBytes
            val storedWork = StoredWork(
                workKey = workKey,
                pluginName = pluginName.ifBlank { workKey.mediaId.pluginId },
                item = item,
                updatedAtEpochMillis = now,
                coverBytes = preservedCover,
            )
            val chapterModel = OfflineDownloadedChapter(
                workKey = workKey,
                chapterId = chapter.id,
                chapterIndex = chapterIndex,
                title = chapter.title,
                chapter = chapter,
                textContent = textContent,
                pageCount = pages.size,
                totalBytes = totalBytes,
                downloadedAtEpochMillis = now,
            )
            val workChapters = current.chapters[workKey].orEmpty() + (chapter.id to chapterModel)
            state.value = current.copy(
                works = current.works + (workKey to storedWork),
                chapters = current.chapters + (workKey to workChapters),
                pages = current.pages + ((workKey to chapter.id) to pages.sortedBy { it.pageIndex }),
                paused = current.paused - (workKey to chapter.id),
            )
        }
    }

    override suspend fun deleteChapter(workKey: MediaLibraryWorkKey, chapterId: String) = operations.withLock {
        val current = state.value
        val chapters = current.chapters[workKey]
        val remaining = chapters?.minus(chapterId)
        if (remaining == null) {
            if ((workKey to chapterId) in current.paused) {
                state.value = current.copy(paused = current.paused - (workKey to chapterId))
            }
            return@withLock
        }
        val nextChapters = if (remaining.isEmpty()) current.chapters - workKey else current.chapters + (workKey to remaining)
        val nextWorks = if (remaining.isEmpty()) current.works - workKey else current.works
        state.value = current.copy(
            works = nextWorks,
            chapters = nextChapters,
            pages = current.pages - (workKey to chapterId),
            paused = current.paused - (workKey to chapterId),
        )
    }

    override suspend fun deleteWork(workKey: MediaLibraryWorkKey) = operations.withLock {
        val current = state.value
        state.value = current.copy(
            works = current.works - workKey,
            chapters = current.chapters - workKey,
            pages = current.pages.filterKeys { it.first != workKey },
            paused = current.paused.filterKeys { it.first != workKey },
        )
    }

    override suspend fun clearAll() = operations.withLock {
        state.value = State()
    }

    override suspend fun pausedDownloads(): List<OfflinePausedDownload> = operations.withLock {
        state.value.paused.values.sortedWith(compareBy<OfflinePausedDownload> { it.workKey.storageKey() }
            .thenBy { it.chapterIndex }.thenBy { it.chapter.id })
    }

    override suspend fun savePausedDownload(download: OfflinePausedDownload) {
        require(download.workKey.mediaId.kind == MediaKind.MANGA || download.workKey.mediaId.kind == MediaKind.NOVEL) {
            "Offline downloads only support manga and novel works."
        }
        require(download.chapterIndex >= 0 && download.completedPages >= 0 && download.totalPages >= 0) {
            "Invalid paused download progress."
        }
        operations.withLock {
            state.value = state.value.copy(
                paused = state.value.paused + ((download.workKey to download.chapter.id) to download),
            )
        }
    }

    override suspend fun deletePausedDownload(workKey: MediaLibraryWorkKey, chapterId: String) = operations.withLock {
        val current = state.value
        if ((workKey to chapterId) !in current.paused) return@withLock
        state.value = current.copy(paused = current.paused - (workKey to chapterId))
    }
}
