package crow.evilo.storage

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import crow.evilo.feature.library.MAX_LIBRARY_COVER_BYTES
import crow.evilo.feature.library.LIBRARY_COVER_BUDGET
import crow.evilo.feature.library.LIBRARY_COVER_COUNT
import crow.evilo.model.isMediaMetadataText
import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.DailyReadingStat
import crow.evilo.feature.library.LibraryMatchWindow
import crow.evilo.feature.library.ReadingStatsReset
import crow.evilo.feature.library.MEDIA_LIBRARY_MAX_SAFE_INTEGER
import crow.evilo.feature.library.MediaLibraryBookmark
import crow.evilo.feature.library.MediaLibraryCategory
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryExportData
import crow.evilo.feature.library.MediaLibraryFavorite
import crow.evilo.feature.library.MediaLibraryHistoryEntry
import crow.evilo.feature.library.MediaLibraryImportResult
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryReopenReference
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryUpdate
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.libraryBookmarkMatchesFilter
import crow.evilo.feature.library.libraryUpdateMatchesFilter
import crow.evilo.feature.library.libraryWorkMatchesFilter
import crow.evilo.feature.library.mediaLibraryCategoryName
import crow.evilo.feature.library.mediaLibraryDayKey
import crow.evilo.feature.library.mediaLibraryEpochMillis
import crow.evilo.feature.reader.ReaderReadingProgress
import crow.evilo.model.MediaKind
import kotlin.time.Clock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

@Entity(tableName = "media_library_covers")
class MediaLibraryCoverEntity(@PrimaryKey val workKey: String, val bytes: ByteArray, val savedAt: Long)

@Entity(tableName = "media_library_works")
data class MediaLibraryWorkEntity(
    @PrimaryKey val workKey: String,
    val kind: String,
    val title: String,
    val authorsJson: String,
    val reopenUrl: String?,
    val snapshotAtEpochMillis: Long,
    val pluginName: String? = null,
) {
    fun snapshot() = MediaLibraryWorkSnapshot(
        libraryWorkKey(workKey), title, Json.decodeFromString<List<String>>(authorsJson),
        reopenUrl?.let { MediaLibraryReopenReference.parse(it) }, pluginName?.takeIf { isMediaMetadataText(it) },
    )
}

@Entity(tableName = "media_library_favorites", indices = [Index(
    value = ["addedAtEpochMillis", "workKey"], orders = [Index.Order.DESC, Index.Order.ASC],
)])
data class MediaLibraryFavoriteEntity(
    @PrimaryKey val workKey: String,
    val addedAtEpochMillis: Long,
    val generation: Long,
    val hasBaseline: Boolean,
)

@Entity(tableName = "media_library_positions")
data class MediaLibraryPositionEntity(
    @PrimaryKey val workKey: String,
    val chapterId: String,
    val textCharacter: Int,
    val imageIndex: Int?,
    val scrollOffset: Int,
    val updatedAtEpochMillis: Long,
    val videoPositionMs: Long? = null,
    val videoDurationMs: Long? = null,
    @ColumnInfo(defaultValue = "0") val videoCompleted: Boolean = false,
) {
    fun position() = MediaLibraryPosition(
        chapterId, textCharacter, imageIndex, scrollOffset, updatedAtEpochMillis,
        videoPositionMs, videoDurationMs, videoCompleted,
    ).also { checkLibraryPosition(libraryWorkKey(workKey).mediaId.kind, it) }
}

@Entity(tableName = "media_library_history", indices = [Index(
    value = ["readAtEpochMillis", "workKey"], orders = [Index.Order.DESC, Index.Order.ASC],
)])
data class MediaLibraryHistoryEntity(@PrimaryKey val workKey: String, val readAtEpochMillis: Long)

/** Every ID ever seen in this favorite generation; only discoveries carry a title and timestamp. */
@Entity(tableName = "media_library_chapters", primaryKeys = ["workKey", "chapterId"], indices = [Index(
    value = ["discoveredAtEpochMillis", "workKey", "chapterId"],
    orders = [Index.Order.DESC, Index.Order.ASC, Index.Order.ASC],
)])
data class MediaLibraryChapterEntity(
    val workKey: String,
    val chapterId: String,
    val title: String?,
    val discoveredAtEpochMillis: Long?,
)

@Entity(tableName = "media_library_bookmarks", primaryKeys = ["workKey", "chapterId"], indices = [Index(
    value = ["addedAtEpochMillis", "workKey", "chapterId"],
    orders = [Index.Order.DESC, Index.Order.ASC, Index.Order.ASC],
)])
data class MediaLibraryBookmarkEntity(
    val workKey: String,
    val chapterId: String,
    val chapterTitle: String,
    val addedAtEpochMillis: Long,
)

/** Explicitly read chapters per work; absence means unread. */
@Entity(tableName = "media_library_chapter_reads", primaryKeys = ["workKey", "chapterId"])
data class MediaLibraryChapterReadEntity(
    val workKey: String,
    val chapterId: String,
)

/** Last favorite generation, history cutoffs, and confirmed legacy import markers. */
@Entity(tableName = "media_library_state")
data class MediaLibraryStateEntity(@PrimaryKey val key: String, val value: Long)

@Entity(
    tableName = "media_library_categories",
    indices = [Index(value = ["name"], unique = true)],
)
data class MediaLibraryCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sortOrder: Int,
    val createdAtEpochMillis: Long,
) {
    fun toModel() = MediaLibraryCategory(id, name, sortOrder, createdAtEpochMillis)
}

@Entity(
    tableName = "media_library_favorite_categories",
    primaryKeys = ["workKey", "categoryId"],
    indices = [Index(value = ["categoryId", "workKey"])],
)
data class MediaLibraryFavoriteCategoryEntity(
    val workKey: String,
    val categoryId: Long,
)

@Entity(
    tableName = "media_library_reading_stats",
    primaryKeys = ["day", "kind"],
    indices = [Index(value = ["day", "kind"], orders = [Index.Order.DESC, Index.Order.ASC])],
)
data class MediaLibraryReadingStatEntity(
    val day: String,
    val kind: String,
    val durationMillis: Long,
    val chaptersCompleted: Int,
    val sessionsCount: Int,
    val updatedAtEpochMillis: Long,
) {
    fun toModel() = DailyReadingStat(
        day = day,
        kind = MediaKind.valueOf(kind),
        durationMillis = durationMillis,
        chaptersCompleted = chaptersCompleted,
        sessionsCount = sessionsCount,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )
}

data class MediaLibraryFavoriteRow(
    @Embedded val work: MediaLibraryWorkEntity,
    val addedAtEpochMillis: Long,
    val generation: Long,
) {
    fun favorite() = MediaLibraryFavorite(work.snapshot(), addedAtEpochMillis, generation)
}

data class MediaLibraryHistoryRow(
    @Embedded val work: MediaLibraryWorkEntity,
    val readAtEpochMillis: Long,
    val chapterId: String,
    val textCharacter: Int,
    val imageIndex: Int?,
    val scrollOffset: Int,
    val updatedAtEpochMillis: Long,
    val videoPositionMs: Long?,
    val videoDurationMs: Long?,
    val videoCompleted: Boolean,
) {
    fun entry(): MediaLibraryHistoryEntry {
        val snapshot = work.snapshot()
        val position = MediaLibraryPosition(
            chapterId, textCharacter, imageIndex, scrollOffset, updatedAtEpochMillis,
            videoPositionMs, videoDurationMs, videoCompleted,
        )
        checkLibraryPosition(snapshot.key.mediaId.kind, position)
        return MediaLibraryHistoryEntry(snapshot, readAtEpochMillis, position)
    }
}

data class MediaLibraryUpdateRow(
    @Embedded val work: MediaLibraryWorkEntity,
    val chapterId: String,
    val chapterTitle: String,
    val discoveredAtEpochMillis: Long,
) {
    fun update() = MediaLibraryUpdate(work.snapshot(), MediaLibraryChapter(chapterId, chapterTitle), discoveredAtEpochMillis)
}

data class MediaLibraryBookmarkRow(
    @Embedded val work: MediaLibraryWorkEntity,
    val chapterId: String,
    val chapterTitle: String,
    val addedAtEpochMillis: Long,
) {
    fun bookmark() = MediaLibraryBookmark(work.snapshot(), MediaLibraryChapter(chapterId, chapterTitle), addedAtEpochMillis)
}

private const val FAVORITE_ROWS = """
    SELECT w.*, f.addedAtEpochMillis, f.generation
    FROM media_library_favorites f JOIN media_library_works w ON w.workKey = f.workKey
"""
private const val FAVORITE_ORDER = " ORDER BY f.addedAtEpochMillis DESC, f.workKey"
private const val BOOKMARK_ROWS = """
    SELECT w.*, b.chapterId, b.chapterTitle, b.addedAtEpochMillis
    FROM media_library_bookmarks b JOIN media_library_works w ON w.workKey = b.workKey
"""
private const val GLOBAL_HISTORY = "history"
private const val FAVORITE_GENERATION = "favorite-generation"
private fun libraryHistoryCutoff(workKey: String) = "$GLOBAL_HISTORY:$workKey"
// A serialized work key has at least four colons, so these keys cannot collide with work cutoffs.
private fun libraryKindHistoryCutoff(kind: MediaKind) = "$GLOBAL_HISTORY:${kind.name}"

@Dao
abstract class RoomMediaLibraryStore : MediaLibraryStore {
    @Query("""
        SELECT COALESCE(
            (SELECT coverBytes FROM offline_works WHERE workKey = :id AND length(coverBytes) > 0),
            (SELECT bytes FROM media_library_covers WHERE workKey = :id))
    """)
    protected abstract suspend fun coverBytes(id: String): ByteArray?

    @Query("""
        SELECT EXISTS (SELECT workKey FROM media_library_history WHERE workKey = :id
            UNION ALL SELECT workKey FROM media_library_favorites WHERE workKey = :id
            UNION ALL SELECT workKey FROM media_library_bookmarks WHERE workKey = :id)
    """)
    protected abstract suspend fun retainsCover(id: String): Boolean

    @Upsert
    protected abstract suspend fun putCover(cover: MediaLibraryCoverEntity)

    @Query("SELECT COUNT(*) FROM media_library_covers")
    protected abstract suspend fun coverCount(): Int

    @Query("SELECT COALESCE(SUM(length(bytes)), 0) FROM media_library_covers")
    protected abstract suspend fun coverSize(): Long

    @Query("DELETE FROM media_library_covers WHERE workKey = (SELECT workKey FROM media_library_covers ORDER BY savedAt, workKey LIMIT 1)")
    protected abstract suspend fun evictCover()

    @Query("""
        DELETE FROM media_library_covers WHERE workKey NOT IN (
            SELECT workKey FROM media_library_history UNION SELECT workKey FROM media_library_favorites
            UNION SELECT workKey FROM media_library_bookmarks)
    """)
    protected abstract suspend fun pruneCovers()

    override suspend fun workCover(key: MediaLibraryWorkKey): ByteArray? = coverBytes(key.storageKey())

    @Transaction
    override suspend fun saveWorkCover(key: MediaLibraryWorkKey, bytes: ByteArray) {
        require(bytes.size in 1..MAX_LIBRARY_COVER_BYTES)
        val id = key.storageKey()
        if (!retainsCover(id)) return
        putCover(MediaLibraryCoverEntity(id, bytes.copyOf(), libraryNow(Clock.System)))
        while (coverCount() > LIBRARY_COVER_COUNT || coverSize() > LIBRARY_COVER_BUDGET) evictCover()
    }

    @Query("SELECT * FROM media_library_works WHERE workKey = :workKey")
    protected abstract fun workFlow(workKey: String): Flow<MediaLibraryWorkEntity?>

    @Query("SELECT * FROM media_library_positions WHERE workKey = :workKey")
    protected abstract fun positionFlow(workKey: String): Flow<MediaLibraryPositionEntity?>

    @Query(FAVORITE_ROWS + " WHERE f.workKey = :workKey")
    protected abstract fun favoriteFlow(workKey: String): Flow<MediaLibraryFavoriteRow?>

    @Query(FAVORITE_ROWS + " WHERE (:kind IS NULL OR w.kind = :kind)" + FAVORITE_ORDER + " LIMIT :limit OFFSET :offset")
    protected abstract fun favoritePage(kind: String?, limit: Int, offset: Int): Flow<List<MediaLibraryFavoriteRow>>

    @Query(
        FAVORITE_ROWS +
            " WHERE (:kind IS NULL OR w.kind = :kind)" +
            " AND (:categoryId IS NULL OR EXISTS(SELECT 1 FROM media_library_favorite_categories fc WHERE fc.workKey = f.workKey AND fc.categoryId = :categoryId))" +
            FAVORITE_ORDER + " LIMIT :limit OFFSET :offset",
    )
    protected abstract fun favoritePageInCategory(kind: String?, categoryId: Long?, limit: Int, offset: Int): Flow<List<MediaLibraryFavoriteRow>>

    @Query("SELECT * FROM media_library_categories ORDER BY sortOrder ASC, id ASC")
    protected abstract fun categoriesFlow(): Flow<List<MediaLibraryCategoryEntity>>

    @Query("SELECT * FROM media_library_categories ORDER BY sortOrder ASC, id ASC")
    protected abstract suspend fun allCategories(): List<MediaLibraryCategoryEntity>

    @Query("SELECT * FROM media_library_categories WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    protected abstract suspend fun categoryByNameIgnoreCase(name: String): MediaLibraryCategoryEntity?

    @Query("SELECT * FROM media_library_categories WHERE id = :id LIMIT 1")
    protected abstract suspend fun categoryById(id: Long): MediaLibraryCategoryEntity?

    @Query("SELECT MAX(sortOrder) FROM media_library_categories")
    protected abstract suspend fun maxCategorySortOrder(): Int?

    @Insert
    protected abstract suspend fun insertCategory(category: MediaLibraryCategoryEntity): Long

    @Query("UPDATE media_library_categories SET name = :name WHERE id = :id")
    protected abstract suspend fun updateCategoryName(id: Long, name: String)

    @Query("DELETE FROM media_library_favorite_categories WHERE categoryId = :categoryId")
    protected abstract suspend fun deleteFavoriteCategoriesByCategory(categoryId: Long)

    @Query("DELETE FROM media_library_categories WHERE id = :id")
    protected abstract suspend fun deleteCategoryRow(id: Long)

    @Query("SELECT categoryId FROM media_library_favorite_categories WHERE workKey = :workKey")
    protected abstract fun favoriteCategoryIdsFlow(workKey: String): Flow<List<Long>>

    @Query("SELECT * FROM media_library_favorite_categories")
    protected abstract suspend fun allFavoriteCategories(): List<MediaLibraryFavoriteCategoryEntity>

    @Query("DELETE FROM media_library_favorite_categories WHERE workKey = :workKey")
    protected abstract suspend fun deleteFavoriteCategoriesForWork(workKey: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertFavoriteCategories(entries: List<MediaLibraryFavoriteCategoryEntity>)

    @Query("SELECT * FROM media_library_reading_stats ORDER BY day DESC, kind ASC LIMIT :limitRows")
    protected abstract fun readingStatsFlow(limitRows: Int): Flow<List<MediaLibraryReadingStatEntity>>

    @Query("SELECT * FROM media_library_reading_stats ORDER BY day DESC, kind ASC")
    protected abstract suspend fun allReadingStats(): List<MediaLibraryReadingStatEntity>

    @Query("""
        INSERT INTO media_library_reading_stats(day, kind, durationMillis, chaptersCompleted, sessionsCount, updatedAtEpochMillis)
        VALUES (:day, :kind, :durationDelta, :chaptersDelta, :sessionsDelta, :updatedAt)
        ON CONFLICT(day, kind) DO UPDATE SET
            durationMillis = MIN($MEDIA_LIBRARY_MAX_SAFE_INTEGER, media_library_reading_stats.durationMillis + excluded.durationMillis),
            chaptersCompleted = media_library_reading_stats.chaptersCompleted + excluded.chaptersCompleted,
            sessionsCount = media_library_reading_stats.sessionsCount + excluded.sessionsCount,
            updatedAtEpochMillis = MAX(media_library_reading_stats.updatedAtEpochMillis, excluded.updatedAtEpochMillis)
    """)
    protected abstract suspend fun upsertReadingStatDelta(
        day: String,
        kind: String,
        durationDelta: Long,
        chaptersDelta: Int,
        sessionsDelta: Int,
        updatedAt: Long,
    )

    @Query("""
        INSERT INTO media_library_reading_stats(day, kind, durationMillis, chaptersCompleted, sessionsCount, updatedAtEpochMillis)
        VALUES (:day, :kind, :durationMillis, :chaptersCompleted, :sessionsCount, :updatedAt)
        ON CONFLICT(day, kind) DO UPDATE SET
            durationMillis = MAX(media_library_reading_stats.durationMillis, excluded.durationMillis),
            chaptersCompleted = MAX(media_library_reading_stats.chaptersCompleted, excluded.chaptersCompleted),
            sessionsCount = MAX(media_library_reading_stats.sessionsCount, excluded.sessionsCount),
            updatedAtEpochMillis = MAX(media_library_reading_stats.updatedAtEpochMillis, excluded.updatedAtEpochMillis)
    """)
    protected abstract suspend fun mergeReadingStat(
        day: String,
        kind: String,
        durationMillis: Long,
        chaptersCompleted: Int,
        sessionsCount: Int,
        updatedAt: Long,
    )

    @Query("DELETE FROM media_library_reading_stats")
    protected abstract suspend fun deleteAllReadingStats()

    @Query("SELECT * FROM media_library_works ORDER BY workKey ASC")
    protected abstract suspend fun allWorks(): List<MediaLibraryWorkEntity>

    @Query("SELECT * FROM media_library_positions ORDER BY workKey ASC")
    protected abstract suspend fun allPositions(): List<MediaLibraryPositionEntity>

    @Query("""
        SELECT w.*, h.readAtEpochMillis, p.chapterId, p.textCharacter, p.imageIndex, p.scrollOffset,
            p.updatedAtEpochMillis, p.videoPositionMs, p.videoDurationMs, p.videoCompleted
        FROM media_library_history h
        JOIN media_library_works w ON w.workKey = h.workKey
        JOIN media_library_positions p ON p.workKey = h.workKey
        ORDER BY h.readAtEpochMillis DESC, h.workKey
    """)
    protected abstract suspend fun allHistoryRows(): List<MediaLibraryHistoryRow>

    @Query(BOOKMARK_ROWS + " ORDER BY b.addedAtEpochMillis DESC, b.workKey, b.chapterId")
    protected abstract suspend fun allBookmarkRows(): List<MediaLibraryBookmarkRow>

    @Query("DELETE FROM media_library_favorite_categories")
    protected abstract suspend fun deleteAllFavoriteCategories()

    @Query("DELETE FROM media_library_categories")
    protected abstract suspend fun deleteAllCategories()

    @Query("DELETE FROM media_library_favorites")
    protected abstract suspend fun deleteAllFavorites()

    @Query("DELETE FROM media_library_chapters")
    protected abstract suspend fun deleteAllChapters()

    @Query("DELETE FROM media_library_bookmarks")
    protected abstract suspend fun deleteAllBookmarks()

    @Query("DELETE FROM media_library_positions")
    protected abstract suspend fun deleteAllPositions()

    @Query("DELETE FROM media_library_works")
    protected abstract suspend fun deleteAllWorks()

    @Query("DELETE FROM media_library_state WHERE key = 'history' OR key LIKE 'history:%'")
    protected abstract suspend fun clearHistoryCutoffs()

    @Query("""
        INSERT INTO media_library_history(workKey, readAtEpochMillis)
        VALUES (:workKey, :readAt)
        ON CONFLICT(workKey) DO UPDATE SET readAtEpochMillis = MAX(media_library_history.readAtEpochMillis, excluded.readAtEpochMillis)
    """)
    protected abstract suspend fun upsertHistoryDirect(workKey: String, readAt: Long)

    @Query(FAVORITE_ROWS + FAVORITE_ORDER)
    protected abstract suspend fun refreshFavorites(): List<MediaLibraryFavoriteRow>

    @Query("""
        SELECT w.*, h.readAtEpochMillis, p.chapterId, p.textCharacter, p.imageIndex, p.scrollOffset,
            p.updatedAtEpochMillis, p.videoPositionMs, p.videoDurationMs, p.videoCompleted
        FROM media_library_history h
        JOIN media_library_works w ON w.workKey = h.workKey
        JOIN media_library_positions p ON p.workKey = h.workKey
        WHERE (:kind IS NULL OR w.kind = :kind)
        ORDER BY h.readAtEpochMillis DESC, h.workKey LIMIT :limit OFFSET :offset
    """)
    protected abstract fun historyPage(kind: String?, limit: Int, offset: Int): Flow<List<MediaLibraryHistoryRow>>

    @Query("""
        SELECT w.*, c.chapterId, COALESCE(c.title, '') AS chapterTitle, c.discoveredAtEpochMillis
        FROM media_library_chapters c
        JOIN media_library_favorites f ON f.workKey = c.workKey
        JOIN media_library_works w ON w.workKey = c.workKey
        WHERE c.discoveredAtEpochMillis IS NOT NULL AND (:kind IS NULL OR w.kind = :kind)
        ORDER BY c.discoveredAtEpochMillis DESC, c.workKey, c.chapterId LIMIT :limit OFFSET :offset
    """)
    protected abstract fun updatePage(kind: String?, limit: Int, offset: Int): Flow<List<MediaLibraryUpdateRow>>

    @Query(BOOKMARK_ROWS + " WHERE b.workKey = :workKey AND b.chapterId = :chapterId")
    protected abstract fun bookmarkFlow(workKey: String, chapterId: String): Flow<MediaLibraryBookmarkRow?>

    @Query(BOOKMARK_ROWS + " WHERE w.kind = :kind ORDER BY b.addedAtEpochMillis DESC, b.workKey, b.chapterId LIMIT :limit OFFSET :offset")
    protected abstract fun bookmarkPage(kind: String, limit: Int, offset: Int): Flow<List<MediaLibraryBookmarkRow>>

    @Query("SELECT chapterId FROM media_library_chapter_reads WHERE workKey = :workKey ORDER BY chapterId ASC")
    protected abstract fun chapterReadsFlow(workKey: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM media_library_chapter_reads WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract fun chapterReadCountFlow(workKey: String, chapterId: String): Flow<Int>

    @Query("SELECT * FROM media_library_chapter_reads ORDER BY workKey ASC, chapterId ASC")
    protected abstract suspend fun allChapterReads(): List<MediaLibraryChapterReadEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertChapterRead(entry: MediaLibraryChapterReadEntity)

    @Query("DELETE FROM media_library_chapter_reads WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun deleteChapterRead(workKey: String, chapterId: String)

    @Query("DELETE FROM media_library_chapter_reads WHERE workKey = :workKey")
    protected abstract suspend fun deleteChapterReads(workKey: String)

    @Query("DELETE FROM media_library_chapter_reads")
    protected abstract suspend fun deleteAllChapterReads()

    @Query("""
        INSERT INTO media_library_works(workKey, kind, title, authorsJson, reopenUrl, snapshotAtEpochMillis, pluginName)
        VALUES (:workKey, :kind, :title, :authorsJson, :reopenUrl, :snapshotAt, :pluginName)
        ON CONFLICT(workKey) DO UPDATE SET title = excluded.title, authorsJson = excluded.authorsJson,
            pluginName = COALESCE(excluded.pluginName, media_library_works.pluginName),
            reopenUrl = CASE WHEN excluded.snapshotAtEpochMillis = media_library_works.snapshotAtEpochMillis
                AND media_library_works.reopenUrl IS NULL THEN NULL ELSE excluded.reopenUrl END,
            snapshotAtEpochMillis = excluded.snapshotAtEpochMillis
        WHERE excluded.snapshotAtEpochMillis >= media_library_works.snapshotAtEpochMillis
            AND excluded.snapshotAtEpochMillis != $BOOKMARK_ONLY_SNAPSHOT_AT
    """)
    protected abstract suspend fun upsertWork(workKey: String, kind: String, title: String, authorsJson: String, reopenUrl: String?, snapshotAt: Long, pluginName: String?)

    @Query("""
        INSERT INTO media_library_positions(workKey, chapterId, textCharacter, imageIndex, scrollOffset,
            updatedAtEpochMillis, videoPositionMs, videoDurationMs, videoCompleted)
        VALUES (:workKey, :chapterId, :textCharacter, :imageIndex, :scrollOffset,
            :updatedAt, :videoPositionMs, :videoDurationMs, :videoCompleted)
        ON CONFLICT(workKey) DO UPDATE SET chapterId = excluded.chapterId, textCharacter = excluded.textCharacter,
            imageIndex = excluded.imageIndex, scrollOffset = excluded.scrollOffset,
            updatedAtEpochMillis = excluded.updatedAtEpochMillis, videoPositionMs = excluded.videoPositionMs,
            videoDurationMs = excluded.videoDurationMs, videoCompleted = excluded.videoCompleted
        WHERE excluded.updatedAtEpochMillis >= media_library_positions.updatedAtEpochMillis
    """)
    protected abstract suspend fun upsertPosition(
        workKey: String,
        chapterId: String,
        textCharacter: Int,
        imageIndex: Int?,
        scrollOffset: Int,
        updatedAt: Long,
        videoPositionMs: Long?,
        videoDurationMs: Long?,
        videoCompleted: Boolean,
    )

    @Query("""
        INSERT INTO media_library_history(workKey, readAtEpochMillis)
        SELECT :workKey, :readAt WHERE :readAt > COALESCE((
            SELECT MAX(`value`) FROM media_library_state WHERE `key` IN ('history', :kindCutoff, :workCutoff)
        ), -1)
        ON CONFLICT(workKey) DO UPDATE SET readAtEpochMillis = excluded.readAtEpochMillis
        WHERE excluded.readAtEpochMillis > media_library_history.readAtEpochMillis
    """)
    protected abstract suspend fun recordRead(workKey: String, readAt: Long, kindCutoff: String, workCutoff: String)

    @Query("SELECT * FROM media_library_state WHERE key = :key")
    protected abstract suspend fun stateEntry(key: String): MediaLibraryStateEntity?

    protected suspend fun stateValue(key: String): Long? = stateEntry(key)?.value

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun saveState(state: MediaLibraryStateEntity)

    @Query("DELETE FROM media_library_history WHERE workKey = :workKey")
    protected abstract suspend fun deleteHistory(workKey: String)

    @Query("DELETE FROM media_library_history")
    protected abstract suspend fun deleteAllHistory()

    @Query("DELETE FROM media_library_history WHERE workKey IN (SELECT workKey FROM media_library_works WHERE kind = :kind)")
    protected abstract suspend fun deleteHistoryForKind(kind: String)

    @Query("DELETE FROM media_library_state WHERE key LIKE 'history:%' AND value <= :globalCutoff")
    protected abstract suspend fun removeCoveredHistoryCutoffs(globalCutoff: Long)

    @Query("SELECT * FROM media_library_favorites WHERE workKey = :workKey")
    protected abstract suspend fun favoriteRecord(workKey: String): MediaLibraryFavoriteEntity?

    @Insert
    protected abstract suspend fun insertFavorite(favorite: MediaLibraryFavoriteEntity)

    @Query("DELETE FROM media_library_favorites WHERE workKey = :workKey")
    protected abstract suspend fun deleteFavorite(workKey: String)

    @Query("DELETE FROM media_library_chapters WHERE workKey = :workKey")
    protected abstract suspend fun deleteChapters(workKey: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertBookmark(bookmark: MediaLibraryBookmarkEntity)

    @Query("DELETE FROM media_library_bookmarks WHERE workKey = :workKey AND chapterId = :chapterId")
    protected abstract suspend fun deleteBookmark(workKey: String, chapterId: String)

    @Query("""
        DELETE FROM media_library_works WHERE workKey = :workKey
        AND NOT EXISTS(SELECT 1 FROM media_library_favorites WHERE workKey = :workKey)
        AND NOT EXISTS(SELECT 1 FROM media_library_positions WHERE workKey = :workKey)
        AND NOT EXISTS(SELECT 1 FROM media_library_bookmarks WHERE workKey = :workKey)
    """)
    protected abstract suspend fun deleteUnneededSnapshot(workKey: String)

    @Query("UPDATE media_library_favorites SET hasBaseline = 1 WHERE workKey = :workKey")
    protected abstract suspend fun finishBaseline(workKey: String)

    // Bind one bounded JSON batch rather than a query with thousands of parameters or Web worker calls.
    @Query("""
        INSERT INTO media_library_chapters(workKey, chapterId, title, discoveredAtEpochMillis)
        SELECT :workKey, json_extract(entry.value, '$[0]'), json_extract(entry.value, '$[1]'), :discoveredAt
        FROM json_each(:chaptersJson) AS entry WHERE 1
        ON CONFLICT(workKey, chapterId) DO NOTHING
    """)
    protected abstract suspend fun insertChapters(workKey: String, chaptersJson: String, discoveredAt: Long?)

    @Query("SELECT changes()")
    protected abstract suspend fun insertedChapters(): Int

    @Query("SELECT updatedAtEpochMillis FROM media_library_positions WHERE workKey = :workKey")
    protected abstract suspend fun positionTimestamp(workKey: String): Long?

    override fun snapshot(key: MediaLibraryWorkKey) = workFlow(key.storageKey())
        .map { it?.snapshot() }.distinctUntilChanged()

    override fun position(key: MediaLibraryWorkKey) = positionFlow(key.storageKey())
        .map { it?.position() }.distinctUntilChanged()

    override fun favorite(key: MediaLibraryWorkKey) = favoriteFlow(key.storageKey())
        .map { it?.favorite() }.distinctUntilChanged()

    override fun bookmark(key: MediaLibraryWorkKey, chapterId: String): Flow<MediaLibraryBookmark?> {
        if (!isLibraryBookmarkTarget(key, chapterId)) return flowOf(null)
        return bookmarkFlow(key.storageKey(), chapterId).map { it?.bookmark() }.distinctUntilChanged()
    }

    override fun bookmarks(kind: MediaKind, limit: Int, offset: Int): Flow<List<MediaLibraryBookmark>> {
        checkLibraryPage(limit, offset)
        return bookmarksRows(kind, limit, offset)
    }

    override fun bookmarksWindow(kind: MediaKind, limit: Int): Flow<List<MediaLibraryBookmark>> {
        require(limit > 0)
        return bookmarksRows(kind, limit, 0)
    }

    override fun bookmarksWindowMatching(kind: MediaKind, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryBookmark>> {
        require(limit > 0)
        if (!kind.supportsLibraryBookmarks()) return flowOf(LibraryMatchWindow(emptyList(), 0))
        val needle = query.trim()
        return bookmarkPage(kind.name, Int.MAX_VALUE, 0).map { rows ->
            val matched = rows.map { it.bookmark() }.filter { libraryBookmarkMatchesFilter(it, needle) }
            LibraryMatchWindow(matched.take(limit), matched.size)
        }.distinctUntilChanged()
    }

    private fun bookmarksRows(kind: MediaKind, limit: Int, offset: Int): Flow<List<MediaLibraryBookmark>> {
        if (!kind.supportsLibraryBookmarks()) return flowOf(emptyList())
        return bookmarkPage(kind.name, limit, offset).map { rows -> rows.map { it.bookmark() } }.distinctUntilChanged()
    }

    override fun chapterReads(key: MediaLibraryWorkKey): Flow<Set<String>> =
        chapterReadsFlow(key.storageKey()).map { it.toSet() }.distinctUntilChanged()

    override fun chapterRead(key: MediaLibraryWorkKey, chapterId: String): Flow<Boolean> {
        if (!isLibraryChapterReadTarget(key, chapterId)) return flowOf(false)
        return chapterReadCountFlow(key.storageKey(), chapterId).map { it > 0 }.distinctUntilChanged()
    }

    @Transaction
    override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
        require(isLibraryChapterReadTarget(key, chapterId)) { "Invalid chapter read target." }
        val workKey = key.storageKey()
        if (read) insertChapterRead(MediaLibraryChapterReadEntity(workKey, chapterId))
        else deleteChapterRead(workKey, chapterId)
    }

    override suspend fun clearChapterReads(key: MediaLibraryWorkKey) {
        deleteChapterReads(key.storageKey())
    }

    override fun favorites(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        checkLibraryPage(limit, offset)
        return favoritesRows(kind, limit, offset)
    }

    override fun favoritesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryFavorite>> {
        require(limit > 0)
        return favoritesRows(kind, limit, 0)
    }

    override fun favoritesInCategory(kind: MediaKind?, categoryId: Long?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        checkLibraryPage(limit, offset)
        return favoritesRowsInCategory(kind, categoryId, limit, offset)
    }

    override fun favoritesWindowInCategory(kind: MediaKind?, categoryId: Long?, limit: Int): Flow<List<MediaLibraryFavorite>> {
        require(limit > 0)
        return favoritesRowsInCategory(kind, categoryId, limit, 0)
    }

    override fun favoritesWindowMatching(
        kind: MediaKind?,
        categoryId: Long?,
        query: String,
        limit: Int,
    ): Flow<LibraryMatchWindow<MediaLibraryFavorite>> {
        require(limit > 0)
        val needle = query.trim()
        return favoritePageInCategory(kind?.name, categoryId, Int.MAX_VALUE, 0).map { rows ->
            val matched = rows.map { it.favorite() }.filter { libraryWorkMatchesFilter(it.work, needle) }
            LibraryMatchWindow(matched.take(limit), matched.size)
        }.distinctUntilChanged()
    }

    private fun favoritesRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        return favoritePage(kind?.name, limit, offset).map { rows -> rows.map { it.favorite() } }.distinctUntilChanged()
    }

    private fun favoritesRowsInCategory(kind: MediaKind?, categoryId: Long?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        return favoritePageInCategory(kind?.name, categoryId, limit, offset).map { rows -> rows.map { it.favorite() } }.distinctUntilChanged()
    }

    override suspend fun favoritesForRefresh() = refreshFavorites().map { it.favorite() }

    override fun history(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryHistoryEntry>> {
        checkLibraryPage(limit, offset)
        return historyRows(kind, limit, offset)
    }

    override fun historyWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryHistoryEntry>> {
        require(limit > 0)
        return historyRows(kind, limit, 0)
    }

    override fun historyWindowMatching(kind: MediaKind?, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryHistoryEntry>> {
        require(limit > 0)
        val needle = query.trim()
        return historyPage(kind?.name, Int.MAX_VALUE, 0).map { rows ->
            val matched = rows.map { it.entry() }.filter { libraryWorkMatchesFilter(it.work, needle) }
            LibraryMatchWindow(matched.take(limit), matched.size)
        }.distinctUntilChanged()
    }

    private fun historyRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryHistoryEntry>> {
        return historyPage(kind?.name, limit, offset).map { rows -> rows.map { it.entry() } }.distinctUntilChanged()
    }

    override fun updates(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryUpdate>> {
        checkLibraryPage(limit, offset)
        return updatesRows(kind, limit, offset)
    }

    override fun updatesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryUpdate>> {
        require(limit > 0)
        return updatesRows(kind, limit, 0)
    }

    override fun updatesWindowMatching(kind: MediaKind?, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryUpdate>> {
        require(limit > 0)
        val needle = query.trim()
        return updatePage(kind?.name, Int.MAX_VALUE, 0).map { rows ->
            val matched = rows.map { it.update() }.filter { libraryUpdateMatchesFilter(it, needle) }
            LibraryMatchWindow(matched.take(limit), matched.size)
        }.distinctUntilChanged()
    }

    private fun updatesRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryUpdate>> {
        return updatePage(kind?.name, limit, offset).map { rows -> rows.map { it.update() } }.distinctUntilChanged()
    }

    @Transaction
    override suspend fun setFavorite(work: MediaLibraryWorkSnapshot, favorite: Boolean) {
        val key = work.key.storageKey()
        if (!favorite) {
            eraseFavorite(key)
            return
        }
        val now = libraryNow(Clock.System)
        saveWork(key, work.freeze(), now)
        if (favoriteRecord(key) == null) {
            val previous = stateValue(FAVORITE_GENERATION) ?: 0L
            check(previous < MEDIA_LIBRARY_MAX_SAFE_INTEGER) { "Favorite generation exhausted." }
            val generation = previous + 1L
            saveState(MediaLibraryStateEntity(FAVORITE_GENERATION, generation))
            insertFavorite(MediaLibraryFavoriteEntity(key, now, generation, hasBaseline = false))
        }
    }

    @Transaction
    override suspend fun removeFavorite(key: MediaLibraryWorkKey) = eraseFavorite(key.storageKey())

    private suspend fun eraseFavorite(key: String) {
        deleteFavoriteCategoriesForWork(key)
        deleteFavorite(key)
        deleteChapters(key)
        deleteUnneededSnapshot(key)
        pruneCovers()
    }

    @Transaction
    override suspend fun setBookmark(work: MediaLibraryWorkSnapshot, chapter: MediaLibraryChapter, bookmarked: Boolean) {
        require(isLibraryBookmarkTarget(work.key, chapter.id)) { "Invalid chapter bookmark target." }
        val key = work.key.storageKey()
        if (!bookmarked) {
            eraseBookmark(key, chapter.id)
            return
        }
        val now = libraryNow(Clock.System)
        saveWork(key, work.freeze(), BOOKMARK_ONLY_SNAPSHOT_AT)
        insertBookmark(MediaLibraryBookmarkEntity(key, chapter.id, chapter.title, now))
    }

    @Transaction
    override suspend fun removeBookmark(key: MediaLibraryWorkKey, chapterId: String) {
        require(isLibraryBookmarkTarget(key, chapterId)) { "Invalid chapter bookmark target." }
        eraseBookmark(key.storageKey(), chapterId)
    }

    private suspend fun eraseBookmark(key: String, chapterId: String) {
        deleteBookmark(key, chapterId)
        deleteUnneededSnapshot(key)
        pruneCovers()
    }

    @Transaction
    override suspend fun savePosition(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
        checkLibraryReading(work.key, position, readAtEpochMillis)
        val key = work.key.storageKey()
        saveWork(key, work.freeze(), position.updatedAtEpochMillis)
        savePosition(key, position)
        if (readAtEpochMillis != null) recordRead(key, readAtEpochMillis,
            libraryKindHistoryCutoff(work.key.mediaId.kind), libraryHistoryCutoff(key))
    }

    @Transaction
    override suspend fun removeHistory(key: MediaLibraryWorkKey) {
        val workKey = key.storageKey()
        saveCutoff(libraryHistoryCutoff(workKey))
        deleteHistory(workKey)
        pruneCovers()
    }

    @Transaction
    override suspend fun clearHistory(kind: MediaKind?) {
        if (kind == null) {
            val cutoff = saveCutoff(GLOBAL_HISTORY)
            deleteAllHistory()
            removeCoveredHistoryCutoffs(cutoff)
        } else {
            saveCutoff(libraryKindHistoryCutoff(kind))
            deleteHistoryForKind(kind.name)
        }
        pruneCovers()
    }

    @Transaction
    override suspend fun applyChapterList(key: MediaLibraryWorkKey, generation: Long, chapters: List<MediaLibraryChapter>): Int? {
        val workKey = key.storageKey()
        val favorite = favoriteRecord(workKey)?.takeIf { it.generation == generation } ?: return null
        val complete = checkedLibraryChapters(chapters)
        val discoveredAt = if (favorite.hasBaseline) libraryNow(Clock.System) else null
        var count = 0
        for (batch in complete.chunked(256)) {
            currentCoroutineContext().ensureActive()
            val rows = batch.map { listOf(it.id, it.title.takeIf { discoveredAt != null }) }
            insertChapters(workKey, Json.encodeToString(rows), discoveredAt)
            if (discoveredAt != null) count += insertedChapters()
        }
        if (!favorite.hasBaseline) finishBaseline(workKey)
        currentCoroutineContext().ensureActive()
        return count
    }

    @Transaction
    override suspend fun importLegacyPositions(positions: List<ReaderReadingProgress>, confirmedPublisher: (ReaderReadingProgress) -> String?): Int {
        var count = 0
        for (legacy in libraryLegacyPositions(positions, confirmedPublisher)) {
            val key = legacy.workKey.storageKey()
            if (stateValue(legacy.completionKey) != null) continue
            if (positionTimestamp(key) == null) {
                savePosition(key, legacy.position)
                count++
            }
            saveState(MediaLibraryStateEntity(legacy.completionKey, 1L))
        }
        currentCoroutineContext().ensureActive()
        return count
    }

    override fun categories(): Flow<List<MediaLibraryCategory>> =
        categoriesFlow().map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

    override fun favoriteCategoryIds(key: MediaLibraryWorkKey): Flow<Set<Long>> =
        favoriteCategoryIdsFlow(key.storageKey()).map { it.toSet() }.distinctUntilChanged()

    @Transaction
    override suspend fun createCategory(name: String): MediaLibraryCategory {
        val trimmed = name.trim()
        require(mediaLibraryCategoryName(trimmed)) { "Invalid category name." }
        require(categoryByNameIgnoreCase(trimmed) == null) { "Category already exists." }
        val now = libraryNow(Clock.System)
        val sortOrder = (maxCategorySortOrder() ?: -1) + 1
        val id = insertCategory(MediaLibraryCategoryEntity(name = trimmed, sortOrder = sortOrder, createdAtEpochMillis = now))
        return MediaLibraryCategory(id, trimmed, sortOrder, now)
    }

    @Transaction
    override suspend fun renameCategory(id: Long, name: String) {
        val trimmed = name.trim()
        require(mediaLibraryCategoryName(trimmed)) { "Invalid category name." }
        require(categoryById(id) != null) { "Category does not exist." }
        val conflict = categoryByNameIgnoreCase(trimmed)
        require(conflict == null || conflict.id == id) { "Category already exists." }
        updateCategoryName(id, trimmed)
    }

    @Transaction
    override suspend fun deleteCategory(id: Long) {
        deleteFavoriteCategoriesByCategory(id)
        deleteCategoryRow(id)
    }

    @Transaction
    override suspend fun setFavoriteCategories(key: MediaLibraryWorkKey, categoryIds: Set<Long>) {
        val workKey = key.storageKey()
        if (favoriteRecord(workKey) == null) return
        val validIds = allCategories().mapTo(mutableSetOf()) { it.id }
        val filtered = categoryIds.filterTo(mutableListOf()) { it in validIds }
        deleteFavoriteCategoriesForWork(workKey)
        if (filtered.isNotEmpty()) {
            insertFavoriteCategories(filtered.map { MediaLibraryFavoriteCategoryEntity(workKey, it) })
        }
    }

    override fun readingStats(limitDays: Int): Flow<List<DailyReadingStat>> {
        require(limitDays in 1..3650) { "Invalid reading stats day window." }
        return readingStatsFlow(limitDays * MediaKind.entries.size)
            .map { rows -> rows.map { it.toModel() } }
            .distinctUntilChanged()
    }

    private val statsOperations = Mutex()
    private val statsReset = MutableStateFlow(ReadingStatsReset.Initial)
    override val readingStatsReset: ReadingStatsReset get() = statsReset.value

    override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long) =
        recordActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, null)

    override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) =
        recordActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)

    private suspend fun recordActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long?) = statsOperations.withLock {
        if (resetGeneration != null && resetGeneration != statsReset.value.generation) return@withLock
        require(
            mediaLibraryDayKey(day) &&
                durationDeltaMillis in 0..MEDIA_LIBRARY_MAX_SAFE_INTEGER &&
                chaptersDelta >= 0 &&
                sessionsDelta >= 0 &&
                mediaLibraryEpochMillis(updatedAtEpochMillis),
        ) { "Invalid reading activity increment." }
        if (durationDeltaMillis == 0L && chaptersDelta == 0 && sessionsDelta == 0) return@withLock
        upsertReadingStatDelta(day, kind.name, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis)
    }

    override suspend fun clearReadingStats() = statsOperations.withLock {
        val nextReset = ReadingStatsReset(statsReset.value.generation + 1L, libraryNow(Clock.System))
        // Generated write queries already commit in transactions. Keep the lock outside them,
        // and finish deletion plus reset publication together once the clear has started.
        withContext(NonCancellable) {
            deleteAllReadingStats()
            statsReset.value = nextReset
        }
    }

    @Transaction
    override suspend fun exportLibraryData(): MediaLibraryExportData {
        val works = allWorks().map { it.snapshot() }
        val favorites = refreshFavorites().map { it.favorite() }
        val categories = allCategories().map { it.toModel() }
        val favCategories = allFavoriteCategories()
            .groupBy { libraryWorkKey(it.workKey) }
            .mapValues { (_, list) -> list.mapTo(mutableSetOf()) { it.categoryId } }
        val positions = allPositions().associate { libraryWorkKey(it.workKey) to it.position() }
        val history = allHistoryRows().map { it.entry() }
        val bookmarks = allBookmarkRows().map { it.bookmark() }
        val chapterReads = allChapterReads()
            .groupBy({ libraryWorkKey(it.workKey) }, { it.chapterId })
            .mapValues { (_, ids) -> ids.toSet() }
        val stats = allReadingStats().map { it.toModel() }
        return MediaLibraryExportData(
            works = works,
            favorites = favorites,
            categories = categories,
            favoriteCategories = favCategories,
            positions = positions,
            history = history,
            bookmarks = bookmarks,
            chapterReads = chapterReads,
            readingStats = stats,
        )
    }

    @Transaction
    override suspend fun importLibraryData(data: MediaLibraryExportData, mode: BackupRestoreMode): MediaLibraryImportResult {
        if (mode == BackupRestoreMode.REPLACE) {
            deleteAllFavoriteCategories()
            deleteAllCategories()
            deleteAllFavorites()
            deleteAllChapters()
            deleteAllBookmarks()
            deleteAllChapterReads()
            deleteAllHistory()
            deleteAllPositions()
            deleteAllReadingStats()
            deleteAllWorks()
            pruneCovers()
            clearHistoryCutoffs()
        }

        val now = libraryNow(Clock.System)
        var worksCount = 0
        for (work in data.works) {
            saveWork(work.key.storageKey(), work.freeze(), now)
            worksCount++
        }

        val categoryIdMap = mutableMapOf<Long, Long>()
        var categoriesCount = 0
        for (category in data.categories.sortedBy { it.sortOrder }) {
            val trimmed = category.name.trim()
            if (!mediaLibraryCategoryName(trimmed)) continue
            val existing = categoryByNameIgnoreCase(trimmed)
            val resolvedId = if (existing != null) {
                existing.id
            } else {
                val sortOrder = (maxCategorySortOrder() ?: -1) + 1
                categoriesCount++
                insertCategory(MediaLibraryCategoryEntity(name = trimmed, sortOrder = sortOrder, createdAtEpochMillis = category.createdAtEpochMillis))
            }
            categoryIdMap[category.id] = resolvedId
        }

        var favoritesCount = 0
        var nextGeneration = stateValue(FAVORITE_GENERATION) ?: 0L
        for (fav in data.favorites) {
            val key = fav.work.key.storageKey()
            saveWork(key, fav.work.freeze(), fav.addedAtEpochMillis)
            if (favoriteRecord(key) == null) {
                check(nextGeneration < MEDIA_LIBRARY_MAX_SAFE_INTEGER) { "Favorite generation exhausted." }
                nextGeneration += 1L
                saveState(MediaLibraryStateEntity(FAVORITE_GENERATION, nextGeneration))
                insertFavorite(MediaLibraryFavoriteEntity(key, fav.addedAtEpochMillis, nextGeneration, hasBaseline = false))
                favoritesCount++
            }
        }

        for ((workKey, oldIds) in data.favoriteCategories) {
            val key = workKey.storageKey()
            if (favoriteRecord(key) == null) continue
            val mapped = oldIds.mapNotNull { categoryIdMap[it] }.distinct()
            if (mapped.isNotEmpty()) {
                insertFavoriteCategories(mapped.map { MediaLibraryFavoriteCategoryEntity(key, it) })
            }
        }

        var positionsCount = 0
        for ((workKey, position) in data.positions) {
            checkLibraryPosition(workKey.mediaId.kind, position)
            savePosition(workKey.storageKey(), position)
            positionsCount++
        }

        var historyCount = 0
        for (entry in data.history) {
            val key = entry.work.key.storageKey()
            checkLibraryReading(entry.work.key, entry.position, entry.readAtEpochMillis)
            saveWork(key, entry.work.freeze(), maxOf(entry.readAtEpochMillis, entry.position.updatedAtEpochMillis))
            savePosition(key, entry.position)
            upsertHistoryDirect(key, entry.readAtEpochMillis)
            historyCount++
        }

        var bookmarksCount = 0
        for (bookmark in data.bookmarks) {
            if (!isLibraryBookmarkTarget(bookmark.work.key, bookmark.chapter.id)) continue
            val key = bookmark.work.key.storageKey()
            saveWork(key, bookmark.work.freeze(), BOOKMARK_ONLY_SNAPSHOT_AT)
            insertBookmark(MediaLibraryBookmarkEntity(key, bookmark.chapter.id, bookmark.chapter.title, bookmark.addedAtEpochMillis))
            bookmarksCount++
        }

        var chapterReadsCount = 0
        for ((workKey, chapterIds) in data.chapterReads) {
            val key = workKey.storageKey()
            for (chapterId in chapterIds) {
                if (!isLibraryChapterReadTarget(workKey, chapterId)) continue
                insertChapterRead(MediaLibraryChapterReadEntity(key, chapterId))
                chapterReadsCount++
            }
        }

        var statsCount = 0
        for (stat in data.readingStats) {
            mergeReadingStat(
                day = stat.day,
                kind = stat.kind.name,
                durationMillis = stat.durationMillis,
                chaptersCompleted = stat.chaptersCompleted,
                sessionsCount = stat.sessionsCount,
                updatedAt = stat.updatedAtEpochMillis,
            )
            statsCount++
        }

        currentCoroutineContext().ensureActive()
        return MediaLibraryImportResult(
            worksImported = worksCount,
            favoritesImported = favoritesCount,
            categoriesImported = categoriesCount,
            positionsImported = positionsCount,
            historyImported = historyCount,
            bookmarksImported = bookmarksCount,
            chapterReadsImported = chapterReadsCount,
            statsImported = statsCount,
        )
    }

    private suspend fun saveWork(key: String, work: MediaLibraryWorkSnapshot, timestamp: Long) =
        upsertWork(key, work.key.mediaId.kind.name, work.title, Json.encodeToString(work.authors), work.reopenReference?.value, timestamp, work.pluginName)

    private suspend fun savePosition(key: String, position: MediaLibraryPosition) = upsertPosition(
        key, position.chapterId, position.textCharacter, position.imageIndex, position.offset,
        position.updatedAtEpochMillis, position.videoPositionMs, position.videoDurationMs, position.videoCompleted,
    )

    private suspend fun saveCutoff(key: String): Long {
        val now = libraryNow(Clock.System)
        val cutoff = maxOf(stateValue(key) ?: -1L, now)
        saveState(MediaLibraryStateEntity(key, cutoff))
        return cutoff
    }
}
