package crow.evilo.storage

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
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
import crow.evilo.plugin.api.PluginJson
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

@Entity(tableName = "offline_works")
data class OfflineWorkEntity(
    @PrimaryKey val workKey: String,
    val kind: String,
    val pluginId: String,
    val pluginName: String,
    val title: String,
    val authorsJson: String,
    val coverBytes: ByteArray?,
    val itemJson: String,
    val updatedAtEpochMillis: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfflineWorkEntity) return false
        return workKey == other.workKey &&
            kind == other.kind &&
            pluginId == other.pluginId &&
            pluginName == other.pluginName &&
            title == other.title &&
            authorsJson == other.authorsJson &&
            (coverBytes?.contentEquals(other.coverBytes) ?: (other.coverBytes == null)) &&
            itemJson == other.itemJson &&
            updatedAtEpochMillis == other.updatedAtEpochMillis
    }

    override fun hashCode(): Int {
        var result = workKey.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + pluginId.hashCode()
        result = 31 * result + pluginName.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + authorsJson.hashCode()
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        result = 31 * result + itemJson.hashCode()
        result = 31 * result + updatedAtEpochMillis.hashCode()
        return result
    }
}

@Entity(
    tableName = "offline_chapters",
    primaryKeys = ["workKey", "chapterId"],
    indices = [Index(value = ["workKey", "chapterIndex"])],
)
data class OfflineChapterEntity(
    val workKey: String,
    val chapterId: String,
    val chapterIndex: Int,
    val title: String,
    val chapterJson: String,
    val textContent: String?,
    val pageCount: Int,
    val totalBytes: Long,
    val downloadedAtEpochMillis: Long,
) {
    fun toModel(): OfflineDownloadedChapter = OfflineDownloadedChapter(
        workKey = libraryWorkKey(workKey),
        chapterId = chapterId,
        chapterIndex = chapterIndex,
        title = title,
        chapter = PluginJson.decodeFromString<MediaChapter>(chapterJson),
        textContent = textContent,
        pageCount = pageCount,
        totalBytes = totalBytes,
        downloadedAtEpochMillis = downloadedAtEpochMillis,
    )
}

@Entity(
    tableName = "offline_chapter_pages",
    primaryKeys = ["workKey", "chapterId", "pageIndex"],
)
data class OfflineChapterPageEntity(
    val workKey: String,
    val chapterId: String,
    val pageIndex: Int,
    val imageUrl: String,
    val bytes: ByteArray,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfflineChapterPageEntity) return false
        return workKey == other.workKey &&
            chapterId == other.chapterId &&
            pageIndex == other.pageIndex &&
            imageUrl == other.imageUrl &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = workKey.hashCode()
        result = 31 * result + chapterId.hashCode()
        result = 31 * result + pageIndex
        result = 31 * result + imageUrl.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

@Entity(tableName = "offline_paused_downloads", primaryKeys = ["workKey", "chapterId"])
data class OfflinePausedDownloadEntity(
    val workKey: String,
    val chapterId: String,
    val pluginName: String,
    val itemJson: String,
    val chapterJson: String,
    val chapterIndex: Int,
    val completedPages: Int,
    val totalPages: Int,
) {
    fun toModel(): OfflinePausedDownload = OfflinePausedDownload(
        workKey = libraryWorkKey(workKey),
        pluginName = pluginName,
        item = PluginJson.decodeFromString<MediaItem>(itemJson),
        chapter = PluginJson.decodeFromString<MediaChapter>(chapterJson),
        chapterIndex = chapterIndex,
        completedPages = completedPages,
        totalPages = totalPages,
    )
}

data class OfflineWorkSummaryRow(
    @Embedded val work: OfflineWorkEntity,
    val chapterCount: Int,
    val totalBytes: Long,
) {
    fun toModel(): OfflineDownloadedWork = OfflineDownloadedWork(
        workKey = libraryWorkKey(work.workKey),
        kind = MediaKind.valueOf(work.kind),
        pluginId = work.pluginId,
        pluginName = work.pluginName,
        title = work.title,
        authors = Json.decodeFromString<List<String>>(work.authorsJson),
        item = PluginJson.decodeFromString<MediaItem>(work.itemJson),
        chapterCount = chapterCount,
        totalBytes = totalBytes,
        updatedAtEpochMillis = work.updatedAtEpochMillis,
        coverBytes = work.coverBytes,
    )
}

@Dao
abstract class RoomOfflineDownloadStore : OfflineDownloadStore {
    @Query("""
        SELECT w.workKey, w.kind, w.pluginId, w.pluginName, w.title, w.authorsJson, NULL AS coverBytes,
            w.itemJson, w.updatedAtEpochMillis, COUNT(c.chapterId) AS chapterCount, COALESCE(SUM(c.totalBytes), 0) AS totalBytes
        FROM offline_works w
        JOIN offline_chapters c ON c.workKey = w.workKey
        GROUP BY w.workKey
        ORDER BY w.updatedAtEpochMillis DESC, w.workKey ASC
    """)
    protected abstract fun workSummariesFlow(): Flow<List<OfflineWorkSummaryRow>>

    @Query("""
        SELECT w.*, COUNT(c.chapterId) AS chapterCount, COALESCE(SUM(c.totalBytes), 0) AS totalBytes
        FROM offline_works w
        LEFT JOIN offline_chapters c ON c.workKey = w.workKey
        WHERE w.workKey = :workKey
        GROUP BY w.workKey
    """)
    protected abstract suspend fun workSummary(workKey: String): OfflineWorkSummaryRow?

    @Query("SELECT * FROM offline_chapters WHERE workKey = :workKey ORDER BY chapterIndex ASC, chapterId ASC")
    protected abstract fun chaptersFlow(workKey: String): Flow<List<OfflineChapterEntity>>

    @Query("SELECT chapterId FROM offline_chapters WHERE workKey = :workKey")
    protected abstract fun chapterIdsFlow(workKey: String): Flow<List<String>>

    @Query("SELECT * FROM offline_chapters WHERE workKey = :workKey ORDER BY chapterIndex ASC, chapterId ASC")
    protected abstract suspend fun chaptersForWork(workKey: String): List<OfflineChapterEntity>

    @Query("SELECT * FROM offline_chapters WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun chapterEntity(workKey: String, chapterId: String): OfflineChapterEntity?

    @Query("SELECT pageIndex FROM offline_chapter_pages WHERE workKey = :workKey AND chapterId = :chapterId ORDER BY pageIndex ASC")
    protected abstract suspend fun pageIndicesForChapter(workKey: String, chapterId: String): List<Int>

    @Query("SELECT bytes FROM offline_chapter_pages WHERE workKey = :workKey AND chapterId = :chapterId AND pageIndex = :pageIndex")
    protected abstract suspend fun pageBytesQuery(workKey: String, chapterId: String, pageIndex: Int): ByteArray?

    @Query("SELECT bytes FROM offline_chapter_pages WHERE workKey = :workKey AND chapterId = :chapterId AND imageUrl = :imageUrl LIMIT 1")
    protected abstract suspend fun pageBytesByUrlQuery(workKey: String, chapterId: String, imageUrl: String): ByteArray?

    @Query("SELECT coverBytes FROM offline_works WHERE workKey = :workKey")
    protected abstract suspend fun existingCoverBytes(workKey: String): ByteArray?

    @Query("SELECT EXISTS(SELECT 1 FROM offline_works WHERE workKey = :id AND length(coverBytes) > 0)")
    protected abstract suspend fun hasCoverBytes(id: String): Boolean

    override suspend fun cover(workKey: MediaLibraryWorkKey) = existingCoverBytes(workKey.storageKey())
    override suspend fun hasCover(workKey: MediaLibraryWorkKey) = hasCoverBytes(workKey.storageKey())

    @Query("SELECT * FROM offline_paused_downloads ORDER BY workKey ASC, chapterIndex ASC, chapterId ASC")
    protected abstract suspend fun pausedDownloadRows(): List<OfflinePausedDownloadEntity>

    @Upsert
    protected abstract suspend fun upsertPausedDownload(entity: OfflinePausedDownloadEntity)

    @Query("DELETE FROM offline_paused_downloads WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun deletePausedDownloadRow(workKey: String, chapterId: String)

    @Query("DELETE FROM offline_paused_downloads WHERE workKey = :workKey")
    protected abstract suspend fun deletePausedDownloadsForWork(workKey: String)

    @Query("DELETE FROM offline_paused_downloads")
    protected abstract suspend fun deleteAllPausedDownloads()

    // The same artwork can accompany thousands of chapters. Keep the BLOB in SQLite
    // rather than materializing it in Kotlin for every subsequent write.
    @Query("""
        INSERT INTO offline_works(workKey, kind, pluginId, pluginName, title, authorsJson, coverBytes, itemJson, updatedAtEpochMillis)
        VALUES (:id, :kind, :pluginId, :pluginName, :title, :authors, :cover, :item, :updated)
        ON CONFLICT(workKey) DO UPDATE SET pluginName = excluded.pluginName, title = excluded.title,
            authorsJson = excluded.authorsJson, coverBytes = COALESCE(excluded.coverBytes, offline_works.coverBytes),
            itemJson = excluded.itemJson, updatedAtEpochMillis = excluded.updatedAtEpochMillis
    """)
    protected abstract suspend fun upsertWork(id: String, kind: String, pluginId: String, pluginName: String,
        title: String, authors: String, cover: ByteArray?, item: String, updated: Long)

    @Upsert
    protected abstract suspend fun upsertChapter(chapter: OfflineChapterEntity)

    @Upsert
    protected abstract suspend fun upsertPages(pages: List<OfflineChapterPageEntity>)

    @Query("DELETE FROM offline_chapter_pages WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun deletePagesForChapter(workKey: String, chapterId: String)

    @Query("DELETE FROM offline_chapters WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun deleteChapterRow(workKey: String, chapterId: String)

    @Query("SELECT COUNT(*) FROM offline_chapters WHERE workKey = :workKey")
    protected abstract suspend fun remainingChapterCount(workKey: String): Int

    @Query("DELETE FROM offline_chapter_pages WHERE workKey = :workKey")
    protected abstract suspend fun deletePagesForWork(workKey: String)

    @Query("DELETE FROM offline_chapters WHERE workKey = :workKey")
    protected abstract suspend fun deleteChaptersForWork(workKey: String)

    @Query("DELETE FROM offline_works WHERE workKey = :workKey")
    protected abstract suspend fun deleteWorkRow(workKey: String)

    @Query("DELETE FROM offline_chapter_pages")
    protected abstract suspend fun deleteAllPages()

    @Query("DELETE FROM offline_chapters")
    protected abstract suspend fun deleteAllChapters()

    @Query("DELETE FROM offline_works")
    protected abstract suspend fun deleteAllWorks()

    override fun works(): Flow<List<OfflineDownloadedWork>> =
        workSummariesFlow().map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

    override fun chapters(workKey: MediaLibraryWorkKey): Flow<List<OfflineDownloadedChapter>> =
        chaptersFlow(workKey.storageKey()).map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

    override fun downloadedChapterIds(workKey: MediaLibraryWorkKey): Flow<Set<String>> =
        chapterIdsFlow(workKey.storageKey()).map { it.toSet() }.distinctUntilChanged()

    override suspend fun work(workKey: MediaLibraryWorkKey): OfflineDownloadedWork? =
        workSummary(workKey.storageKey())?.takeIf { it.chapterCount > 0 }?.toModel()

    override suspend fun chapterList(workKey: MediaLibraryWorkKey): List<OfflineDownloadedChapter> =
        chaptersForWork(workKey.storageKey()).map { it.toModel() }

    @Transaction
    override suspend fun chapterContent(workKey: MediaLibraryWorkKey, chapterId: String): OfflineChapterContent? {
        val key = workKey.storageKey()
        val chapter = chapterEntity(key, chapterId)?.toModel() ?: return null
        return OfflineChapterContent(chapter, pageIndicesForChapter(key, chapterId))
    }

    override suspend fun pageBytes(workKey: MediaLibraryWorkKey, chapterId: String, pageIndex: Int): ByteArray? =
        pageBytesQuery(workKey.storageKey(), chapterId, pageIndex)

    override suspend fun pageBytesByUrl(workKey: MediaLibraryWorkKey, chapterId: String, imageUrl: String): ByteArray? =
        pageBytesByUrlQuery(workKey.storageKey(), chapterId, imageUrl)

    @Transaction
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
        val key = workKey.storageKey()
        val now = libraryNow(Clock.System)
        val totalBytes = (textContent?.encodeToByteArray()?.size?.toLong() ?: 0L) +
            pages.sumOf { it.bytes.size.toLong() }
        upsertWork(key, workKey.mediaId.kind.name, workKey.mediaId.pluginId,
            pluginName.ifBlank { workKey.mediaId.pluginId }, item.title, Json.encodeToString(item.authors),
            coverBytes, PluginJson.encodeToString(item), now)
        deletePausedDownloadRow(key, chapter.id)
        deletePagesForChapter(key, chapter.id)
        upsertChapter(
            OfflineChapterEntity(
                workKey = key,
                chapterId = chapter.id,
                chapterIndex = chapterIndex,
                title = chapter.title,
                chapterJson = PluginJson.encodeToString(chapter),
                textContent = textContent,
                pageCount = pages.size,
                totalBytes = totalBytes,
                downloadedAtEpochMillis = now,
            ),
        )
        if (pages.isNotEmpty()) {
            upsertPages(pages.map { page ->
                OfflineChapterPageEntity(key, chapter.id, page.pageIndex, page.imageUrl, page.bytes)
            })
        }
    }

    @Transaction
    override suspend fun deleteChapter(workKey: MediaLibraryWorkKey, chapterId: String) {
        val key = workKey.storageKey()
        deletePagesForChapter(key, chapterId)
        deleteChapterRow(key, chapterId)
        deletePausedDownloadRow(key, chapterId)
        if (remainingChapterCount(key) == 0) {
            deleteWorkRow(key)
        }
    }

    @Transaction
    override suspend fun deleteWork(workKey: MediaLibraryWorkKey) {
        val key = workKey.storageKey()
        deletePagesForWork(key)
        deleteChaptersForWork(key)
        deletePausedDownloadsForWork(key)
        deleteWorkRow(key)
    }

    @Transaction
    override suspend fun clearAll() {
        deleteAllPages()
        deleteAllChapters()
        deleteAllWorks()
        deleteAllPausedDownloads()
    }

    override suspend fun pausedDownloads(): List<OfflinePausedDownload> =
        pausedDownloadRows().map { it.toModel() }

    override suspend fun savePausedDownload(download: OfflinePausedDownload) {
        require(download.workKey.mediaId.kind == MediaKind.MANGA || download.workKey.mediaId.kind == MediaKind.NOVEL) {
            "Offline downloads only support manga and novel works."
        }
        require(download.chapterIndex >= 0 && download.completedPages >= 0 && download.totalPages >= 0) {
            "Invalid paused download progress."
        }
        upsertPausedDownload(
            OfflinePausedDownloadEntity(
                workKey = download.workKey.storageKey(),
                chapterId = download.chapter.id,
                pluginName = download.pluginName.ifBlank { download.workKey.mediaId.pluginId },
                itemJson = PluginJson.encodeToString(download.item),
                chapterJson = PluginJson.encodeToString(download.chapter),
                chapterIndex = download.chapterIndex,
                completedPages = download.completedPages,
                totalPages = download.totalPages,
            ),
        )
    }

    override suspend fun deletePausedDownload(workKey: MediaLibraryWorkKey, chapterId: String) {
        deletePausedDownloadRow(workKey.storageKey(), chapterId)
    }
}
