package crow.evilo.storage

import crow.evilo.feature.library.MEDIA_LIBRARY_MAX_SAFE_INTEGER
import crow.evilo.feature.library.MediaLibraryBookmark
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryFavorite
import crow.evilo.feature.library.MediaLibraryHistoryEntry
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryUpdate
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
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

/** Preview store. Each write publishes all of its changes in one StateFlow update. */
class MemoryMediaLibraryStore(private val clock: Clock = Clock.System) : MediaLibraryStore {
    private data class StoredWork(val snapshot: MediaLibraryWorkSnapshot, val at: Long)
    private data class Favorite(val addedAt: Long, val generation: Long, val chapters: Set<String>? = null)
    private data class Bookmark(val chapter: MediaLibraryChapter, val addedAt: Long)
    private data class State(
        val works: Map<MediaLibraryWorkKey, StoredWork> = emptyMap(),
        val favorites: Map<MediaLibraryWorkKey, Favorite> = emptyMap(),
        val bookmarks: Map<MediaLibraryWorkKey, Map<String, Bookmark>> = emptyMap(),
        val positions: Map<MediaLibraryWorkKey, MediaLibraryPosition> = emptyMap(),
        val history: Map<MediaLibraryWorkKey, Long> = emptyMap(),
        val changes: Map<MediaLibraryWorkKey, List<Pair<MediaLibraryChapter, Long>>> = emptyMap(),
        val lastGeneration: Long = 0,
        val globalCutoff: Long = -1,
        val kindCutoffs: Map<MediaKind, Long> = emptyMap(),
        val historyCutoffs: Map<MediaLibraryWorkKey, Long> = emptyMap(),
        val completedImports: Set<String> = emptySet(),
    ) {
        fun withWork(snapshot: MediaLibraryWorkSnapshot, timestamp: Long): State {
            val previous = works[snapshot.key]
            if (previous != null && timestamp < previous.at) return this
            val next = if (previous != null && timestamp == previous.at) snapshot.latestReference(previous.snapshot) else snapshot
            return copy(works = works + (snapshot.key to StoredWork(next, timestamp)))
        }

        fun withoutUnusedWork(key: MediaLibraryWorkKey): State =
            if (key in favorites || key in bookmarks || key in positions) this else copy(works = works - key)

        fun favorite(key: MediaLibraryWorkKey): MediaLibraryFavorite? = favorites[key]?.let {
            MediaLibraryFavorite(works.getValue(key).snapshot, it.addedAt, it.generation)
        }

        fun favoriteRows(kind: MediaKind? = null): Sequence<MediaLibraryFavorite> = favorites.asSequence()
            .filter { kind == null || it.key.mediaId.kind == kind }
            .sortedWith(compareByDescending<Map.Entry<MediaLibraryWorkKey, Favorite>> { it.value.addedAt }.thenBy { it.key.storageKey() })
            .map { MediaLibraryFavorite(works.getValue(it.key).snapshot, it.value.addedAt, it.value.generation) }
    }

    private val operations = Mutex()
    private val state = MutableStateFlow(State())

    private fun <T> observe(read: (State) -> T): Flow<T> = state.map(read).distinctUntilChanged()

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
        return favoritesRows(kind, limit, offset)
    }

    override fun favoritesWindow(kind: MediaKind?, limit: Int): Flow<List<MediaLibraryFavorite>> {
        require(limit > 0)
        return favoritesRows(kind, limit, 0)
    }

    private fun favoritesRows(kind: MediaKind?, limit: Int, offset: Int): Flow<List<MediaLibraryFavorite>> {
        return observe { it.favoriteRows(kind).drop(offset).take(limit).toList() }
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
        state.value = current.copy(favorites = current.favorites - key, changes = current.changes - key)
            .withoutUnusedWork(key)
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
        state.value = current.copy(history = current.history - key, historyCutoffs = current.historyCutoffs + (key to cutoff))
    }

    override suspend fun clearHistory(kind: MediaKind?) = operations.withLock {
        val current = state.value
        val now = libraryNow(clock)
        state.value = if (kind == null) {
            val cutoff = maxOf(current.globalCutoff, now)
            current.copy(history = emptyMap(), globalCutoff = cutoff,
                kindCutoffs = current.kindCutoffs.filterValues { it > cutoff },
                historyCutoffs = current.historyCutoffs.filterValues { it > cutoff })
        } else {
            val cutoff = maxOf(current.kindCutoffs[kind] ?: -1L, now)
            current.copy(history = current.history.filterKeys { it.mediaId.kind != kind },
                kindCutoffs = current.kindCutoffs + (kind to cutoff))
        }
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
}
