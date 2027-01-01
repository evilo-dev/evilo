package crow.evilo.storage

import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.MAX_LIBRARY_COVER_BYTES
import crow.evilo.feature.library.LIBRARY_COVER_BUDGET
import crow.evilo.feature.library.LIBRARY_COVER_COUNT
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Preview store. Each data write publishes its stored records in one StateFlow update. */
class MemoryMediaLibraryStore(private val clock: Clock = Clock.System) : MediaLibraryStore {
    private data class StoredWork(val snapshot: MediaLibraryWorkSnapshot, val at: Long)
    private data class Favorite(val addedAt: Long, val generation: Long, val chapters: Set<String>? = null)
    private data class Bookmark(val chapter: MediaLibraryChapter, val addedAt: Long)
    private data class State(
        val works: Map<MediaLibraryWorkKey, StoredWork> = emptyMap(),
        val covers: Map<MediaLibraryWorkKey, ByteArray> = emptyMap(),
        val favorites: Map<MediaLibraryWorkKey, Favorite> = emptyMap(),
        val bookmarks: Map<MediaLibraryWorkKey, Map<String, Bookmark>> = emptyMap(),
        val chapterReads: Map<MediaLibraryWorkKey, Set<String>> = emptyMap(),
        val positions: Map<MediaLibraryWorkKey, MediaLibraryPosition> = emptyMap(),
        val history: Map<MediaLibraryWorkKey, Long> = emptyMap(),
        val changes: Map<MediaLibraryWorkKey, List<Pair<MediaLibraryChapter, Long>>> = emptyMap(),
        val lastGeneration: Long = 0,
        val globalCutoff: Long = -1,
        val kindCutoffs: Map<MediaKind, Long> = emptyMap(),
        val historyCutoffs: Map<MediaLibraryWorkKey, Long> = emptyMap(),
        val completedImports: Set<String> = emptySet(),
        val categories: Map<Long, MediaLibraryCategory> = emptyMap(),
        val nextCategoryId: Long = 1L,
        val favoriteCategories: Map<MediaLibraryWorkKey, Set<Long>> = emptyMap(),
        val readingStats: Map<Pair<String, MediaKind>, DailyReadingStat> = emptyMap(),
    ) {
        fun withWork(snapshot: MediaLibraryWorkSnapshot, timestamp: Long): State {
            val previous = works[snapshot.key]
            if (previous != null && timestamp < previous.at) return this
            val next = if (previous != null && timestamp == previous.at) snapshot.latestReference(previous.snapshot) else snapshot
            val preserved = next.copy(pluginName = next.pluginName ?: previous?.snapshot?.pluginName)
            return copy(works = works + (snapshot.key to StoredWork(preserved, timestamp)))
        }

        fun retainsCover(key: MediaLibraryWorkKey) = key in history || key in favorites || key in bookmarks
        fun pruneCovers(): State = copy(covers = covers.filterKeys(::retainsCover))
        fun withoutUnusedWork(key: MediaLibraryWorkKey): State =
            if (key in favorites || key in bookmarks || key in positions) pruneCovers()
            else copy(works = works - key, covers = covers - key)

        fun favorite(key: MediaLibraryWorkKey): MediaLibraryFavorite? = favorites[key]?.let {
            MediaLibraryFavorite(works.getValue(key).snapshot, it.addedAt, it.generation)
        }

        fun favoriteRows(kind: MediaKind? = null, categoryId: Long? = null): Sequence<MediaLibraryFavorite> = favorites.asSequence()
            .filter { kind == null || it.key.mediaId.kind == kind }
            .filter { categoryId == null || (favoriteCategories[it.key]?.contains(categoryId) == true) }
            .sortedWith(compareByDescending<Map.Entry<MediaLibraryWorkKey, Favorite>> { it.value.addedAt }.thenBy { it.key.storageKey() })
            .map { MediaLibraryFavorite(works.getValue(it.key).snapshot, it.value.addedAt, it.value.generation) }
    }

    private val operations = Mutex()
    private val state = MutableStateFlow(State())
    private val statsReset = MutableStateFlow(ReadingStatsReset.Initial)
    override val readingStatsReset: ReadingStatsReset get() = statsReset.value

    private fun <T> observe(read: (State) -> T): Flow<T> = state.map(read).distinctUntilChanged()

    override suspend fun workCover(key: MediaLibraryWorkKey) = state.value.covers[key]?.copyOf()

    override suspend fun saveWorkCover(key: MediaLibraryWorkKey, bytes: ByteArray) {
        require(bytes.size in 1..MAX_LIBRARY_COVER_BYTES)
        operations.withLock {
            val current = state.value
            if (current.retainsCover(key)) {
                val next = (current.covers - key).toMutableMap()
                next[key] = bytes.copyOf()
                while (next.size > LIBRARY_COVER_COUNT || next.values.sumOf { it.size } > LIBRARY_COVER_BUDGET) {
                    next.remove(next.keys.first())
                }
                state.value = current.copy(covers = next)
            }
        }
    }

    override fun snapshot(key: MediaLibraryWorkKey) = observe { it.works[key]?.snapshot }
    override fun position(key: MediaLibraryWorkKey) = observe { it.positions[key] }
    override fun favorite(key: MediaLibraryWorkKey) = observe { it.favorite(key) }

    override fun bookmark(key: MediaLibraryWorkKey, chapterId: String): Flow<MediaLibraryBookmark?> {
        if (!isLibraryBookmarkTarget(key, chapterId)) return flowOf(null)
        return observe { current -> current.bookmarks[key]?.get(chapterId)?.let {
            MediaLibraryBookmark(current.works.getValue(key).snapshot, it.chapter, it.addedAt)
        } }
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
        return observe { current ->
            val matched = current.bookmarks.asSequence()
                .filter { it.key.mediaId.kind == kind }
                .flatMap { (key, chapters) -> chapters.values.asSequence().map {
                    MediaLibraryBookmark(current.works.getValue(key).snapshot, it.chapter, it.addedAt)
                } }
                .filter { libraryBookmarkMatchesFilter(it, needle) }
                .sortedWith(compareByDescending<MediaLibraryBookmark> { it.addedAtEpochMillis }
                    .thenBy { it.work.key.storageKey() }.thenBy { it.chapter.id })
                .toList()
            LibraryMatchWindow(matched.take(limit), matched.size)
        }
    }

    private fun bookmarksRows(kind: MediaKind, limit: Int, offset: Int): Flow<List<MediaLibraryBookmark>> {
        if (!kind.supportsLibraryBookmarks()) return flowOf(emptyList())
        return observe { current -> current.bookmarks.asSequence()
            .filter { it.key.mediaId.kind == kind }
            .flatMap { (key, chapters) -> chapters.values.asSequence().map {
                MediaLibraryBookmark(current.works.getValue(key).snapshot, it.chapter, it.addedAt)
            } }
            .sortedWith(compareByDescending<MediaLibraryBookmark> { it.addedAtEpochMillis }
                .thenBy { it.work.key.storageKey() }.thenBy { it.chapter.id })
            .drop(offset).take(limit).toList()
        }
    }

    override fun favorites(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        checkLibraryPage(limit, offset)
        return favoritesRows(kind, null, limit, offset)
    }

    override fun favoritesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryFavorite>> {
        require(limit > 0)
        return favoritesRows(kind, null, limit, 0)
    }

    override fun favoritesInCategory(kind: MediaKind?, categoryId: Long?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        checkLibraryPage(limit, offset)
        return favoritesRows(kind, categoryId, limit, offset)
    }

    override fun favoritesWindowInCategory(kind: MediaKind?, categoryId: Long?, limit: Int): Flow<List<MediaLibraryFavorite>> {
        require(limit > 0)
        return favoritesRows(kind, categoryId, limit, 0)
    }

    override fun favoritesWindowMatching(
        kind: MediaKind?,
        categoryId: Long?,
        query: String,
        limit: Int,
    ): Flow<LibraryMatchWindow<MediaLibraryFavorite>> {
        require(limit > 0)
        val needle = query.trim()
        return observe { current ->
            val matched = current.favoriteRows(kind, categoryId)
                .filter { libraryWorkMatchesFilter(it.work, needle) }
                .toList()
            LibraryMatchWindow(matched.take(limit), matched.size)
        }
    }

    private fun favoritesRows(kind: MediaKind?, categoryId: Long?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        return observe { it.favoriteRows(kind, categoryId).drop(offset).take(limit).toList() }
    }

    override suspend fun favoritesForRefresh(): List<MediaLibraryFavorite> = operations.withLock {
        state.value.favoriteRows().toList()
    }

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
        return observe { current ->
            val matched = current.history.asSequence()
                .filter { kind == null || it.key.mediaId.kind == kind }
                .map { (key, readAt) ->
                    MediaLibraryHistoryEntry(current.works.getValue(key).snapshot, readAt, current.positions.getValue(key))
                }
                .filter { libraryWorkMatchesFilter(it.work, needle) }
                .sortedWith(compareByDescending<MediaLibraryHistoryEntry> { it.readAtEpochMillis }
                    .thenBy { it.work.key.storageKey() })
                .toList()
            LibraryMatchWindow(matched.take(limit), matched.size)
        }
    }

    private fun historyRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryHistoryEntry>> {
        return observe { current -> current.history.asSequence()
            .filter { kind == null || it.key.mediaId.kind == kind }
            .sortedWith(compareByDescending<Map.Entry<MediaLibraryWorkKey, Long>> { it.value }.thenBy { it.key.storageKey() })
            .drop(offset).take(limit)
            .map { (key, readAt) -> MediaLibraryHistoryEntry(current.works.getValue(key).snapshot, readAt, current.positions.getValue(key)) }
            .toList()
        }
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
        return observe { current ->
            val matched = current.changes.asSequence()
                .filter { kind == null || it.key.mediaId.kind == kind }
                .flatMap { (key, changes) -> changes.asSequence().map { (chapter, discoveredAt) ->
                    MediaLibraryUpdate(current.works.getValue(key).snapshot, chapter, discoveredAt)
                } }
                .filter { libraryUpdateMatchesFilter(it, needle) }
                .sortedWith(compareByDescending<MediaLibraryUpdate> { it.discoveredAtEpochMillis }
                    .thenBy { it.work.key.storageKey() }.thenBy { it.chapter.id })
                .toList()
            LibraryMatchWindow(matched.take(limit), matched.size)
        }
    }

    private fun updatesRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryUpdate>> {
        return observe { current -> current.changes.asSequence()
            .filter { kind == null || it.key.mediaId.kind == kind }
            .flatMap { (key, changes) -> changes.asSequence().map { (chapter, discoveredAt) ->
                MediaLibraryUpdate(current.works.getValue(key).snapshot, chapter, discoveredAt)
            } }
            .sortedWith(compareByDescending<MediaLibraryUpdate> { it.discoveredAtEpochMillis }
                .thenBy { it.work.key.storageKey() }.thenBy { it.chapter.id })
            .drop(offset).take(limit).toList()
        }
    }

    override suspend fun setFavorite(work: MediaLibraryWorkSnapshot, favorite: Boolean) {
        if (!favorite) {
            removeFavorite(work.key)
            return
        }
        val snapshot = work.freeze()
        operations.withLock {
            val now = libraryNow(clock)
            val next = state.value.withWork(snapshot, now)
            state.value = if (work.key in next.favorites) next else {
                check(next.lastGeneration < MEDIA_LIBRARY_MAX_SAFE_INTEGER) { "Favorite generation exhausted." }
                val generation = next.lastGeneration + 1L
                next.copy(favorites = next.favorites + (work.key to Favorite(now, generation)), lastGeneration = generation)
            }
        }
    }

    override suspend fun removeFavorite(key: MediaLibraryWorkKey) = operations.withLock {
        val current = state.value
        state.value = current.copy(
            favorites = current.favorites - key,
            changes = current.changes - key,
            favoriteCategories = current.favoriteCategories - key,
        ).withoutUnusedWork(key)
    }

    override suspend fun setBookmark(work: MediaLibraryWorkSnapshot, chapter: MediaLibraryChapter, bookmarked: Boolean) {
        val key = work.key
        if (!bookmarked) {
            removeBookmark(key, chapter.id)
            return
        }
        require(isLibraryBookmarkTarget(key, chapter.id)) { "Invalid chapter bookmark target." }
        val snapshot = work.freeze()
        operations.withLock {
            val current = state.value
            val chapters = current.bookmarks[key].orEmpty()
            if (chapter.id in chapters) return@withLock
            val next = if (key in current.works) current else current.withWork(snapshot, BOOKMARK_ONLY_SNAPSHOT_AT)
            val bookmark = Bookmark(chapter, libraryNow(clock))
            state.value = next.copy(bookmarks = next.bookmarks + (key to (chapters + (chapter.id to bookmark))))
        }
    }

    override suspend fun removeBookmark(key: MediaLibraryWorkKey, chapterId: String) {
        require(isLibraryBookmarkTarget(key, chapterId)) { "Invalid chapter bookmark target." }
        operations.withLock {
            val current = state.value
            val chapters = current.bookmarks[key]?.minus(chapterId) ?: return@withLock
            val bookmarks = if (chapters.isEmpty()) current.bookmarks - key else current.bookmarks + (key to chapters)
            state.value = current.copy(bookmarks = bookmarks).withoutUnusedWork(key)
        }
    }

    override fun chapterReads(key: MediaLibraryWorkKey): Flow<Set<String>> =
        observe { current -> current.chapterReads[key].orEmpty() }

    override fun chapterRead(key: MediaLibraryWorkKey, chapterId: String): Flow<Boolean> {
        if (!isLibraryChapterReadTarget(key, chapterId)) return flowOf(false)
        return observe { current -> chapterId in current.chapterReads[key].orEmpty() }
    }

    override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
        require(isLibraryChapterReadTarget(key, chapterId)) { "Invalid chapter read target." }
        operations.withLock {
            val current = state.value
            val existing = current.chapterReads[key].orEmpty()
            if (read) {
                if (chapterId in existing) return@withLock
                state.value = current.copy(chapterReads = current.chapterReads + (key to (existing + chapterId)))
            } else {
                if (chapterId !in existing) return@withLock
                val remaining = existing - chapterId
                state.value = current.copy(
                    chapterReads = if (remaining.isEmpty()) current.chapterReads - key
                    else current.chapterReads + (key to remaining),
                )
            }
        }
    }

    override suspend fun clearChapterReads(key: MediaLibraryWorkKey) = operations.withLock {
        val current = state.value
        if (key !in current.chapterReads) return@withLock
        state.value = current.copy(chapterReads = current.chapterReads - key)
    }

    override suspend fun savePosition(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
        val key = work.key
        checkLibraryReading(key, position, readAtEpochMillis)
        val snapshot = work.freeze()
        operations.withLock {
            val current = state.value.withWork(snapshot, position.updatedAtEpochMillis)
            val previousPosition = current.positions[key]
            val lastReadOrCutoff = maxOf(current.globalCutoff, current.kindCutoffs[key.mediaId.kind] ?: -1L,
                current.historyCutoffs[key] ?: -1L, current.history[key] ?: -1L)
            state.value = current.copy(
                positions = if (previousPosition == null || position.updatedAtEpochMillis >= previousPosition.updatedAtEpochMillis)
                    current.positions + (key to position) else current.positions,
                history = if (readAtEpochMillis != null && readAtEpochMillis > lastReadOrCutoff)
                    current.history + (key to readAtEpochMillis) else current.history,
            )
        }
    }

    override suspend fun removeHistory(key: MediaLibraryWorkKey) = operations.withLock {
        val current = state.value
        val cutoff = maxOf(current.historyCutoffs[key] ?: -1L, libraryNow(clock))
        state.value = current.copy(history = current.history - key, historyCutoffs = current.historyCutoffs + (key to cutoff)).pruneCovers()
    }

    override suspend fun clearHistory(kind: MediaKind?) = operations.withLock {
        val current = state.value
        val now = libraryNow(clock)
        state.value = (if (kind == null) {
            val cutoff = maxOf(current.globalCutoff, now)
            current.copy(history = emptyMap(), globalCutoff = cutoff,
                kindCutoffs = current.kindCutoffs.filterValues { it > cutoff },
                historyCutoffs = current.historyCutoffs.filterValues { it > cutoff })
        } else {
            val cutoff = maxOf(current.kindCutoffs[kind] ?: -1L, now)
            current.copy(history = current.history.filterKeys { it.mediaId.kind != kind },
                kindCutoffs = current.kindCutoffs + (kind to cutoff))
        }).pruneCovers()
    }

    override suspend fun applyChapterList(key: MediaLibraryWorkKey, generation: Long, chapters: List<MediaLibraryChapter>): Int? = operations.withLock {
        val current = state.value
        val favorite = current.favorites[key]?.takeIf { it.generation == generation } ?: return@withLock null
        val complete = checkedLibraryChapters(chapters)
        val seen = favorite.chapters
        val ids = complete.mapTo(mutableSetOf()) { it.id }
        val newChapters = if (seen == null) emptyList() else complete.filter { it.id !in seen }
        val changes = if (newChapters.isEmpty()) current.changes else {
            val now = libraryNow(clock)
            current.changes + (key to (current.changes[key].orEmpty() + newChapters.map { it to now }))
        }
        val updated = favorite.copy(chapters = seen.orEmpty() + ids)
        currentCoroutineContext().ensureActive()
        state.value = current.copy(favorites = current.favorites + (key to updated), changes = changes)
        newChapters.size
    }

    override suspend fun importLegacyPositions(positions: List<ReaderReadingProgress>, confirmedPublisher: (ReaderReadingProgress) -> String?): Int {
        val entries = libraryLegacyPositions(positions, confirmedPublisher)
        return operations.withLock {
            val current = state.value
            val imported = current.completedImports.toMutableSet()
            val next = current.positions.toMutableMap()
            for (entry in entries) if (imported.add(entry.completionKey) && entry.workKey !in next) {
                next[entry.workKey] = entry.position
            }
            currentCoroutineContext().ensureActive()
            state.value = current.copy(positions = next, completedImports = imported)
            next.size - current.positions.size
        }
    }

    override fun categories(): Flow<List<MediaLibraryCategory>> = observe { current ->
        current.categories.values.sortedWith(compareBy<MediaLibraryCategory> { it.sortOrder }.thenBy { it.id })
    }

    override fun favoriteCategoryIds(key: MediaLibraryWorkKey): Flow<Set<Long>> = observe { current ->
        current.favoriteCategories[key].orEmpty()
    }

    override suspend fun createCategory(name: String): MediaLibraryCategory = operations.withLock {
        val trimmed = name.trim()
        require(mediaLibraryCategoryName(trimmed)) { "Invalid category name." }
        val current = state.value
        require(current.categories.values.none { it.name.equals(trimmed, ignoreCase = true) }) { "Category already exists." }
        val now = libraryNow(clock)
        val sortOrder = (current.categories.values.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val created = MediaLibraryCategory(current.nextCategoryId, trimmed, sortOrder, now)
        state.value = current.copy(
            categories = current.categories + (created.id to created),
            nextCategoryId = current.nextCategoryId + 1L,
        )
        created
    }

    override suspend fun renameCategory(id: Long, name: String) = operations.withLock {
        val trimmed = name.trim()
        require(mediaLibraryCategoryName(trimmed)) { "Invalid category name." }
        val current = state.value
        val existing = current.categories[id] ?: throw IllegalArgumentException("Category does not exist.")
        require(current.categories.values.none { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) { "Category already exists." }
        state.value = current.copy(categories = current.categories + (id to existing.copy(name = trimmed)))
    }

    override suspend fun deleteCategory(id: Long) = operations.withLock {
        val current = state.value
        val cleaned = current.favoriteCategories.mapValues { (_, ids) -> ids - id }.filterValues { it.isNotEmpty() }
        state.value = current.copy(categories = current.categories - id, favoriteCategories = cleaned)
    }

    override suspend fun setFavoriteCategories(key: MediaLibraryWorkKey, categoryIds: Set<Long>) = operations.withLock {
        val current = state.value
        if (key !in current.favorites) return@withLock
        val filtered = categoryIds.filterTo(mutableSetOf()) { it in current.categories }
        val next = if (filtered.isEmpty()) current.favoriteCategories - key else current.favoriteCategories + (key to filtered)
        state.value = current.copy(favoriteCategories = next)
    }

    override fun readingStats(limitDays: Int): Flow<List<DailyReadingStat>> {
        require(limitDays in 1..3650) { "Invalid reading stats day window." }
        return observe { current ->
            current.readingStats.values
                .sortedWith(compareByDescending<DailyReadingStat> { it.day }.thenBy { it.kind.name })
                .take(limitDays * MediaKind.entries.size)
        }
    }

    override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long) =
        recordActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, null)

    override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) =
        recordActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)

    private suspend fun recordActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
        chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long?) = operations.withLock {
        if (resetGeneration != null && resetGeneration != statsReset.value.generation) return@withLock
        require(
            mediaLibraryDayKey(day) &&
                durationDeltaMillis in 0..MEDIA_LIBRARY_MAX_SAFE_INTEGER &&
                chaptersDelta >= 0 &&
                sessionsDelta >= 0 &&
                mediaLibraryEpochMillis(updatedAtEpochMillis),
        ) { "Invalid reading activity increment." }
        if (durationDeltaMillis == 0L && chaptersDelta == 0 && sessionsDelta == 0) return@withLock
        val current = state.value
        val key = day to kind
        val prev = current.readingStats[key]
        val merged = if (prev == null) {
            DailyReadingStat(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis)
        } else {
            DailyReadingStat(
                day = day,
                kind = kind,
                durationMillis = minOf(MEDIA_LIBRARY_MAX_SAFE_INTEGER, prev.durationMillis + durationDeltaMillis),
                chaptersCompleted = prev.chaptersCompleted + chaptersDelta,
                sessionsCount = prev.sessionsCount + sessionsDelta,
                updatedAtEpochMillis = maxOf(prev.updatedAtEpochMillis, updatedAtEpochMillis),
            )
        }
        state.value = current.copy(readingStats = current.readingStats + (key to merged))
    }

    override suspend fun clearReadingStats() = operations.withLock {
        val nextReset = ReadingStatsReset(statsReset.value.generation + 1L, libraryNow(clock))
        state.value = state.value.copy(readingStats = emptyMap())
        statsReset.value = nextReset
    }

    override suspend fun exportLibraryData(): MediaLibraryExportData = operations.withLock {
        val current = state.value
        val works = current.works.values.map { it.snapshot }.sortedBy { it.key.storageKey() }
        val favorites = current.favoriteRows().toList()
        val categories = current.categories.values.sortedWith(compareBy<MediaLibraryCategory> { it.sortOrder }.thenBy { it.id })
        val history = current.history.entries
            .sortedWith(compareByDescending<Map.Entry<MediaLibraryWorkKey, Long>> { it.value }.thenBy { it.key.storageKey() })
            .map { (k, readAt) -> MediaLibraryHistoryEntry(current.works.getValue(k).snapshot, readAt, current.positions.getValue(k)) }
        val bookmarks = current.bookmarks.entries.flatMap { (k, map) ->
            map.values.map { MediaLibraryBookmark(current.works.getValue(k).snapshot, it.chapter, it.addedAt) }
        }.sortedWith(compareByDescending<MediaLibraryBookmark> { it.addedAtEpochMillis }
            .thenBy { it.work.key.storageKey() }.thenBy { it.chapter.id })
        val stats = current.readingStats.values
            .sortedWith(compareByDescending<DailyReadingStat> { it.day }.thenBy { it.kind.name })
        MediaLibraryExportData(
            works = works,
            favorites = favorites,
            categories = categories,
            favoriteCategories = current.favoriteCategories,
            positions = current.positions,
            history = history,
            bookmarks = bookmarks,
            chapterReads = current.chapterReads.mapValues { (_, ids) -> ids.toSet() },
            readingStats = stats,
        )
    }

    override suspend fun importLibraryData(data: MediaLibraryExportData, mode: BackupRestoreMode): MediaLibraryImportResult =
        operations.withLock {
            val base = if (mode == BackupRestoreMode.REPLACE) State(lastGeneration = state.value.lastGeneration) else state.value
            val now = libraryNow(clock)
            var next = base
            var worksCount = 0
            for (work in data.works) {
                next = next.withWork(work.freeze(), now)
                worksCount++
            }

            val categoriesMap = next.categories.toMutableMap()
            var nextCatId = next.nextCategoryId
            val idRemap = mutableMapOf<Long, Long>()
            var categoriesCount = 0
            for (category in data.categories.sortedBy { it.sortOrder }) {
                val trimmed = category.name.trim()
                if (!mediaLibraryCategoryName(trimmed)) continue
                val existing = categoriesMap.values.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
                val resolvedId = if (existing != null) {
                    existing.id
                } else {
                    val sortOrder = (categoriesMap.values.maxOfOrNull { it.sortOrder } ?: -1) + 1
                    val assignedId = nextCatId++
                    categoriesMap[assignedId] = MediaLibraryCategory(assignedId, trimmed, sortOrder, category.createdAtEpochMillis)
                    categoriesCount++
                    assignedId
                }
                idRemap[category.id] = resolvedId
            }

            val favoritesMap = next.favorites.toMutableMap()
            var lastGen = next.lastGeneration
            var favoritesCount = 0
            for (fav in data.favorites) {
                next = next.withWork(fav.work.freeze(), fav.addedAtEpochMillis)
                if (fav.work.key !in favoritesMap) {
                    lastGen += 1L
                    favoritesMap[fav.work.key] = Favorite(fav.addedAtEpochMillis, lastGen)
                    favoritesCount++
                }
            }

            val favCategoriesMap = next.favoriteCategories.toMutableMap()
            for ((workKey, oldIds) in data.favoriteCategories) {
                if (workKey !in favoritesMap) continue
                val mapped = oldIds.mapNotNull { idRemap[it] }.toSet()
                if (mapped.isNotEmpty()) {
                    favCategoriesMap[workKey] = favCategoriesMap[workKey].orEmpty() + mapped
                }
            }

            val positionsMap = next.positions.toMutableMap()
            var positionsCount = 0
            for ((workKey, pos) in data.positions) {
                checkLibraryPosition(workKey.mediaId.kind, pos)
                val existing = positionsMap[workKey]
                if (existing == null || pos.updatedAtEpochMillis >= existing.updatedAtEpochMillis) {
                    positionsMap[workKey] = pos
                }
                positionsCount++
            }

            val historyMap = next.history.toMutableMap()
            var historyCount = 0
            for (entry in data.history) {
                checkLibraryReading(entry.work.key, entry.position, entry.readAtEpochMillis)
                next = next.withWork(entry.work.freeze(), maxOf(entry.readAtEpochMillis, entry.position.updatedAtEpochMillis))
                val existingPos = positionsMap[entry.work.key]
                if (existingPos == null || entry.position.updatedAtEpochMillis >= existingPos.updatedAtEpochMillis) {
                    positionsMap[entry.work.key] = entry.position
                }
                historyMap[entry.work.key] = maxOf(historyMap[entry.work.key] ?: -1L, entry.readAtEpochMillis)
                historyCount++
            }

            val bookmarksMap = next.bookmarks.toMutableMap()
            var bookmarksCount = 0
            for (bookmark in data.bookmarks) {
                if (!isLibraryBookmarkTarget(bookmark.work.key, bookmark.chapter.id)) continue
                if (bookmark.work.key !in next.works) next = next.withWork(bookmark.work.freeze(), BOOKMARK_ONLY_SNAPSHOT_AT)
                val chapters = bookmarksMap[bookmark.work.key].orEmpty()
                if (bookmark.chapter.id !in chapters) {
                    bookmarksMap[bookmark.work.key] = chapters + (bookmark.chapter.id to Bookmark(bookmark.chapter, bookmark.addedAtEpochMillis))
                }
                bookmarksCount++
            }

            val chapterReadsMap = next.chapterReads.toMutableMap()
            var chapterReadsCount = 0
            for ((workKey, chapterIds) in data.chapterReads) {
                val valid = chapterIds.filter { isLibraryChapterReadTarget(workKey, it) }
                if (valid.isEmpty()) continue
                chapterReadsMap[workKey] = chapterReadsMap[workKey].orEmpty() + valid
                chapterReadsCount += valid.size
            }

            val statsMap = next.readingStats.toMutableMap()
            var statsCount = 0
            for (stat in data.readingStats) {
                val key = stat.day to stat.kind
                val prev = statsMap[key]
                statsMap[key] = if (prev == null) stat else DailyReadingStat(
                    day = stat.day,
                    kind = stat.kind,
                    durationMillis = maxOf(prev.durationMillis, stat.durationMillis),
                    chaptersCompleted = maxOf(prev.chaptersCompleted, stat.chaptersCompleted),
                    sessionsCount = maxOf(prev.sessionsCount, stat.sessionsCount),
                    updatedAtEpochMillis = maxOf(prev.updatedAtEpochMillis, stat.updatedAtEpochMillis),
                )
                statsCount++
            }

            currentCoroutineContext().ensureActive()
            state.value = next.copy(
                categories = categoriesMap,
                nextCategoryId = nextCatId,
                favorites = favoritesMap,
                lastGeneration = lastGen,
                favoriteCategories = favCategoriesMap,
                positions = positionsMap,
                history = historyMap,
                bookmarks = bookmarksMap,
                chapterReads = chapterReadsMap,
                readingStats = statsMap,
            )
            MediaLibraryImportResult(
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
}
