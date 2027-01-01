package crow.evilo.feature.library

import crow.evilo.feature.reader.ReaderReadingProgress
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.model.isMediaMetadataText
import crow.evilo.network.ktor.NetworkPolicyException
import crow.evilo.network.ktor.PluginUrlPolicy
import kotlin.jvm.JvmInline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** [publisherId] is the lowercase SHA-256 fingerprint of the verified publisher key. */
data class MediaLibraryWorkKey(val sourceId: String, val mediaId: MediaId, val publisherId: String) {
    init {
        require(isValid(sourceId, mediaId, publisherId)) { "Invalid library work identity." }
    }

    internal companion object {
        private val catalogId = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")
        private val publisherFingerprint = Regex("[0-9a-f]{64}")

        fun isValid(sourceId: String, mediaId: MediaId, publisherId: String): Boolean =
            sourceId.length <= 128 && catalogId.matches(sourceId) &&
                mediaId.pluginId.length <= 128 && catalogId.matches(mediaId.pluginId) &&
                mediaLibraryOpaqueId(mediaId.value) && publisherFingerprint.matches(publisherId)
    }
}

/**
 * A provider-confirmed public work URL, not an HTTP request or an authorization grant. [parse]
 * checks syntax only; the caller must confirm the route is public and use the original installation
 * and its current URL policy when reopening. Credentials embedded in an ordinary path cannot be
 * identified from syntax alone.
 */
@JvmInline
value class MediaLibraryReopenReference private constructor(val value: String) {
    override fun toString(): String = "MediaLibraryReopenReference"

    companion object {
        private val encodedDelimiter = Regex("%(23|25|2[fF]|3[bBfF]|5[cC])")

        fun parse(value: String): MediaLibraryReopenReference? {
            if (value.length > 2048 || !mediaLibraryWellFormedText(value) ||
                value.any { it == '?' || it == '#' || it == ';' || it.isWhitespace() }) return null
            val authority = value.substringAfter("://", "").substringBefore('/')
            if (authority.isEmpty() || '@' in authority || '%' in authority || encodedDelimiter.containsMatchIn(value)) return null
            return try {
                PluginUrlPolicy.check(value, allowHttp = true)
                MediaLibraryReopenReference(value)
            } catch (_: NetworkPolicyException) {
                null
            }
        }
    }
}

/** Portable display metadata only. Artwork is stored separately and excluded from backups. */
data class MediaLibraryWorkSnapshot(
    val key: MediaLibraryWorkKey,
    val title: String,
    val authors: List<String> = emptyList(),
    val reopenReference: MediaLibraryReopenReference? = null,
    val pluginName: String? = null,
) {
    init {
        require(isMediaMetadataText(title) && (pluginName == null || isMediaMetadataText(pluginName)) &&
            authors.size <= 16 && authors.all { isMediaMetadataText(it) }) {
            "Invalid library display snapshot."
        }
    }
}

/** Source coordinates: a UTF-16 text offset, a source image-list index and continuous scroll offset, or video playback milliseconds. */
data class MediaLibraryPosition(
    val chapterId: String,
    val textCharacter: Int = 0,
    val imageIndex: Int? = null,
    val offset: Int = 0,
    val updatedAtEpochMillis: Long,
    val videoPositionMs: Long? = null,
    val videoDurationMs: Long? = null,
    val videoCompleted: Boolean = false,
) {
    init {
        val validCoordinates = if (videoPositionMs == null) {
            textCharacter >= 0 && (imageIndex == null || imageIndex >= 0) && offset in 0..1_000_000 &&
                videoDurationMs == null && !videoCompleted
        } else {
            textCharacter == 0 && imageIndex == null && offset == 0 && mediaLibraryEpochMillis(videoPositionMs) &&
                (videoDurationMs == null || (videoDurationMs in 1..MEDIA_LIBRARY_MAX_SAFE_INTEGER && videoPositionMs <= videoDurationMs))
        }
        require(mediaLibraryOpaqueId(chapterId) && validCoordinates && mediaLibraryEpochMillis(updatedAtEpochMillis)) {
            "Invalid library reading position."
        }
    }
}

/** [generation] changes after a removal and re-add, including at the same clock instant. */
data class MediaLibraryFavorite(val work: MediaLibraryWorkSnapshot, val addedAtEpochMillis: Long, val generation: Long)

data class MediaLibraryHistoryEntry(val work: MediaLibraryWorkSnapshot, val readAtEpochMillis: Long, val position: MediaLibraryPosition)

data class MediaLibraryChapter(val id: String, val title: String = "") {
    init {
        require(mediaLibraryOpaqueId(id) && (title.isEmpty() || isMediaMetadataText(title))) { "Invalid library chapter." }
    }
}

data class MediaLibraryUpdate(val work: MediaLibraryWorkSnapshot, val chapter: MediaLibraryChapter, val discoveredAtEpochMillis: Long)

data class MediaLibraryBookmark(val work: MediaLibraryWorkSnapshot, val chapter: MediaLibraryChapter, val addedAtEpochMillis: Long)

/** User-defined bookshelf category. Names are trimmed, non-blank, and unique (case-insensitively). */
data class MediaLibraryCategory(
    val id: Long,
    val name: String,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long = 0L,
) {
    init {
        require(mediaLibraryCategoryName(name) && sortOrder >= 0 && mediaLibraryEpochMillis(createdAtEpochMillis)) {
            "Invalid bookshelf category."
        }
    }
}

/** Daily reading or watching activity aggregated by local calendar day (YYYY-MM-DD) and MediaKind. */
data class DailyReadingStat(
    val day: String,
    val kind: MediaKind,
    val durationMillis: Long,
    val chaptersCompleted: Int,
    val sessionsCount: Int,
    val updatedAtEpochMillis: Long,
) {
    init {
        require(
            mediaLibraryDayKey(day) &&
                durationMillis in 0..MEDIA_LIBRARY_MAX_SAFE_INTEGER &&
                chaptersCompleted >= 0 &&
                sessionsCount >= 0 &&
                mediaLibraryEpochMillis(updatedAtEpochMillis),
        ) { "Invalid reading statistics record." }
    }
}

enum class BackupRestoreMode { MERGE, REPLACE }

data class MediaLibraryExportData(
    val works: List<MediaLibraryWorkSnapshot> = emptyList(),
    val favorites: List<MediaLibraryFavorite> = emptyList(),
    val categories: List<MediaLibraryCategory> = emptyList(),
    val favoriteCategories: Map<MediaLibraryWorkKey, Set<Long>> = emptyMap(),
    val positions: Map<MediaLibraryWorkKey, MediaLibraryPosition> = emptyMap(),
    val history: List<MediaLibraryHistoryEntry> = emptyList(),
    val bookmarks: List<MediaLibraryBookmark> = emptyList(),
    val chapterReads: Map<MediaLibraryWorkKey, Set<String>> = emptyMap(),
    val readingStats: List<DailyReadingStat> = emptyList(),
)

data class MediaLibraryImportResult(
    val worksImported: Int = 0,
    val favoritesImported: Int = 0,
    val categoriesImported: Int = 0,
    val positionsImported: Int = 0,
    val historyImported: Int = 0,
    val bookmarksImported: Int = 0,
    val chapterReadsImported: Int = 0,
    val statsImported: Int = 0,
)

/** One filtered prefix and the optional exact matching total across the whole store. */
data class LibraryMatchWindow<T>(val rows: List<T>, val total: Int? = null) {
    init {
        require(total == null || (total >= rows.size && total >= 0)) { "Invalid library match window." }
    }
}

const val MAX_LIBRARY_COVER_BYTES = 2 * 1024 * 1024
internal const val LIBRARY_COVER_BUDGET = 64 * 1024 * 1024
internal const val LIBRARY_COVER_COUNT = 512

/** Writes return after commit. Flows observe committed state only; they do not start provider requests. */
interface MediaLibraryStore {
    fun snapshot(key: MediaLibraryWorkKey): Flow<MediaLibraryWorkSnapshot?>

    /** Local lookup only. Neither the library index nor its backup loads binary artwork. */
    suspend fun workCover(key: MediaLibraryWorkKey): ByteArray? = null

    /** Ignore a late cover if its history, favorite and bookmarks were all removed. */
    suspend fun saveWorkCover(key: MediaLibraryWorkKey, bytes: ByteArray) = Unit
    fun position(key: MediaLibraryWorkKey): Flow<MediaLibraryPosition?>
    fun favorite(key: MediaLibraryWorkKey): Flow<MediaLibraryFavorite?>

    /** Pages use limits of 1–500 and a zero-based row offset. */
    fun favorites(kind: MediaKind? = null, limit: Int = 100, offset: Int = 0): Flow<List<MediaLibraryFavorite>>
    fun history(kind: MediaKind? = null, limit: Int = 100, offset: Int = 0): Flow<List<MediaLibraryHistoryEntry>>
    fun updates(kind: MediaKind? = null, limit: Int = 100, offset: Int = 0): Flow<List<MediaLibraryUpdate>>

    /** Observe one consistent prefix for an expanding UI list, including its lookahead row. */
    fun bookmarksWindow(kind: MediaKind, limit: Int): Flow<List<MediaLibraryBookmark>>
    fun favoritesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryFavorite>>
    fun historyWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryHistoryEntry>>
    fun updatesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryUpdate>>

    /** Search the complete persisted set, returning one prefix plus the exact matching total. */
    fun favoritesWindowMatching(
        kind: MediaKind?,
        categoryId: Long?,
        query: String,
        limit: Int,
    ): Flow<LibraryMatchWindow<MediaLibraryFavorite>> {
        require(limit > 0)
        val needle = query.trim()
        return favoritesWindowInCategory(kind, categoryId, limit).map { rows ->
            val matched = rows.filter { libraryWorkMatchesFilter(it.work, needle) }
            LibraryMatchWindow(matched, matched.size)
        }
    }

    fun bookmarksWindowMatching(kind: MediaKind, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryBookmark>> {
        require(limit > 0)
        val needle = query.trim()
        return bookmarksWindow(kind, limit).map { rows ->
            val matched = rows.filter { libraryBookmarkMatchesFilter(it, needle) }
            LibraryMatchWindow(matched, matched.size)
        }
    }

    fun historyWindowMatching(kind: MediaKind?, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryHistoryEntry>> {
        require(limit > 0)
        val needle = query.trim()
        return historyWindow(kind, limit).map { rows ->
            val matched = rows.filter { libraryWorkMatchesFilter(it.work, needle) }
            LibraryMatchWindow(matched, matched.size)
        }
    }

    fun updatesWindowMatching(kind: MediaKind?, query: String, limit: Int): Flow<LibraryMatchWindow<MediaLibraryUpdate>> {
        require(limit > 0)
        val needle = query.trim()
        return updatesWindow(kind, limit).map { rows ->
            val matched = rows.filter { libraryUpdateMatchesFilter(it, needle) }
            LibraryMatchWindow(matched, matched.size)
        }
    }

    /** Capture the current favorite generations once at the start of a manual check. */
    suspend fun favoritesForRefresh(): List<MediaLibraryFavorite>

    /** Repeatedly favoriting the same work leaves its generation and discovery history intact. */
    suspend fun setFavorite(work: MediaLibraryWorkSnapshot, favorite: Boolean)
    suspend fun removeFavorite(key: MediaLibraryWorkKey)

    /** Manga and novel bookmarks, newest first (ties by work key, then chapter ID). Other kinds return an empty page. */
    fun bookmarks(kind: MediaKind, limit: Int = 100, offset: Int = 0): Flow<List<MediaLibraryBookmark>>

    /** Returns null for an unsupported kind or an invalid chapter ID. */
    fun bookmark(key: MediaLibraryWorkKey, chapterId: String): Flow<MediaLibraryBookmark?>

    /**
     * Use a verified work snapshot and a stable chapter ID from that work, with display text only.
     * Adding a bookmark does not favorite the work or change its existing snapshot. Repeated adds
     * keep the original chapter title and added time. Only manga and novels support bookmarks.
     */
    suspend fun setBookmark(work: MediaLibraryWorkSnapshot, chapter: MediaLibraryChapter, bookmarked: Boolean)
    suspend fun removeBookmark(key: MediaLibraryWorkKey, chapterId: String)

    /** Explicitly read chapter IDs for one work. Absence means the chapter is unread. */
    fun chapterReads(key: MediaLibraryWorkKey): Flow<Set<String>> = flowOf(emptySet())

    /** Observe whether one chapter of a work is explicitly marked read. */
    fun chapterRead(key: MediaLibraryWorkKey, chapterId: String): Flow<Boolean> = flowOf(false)

    /**
     * Idempotently marks one chapter read or unread. Setting unread removes the record.
     * Invalid chapter IDs are rejected.
     */
    suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) = Unit

    /** Remove every read-state record for one work. Other works are unaffected. */
    suspend fun clearChapterReads(key: MediaLibraryWorkKey) = Unit

    /**
     * [readAtEpochMillis] is captured with Clock.System when actual reading occurs, before queuing.
     * Pass null for position-only writes. A history cutoff rejects events at or before deletion
     * without discarding their position. An older write cannot replace a newer position.
     */
    suspend fun savePosition(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long? = position.updatedAtEpochMillis)

    suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long? = position.updatedAtEpochMillis) =
        savePosition(work, position, readAtEpochMillis)

    suspend fun removeHistory(key: MediaLibraryWorkKey)

    /**
     * Clear history for [kind], or all kinds if null. Queued read events at or before the clear
     * cutoff cannot restore that history. Positions and bookmarks are retained.
     */
    suspend fun clearHistory(kind: MediaKind? = null)

    /**
     * Call only for a successful, complete chapter/episode list after checking installation and access.
     * An empty complete list can establish the baseline. Returns null for a stale favorite generation,
     * otherwise the number of newly discovered IDs (zero when establishing the first baseline).
     */
    suspend fun applyChapterList(key: MediaLibraryWorkKey, generation: Long, chapters: List<MediaLibraryChapter>): Int?

    /**
     * Imports recoverable positions only; neither reads as history nor creates a display snapshot.
     * [confirmedPublisher] must use evidence about the legacy record, not the current installation's
     * plugin ID. Unconfirmed records remain retryable. DataStore is never modified. Returns the
     * number of inserted positions; a confirmed record with an existing position is marked handled.
     */
    suspend fun importLegacyPositions(
        positions: List<ReaderReadingProgress>,
        confirmedPublisher: (ReaderReadingProgress) -> String? = { null },
    ): Int

    /** Observe favorites filtered by an optional custom category (null returns all favorites). */
    fun favoritesInCategory(kind: MediaKind? = null, categoryId: Long?, limit: Int = 100, offset: Int = 0): Flow<List<MediaLibraryFavorite>> =
        favorites(kind, limit, offset)

    fun favoritesWindowInCategory(kind: MediaKind?, categoryId: Long?, limit: Int): Flow<List<MediaLibraryFavorite>> =
        favoritesWindow(kind, limit)

    fun categories(): Flow<List<MediaLibraryCategory>> = flowOf(emptyList())

    fun favoriteCategoryIds(key: MediaLibraryWorkKey): Flow<Set<Long>> = flowOf(emptySet())

    suspend fun createCategory(name: String): MediaLibraryCategory = error("Categories are not supported.")

    suspend fun renameCategory(id: Long, name: String) = Unit

    suspend fun deleteCategory(id: Long) = Unit

    suspend fun setFavoriteCategories(key: MediaLibraryWorkKey, categoryIds: Set<Long>) = Unit

    fun readingStats(limitDays: Int = 90): Flow<List<DailyReadingStat>> = flowOf(emptyList())

    /** Published synchronously after a successful clear on this store instance. */
    val readingStatsReset: ReadingStatsReset get() = ReadingStatsReset.Initial

    /** Immediate updates retain this signature; buffered producers must pass a captured reset generation. */
    suspend fun recordReadingActivity(
        day: String,
        kind: MediaKind,
        durationDeltaMillis: Long,
        chaptersDelta: Int = 0,
        sessionsDelta: Int = 0,
        updatedAtEpochMillis: Long,
    ) = Unit

    /** Queued producers capture this store's generation when activity is observed; real stores check it under the clear/write lock. */
    suspend fun recordReadingActivity(
        day: String,
        kind: MediaKind,
        durationDeltaMillis: Long,
        chaptersDelta: Int = 0,
        sessionsDelta: Int = 0,
        updatedAtEpochMillis: Long,
        resetGeneration: Long,
    ) {
        if (readingStatsReset.generation == resetGeneration) {
            recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis)
        }
    }

    /** Implementations reject stale queued generations atomically with their statistics writes. */
    suspend fun clearReadingStats() = Unit

    suspend fun exportLibraryData(): MediaLibraryExportData = MediaLibraryExportData()

    suspend fun importLibraryData(data: MediaLibraryExportData, mode: BackupRestoreMode): MediaLibraryImportResult =
        MediaLibraryImportResult()
}

internal fun mediaLibraryCategoryName(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.isNotEmpty() && trimmed.length <= 64 && trimmed == value && isMediaMetadataText(trimmed)
}

private val libraryDayPattern = Regex("\\d{4}-\\d{2}-\\d{2}")
internal fun mediaLibraryDayKey(value: String): Boolean = libraryDayPattern.matches(value)

internal fun mediaLibraryOpaqueId(value: String): Boolean = value.isNotBlank() && value.length <= 512 &&
    mediaLibraryWellFormedText(value) && "://" !in value && '?' !in value && '#' !in value

// Reject unpaired surrogates before SQLite encodes the key: replacement would change its identity.
private fun mediaLibraryWellFormedText(value: String): Boolean {
    var index = 0
    while (index < value.length) {
        val character = value[index++]
        if (character.isISOControl() || character.isLowSurrogate()) return false
        if (character.isHighSurrogate() && (index == value.length || !value[index++].isLowSurrogate())) return false
    }
    return true
}

// The SQLite web driver transports integers as JavaScript numbers.
internal const val MEDIA_LIBRARY_MAX_SAFE_INTEGER = 9_007_199_254_740_991L
internal fun mediaLibraryEpochMillis(value: Long): Boolean = value in 0..MEDIA_LIBRARY_MAX_SAFE_INTEGER
