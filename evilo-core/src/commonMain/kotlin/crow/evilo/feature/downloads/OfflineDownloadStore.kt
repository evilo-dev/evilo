package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlinx.coroutines.flow.Flow

data class OfflineDownloadedWork(
    val workKey: MediaLibraryWorkKey,
    val kind: MediaKind,
    val pluginId: String,
    val pluginName: String,
    val title: String,
    val authors: List<String>,
    val item: MediaItem,
    val chapterCount: Int,
    val totalBytes: Long,
    val updatedAtEpochMillis: Long,
    val coverBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfflineDownloadedWork) return false
        return workKey == other.workKey &&
            kind == other.kind &&
            pluginId == other.pluginId &&
            pluginName == other.pluginName &&
            title == other.title &&
            authors == other.authors &&
            item == other.item &&
            chapterCount == other.chapterCount &&
            totalBytes == other.totalBytes &&
            updatedAtEpochMillis == other.updatedAtEpochMillis &&
            (coverBytes?.contentEquals(other.coverBytes) ?: (other.coverBytes == null))
    }

    override fun hashCode(): Int {
        var result = workKey.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + pluginId.hashCode()
        result = 31 * result + pluginName.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + authors.hashCode()
        result = 31 * result + item.hashCode()
        result = 31 * result + chapterCount
        result = 31 * result + totalBytes.hashCode()
        result = 31 * result + updatedAtEpochMillis.hashCode()
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class OfflineDownloadedChapter(
    val workKey: MediaLibraryWorkKey,
    val chapterId: String,
    val chapterIndex: Int,
    val title: String,
    val chapter: MediaChapter,
    val textContent: String?,
    val pageCount: Int,
    val totalBytes: Long,
    val downloadedAtEpochMillis: Long,
)

data class OfflineChapterPage(
    val pageIndex: Int,
    val imageUrl: String,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfflineChapterPage) return false
        return pageIndex == other.pageIndex && imageUrl == other.imageUrl && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = pageIndex
        result = 31 * result + imageUrl.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

data class OfflineChapterContent(
    val chapter: OfflineDownloadedChapter,
    val pageIndices: List<Int>,
)

/** Persisted paused queue entry; completed progress counts survive restarts without auto-starting. */
data class OfflinePausedDownload(
    val workKey: MediaLibraryWorkKey,
    val pluginName: String,
    val item: MediaItem,
    val chapter: MediaChapter,
    val chapterIndex: Int,
    val completedPages: Int = 0,
    val totalPages: Int = 0,
)

/** Persistent storage for offline manga and novel chapters. */
interface OfflineDownloadStore {
    /** Summaries never materialize a whole library of BLOBs. Use work() for a reader session. */
    fun works(): Flow<List<OfflineDownloadedWork>>
    suspend fun cover(workKey: MediaLibraryWorkKey): ByteArray? = work(workKey)?.coverBytes
    suspend fun hasCover(workKey: MediaLibraryWorkKey): Boolean = cover(workKey) != null
    fun chapters(workKey: MediaLibraryWorkKey): Flow<List<OfflineDownloadedChapter>>
    fun downloadedChapterIds(workKey: MediaLibraryWorkKey): Flow<Set<String>>

    suspend fun work(workKey: MediaLibraryWorkKey): OfflineDownloadedWork?
    suspend fun chapterList(workKey: MediaLibraryWorkKey): List<OfflineDownloadedChapter>
    suspend fun chapterContent(workKey: MediaLibraryWorkKey, chapterId: String): OfflineChapterContent?
    suspend fun pageBytes(workKey: MediaLibraryWorkKey, chapterId: String, pageIndex: Int): ByteArray?
    suspend fun pageBytesByUrl(workKey: MediaLibraryWorkKey, chapterId: String, imageUrl: String): ByteArray?

    suspend fun saveChapter(
        workKey: MediaLibraryWorkKey,
        pluginName: String,
        item: MediaItem,
        chapter: MediaChapter,
        chapterIndex: Int,
        textContent: String?,
        pages: List<OfflineChapterPage>,
        coverBytes: ByteArray? = null,
    )

    suspend fun deleteChapter(workKey: MediaLibraryWorkKey, chapterId: String)
    suspend fun deleteWork(workKey: MediaLibraryWorkKey)
    suspend fun clearAll()

    /** Persisted paused tasks. Saving/removing is independent from downloaded chapters. */
    suspend fun pausedDownloads(): List<OfflinePausedDownload>
    suspend fun savePausedDownload(download: OfflinePausedDownload)
    suspend fun deletePausedDownload(workKey: MediaLibraryWorkKey, chapterId: String)
}
