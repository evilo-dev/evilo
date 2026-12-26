package crow.evilo.feature.reader

import crow.evilo.feature.library.MediaLibraryExportData
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.ReadingStatsReset
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.mediaLibraryEpochMillis
import crow.evilo.feature.library.mediaLibraryOpaqueId
import crow.evilo.model.MediaKind
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Displayed reading position belongs to the viewport; this state contains committed positions only. */
data class ReaderExperienceState(
    val initialized: Boolean = false,
    val positions: List<ReaderReadingProgress> = emptyList(),
    val guide: ReaderGuideState = ReaderGuideState(),
    val saving: Boolean = false,
    val storageError: Boolean = false,
    /** Host-owned diagnostic: no exception message, provider URL, or token is published. */
    val error: String? = null,
    val libraryWriteError: Boolean = false,
) {
    fun forWork(work: ReaderWorkKey): ReaderReadingProgress? = positions.firstOrNull { it.work == work }
}

/** One app-owned store. Debounce reading movement; explicit guide completion commits immediately. */
class ReaderExperienceStore(
    private val repository: ReaderReadingProgressRepository,
    parentScope: CoroutineScope,
    private val guideRepository: ReaderGuideRepository = repository as? ReaderGuideRepository
        ?: error("Reader guide persistence is unavailable."),
    private val library: MediaLibraryStore? = null,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private class LibraryReading(val work: MediaLibraryWorkSnapshot, val position: MediaLibraryPosition)
    private data class ActivityCursor(val timestamp: Long, val chapterId: String, val restartStats: Boolean = false)
    private data class StatDelta(
        val durationMillis: Long = 0L,
        val chaptersCompleted: Int = 0,
        val sessionsCount: Int = 0,
        val updatedAtEpochMillis: Long = 0L,
    )
    private data class LibraryQueue(
        val open: Boolean = true,
        val statsReset: ReadingStatsReset = ReadingStatsReset.Initial,
        val replacementCutoffEpochMillis: Long = -1L,
        val readings: Map<MediaLibraryWorkKey, LibraryReading> = emptyMap(),
        val cursors: Map<MediaLibraryWorkKey, ActivityCursor> = emptyMap(),
        val stats: Map<Pair<String, MediaKind>, StatDelta> = emptyMap(),
    )
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(ReaderExperienceState())
    val state = mutable.asStateFlow()
    private val pending = MutableStateFlow<Map<ReaderWorkKey, ReaderReadingProgress>>(emptyMap())
    private var debounce: Job? = null
    private var restored = false

    private val libraryMutex = Mutex()
    private val libraryQueue = MutableStateFlow(LibraryQueue(statsReset = library?.readingStatsReset ?: ReadingStatsReset.Initial))
    private val libraryWakeUp = Channel<Unit>(Channel.CONFLATED)

    private fun observeLibraryQueue() = scope.launch {
        for (signal in libraryWakeUp) {
            // Wait for a quiet viewport, but bound the delay during continuous scrolling.
            withTimeoutOrNull(5_000L) {
                while (withTimeoutOrNull(750L) { libraryWakeUp.receive() } != null) {
                    // Only the latest position per work is retained in libraryQueue.
                }
            }
            drainLibrary()
        }
    }

    init { if (library != null) observeLibraryQueue() }

    /** Read only the verified library key, committing the queued viewport before a quick reopen. */
    suspend fun loadLibraryPosition(key: MediaLibraryWorkKey): MediaLibraryPosition? {
        val store = library ?: return null
        scope.async {
            libraryMutex.withLock {
                try {
                    commitLibraryReading(store, key)
                    if (libraryQueue.value.readings.isEmpty()) mutable.update { it.copy(libraryWriteError = false) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    mutable.update { it.copy(libraryWriteError = true) }
                    throw failure
                }
            }
        }.await()
        return store.position(key).first()
    }

    /** Called by a live viewport, with the wall clock captured when the content was seen. */
    fun recordReading(work: MediaLibraryWorkSnapshot?, chapterId: String, readAtEpochMillis: Long,
        textCharacter: Int? = null, imageIndex: Int? = null, offset: Int = 0) {
        if (library == null || work == null || !lifetime.isActive || !mediaLibraryOpaqueId(chapterId) ||
            !mediaLibraryEpochMillis(readAtEpochMillis)) return
        val position = when (work.key.mediaId.kind) {
            MediaKind.MANGA -> MediaLibraryPosition(chapterId, imageIndex = imageIndex?.takeIf { it >= 0 } ?: return,
                offset = offset.coerceIn(0, 1_000_000), updatedAtEpochMillis = readAtEpochMillis)
            MediaKind.NOVEL -> MediaLibraryPosition(chapterId, textCharacter = textCharacter?.takeIf { it >= 0 } ?: return,
                updatedAtEpochMillis = readAtEpochMillis)
            else -> return
        }
        enqueue(work, position)
    }

    fun recordVideo(work: MediaLibraryWorkSnapshot?, chapterId: String, readAtEpochMillis: Long,
        positionMs: Long, durationMs: Long, completed: Boolean) {
        if (library == null || work == null || !lifetime.isActive || !mediaLibraryOpaqueId(chapterId) ||
            !mediaLibraryEpochMillis(readAtEpochMillis) || !mediaLibraryEpochMillis(positionMs) ||
            (work.key.mediaId.kind != MediaKind.ANIME && work.key.mediaId.kind != MediaKind.FILM)) return
        val duration = durationMs.takeIf { it > 0 && mediaLibraryEpochMillis(it) }
        enqueue(work, MediaLibraryPosition(chapterId, updatedAtEpochMillis = readAtEpochMillis,
            videoPositionMs = if (duration == null) positionMs else if (completed) duration else minOf(positionMs, duration),
            videoDurationMs = duration, videoCompleted = completed))
    }

    private fun LibraryQueue.withStatsReset(reset: ReadingStatsReset): LibraryQueue {
        if (reset.generation <= statsReset.generation) return this
        return copy(statsReset = reset, stats = emptyMap(), cursors = cursors.mapValues { (_, cursor) ->
            val activeAtClear = reset.clearedAtEpochMillis - cursor.timestamp in 0..MAX_ACTIVE_READING_GAP_MS
            cursor.copy(timestamp = if (activeAtClear) reset.clearedAtEpochMillis else cursor.timestamp, restartStats = true)
        })
    }

    private fun readingDurationByDay(startEpochMillis: Long, endEpochMillis: Long, zone: TimeZone): Map<String, Long> = buildMap {
        var cursor = startEpochMillis
        // Valid activity spans at most 120 seconds. Whole-second boundaries also handle
        // midnight offset changes, repeated dates and skipped dates, without rounding durations.
        while (cursor < endEpochMillis) {
            val day = Instant.fromEpochMilliseconds(cursor).toLocalDateTime(zone).date.toString()
            val next = minOf(endEpochMillis, (cursor / 1_000L + 1L) * 1_000L)
            put(day, (get(day) ?: 0L) + next - cursor)
            cursor = next
        }
    }

    private fun enqueue(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition) {
        val reset = library?.readingStatsReset ?: return
        val readAtEpochMillis = position.updatedAtEpochMillis
        val reading = LibraryReading(work, position)
        val zone = timeZone()
        val day = Instant.fromEpochMilliseconds(readAtEpochMillis).toLocalDateTime(zone).date.toString()
        libraryQueue.update { queued ->
            val queue = queued.withStatsReset(reset)
            val key = work.key
            if (!queue.open || readAtEpochMillis <= queue.replacementCutoffEpochMillis ||
                (queue.readings[key]?.position?.updatedAtEpochMillis ?: -1L) > readAtEpochMillis) queue
            else {
                val readings = queue.readings - key + (key to reading)
                val boundedReadings = if (readings.size <= ReaderProgressLimits.MAX_ENTRIES) readings else
                    readings - readings.minBy { it.value.position.updatedAtEpochMillis }.key
                val previous = queue.cursors[key]
                val nextCursors: Map<MediaLibraryWorkKey, ActivityCursor>
                val nextStats: Map<Pair<String, MediaKind>, StatDelta>
                // Late pre-clear samples still save their position, but cannot restart old statistics.
                val beforeStatsReset = queue.statsReset.generation > 0L && readAtEpochMillis <= queue.statsReset.clearedAtEpochMillis
                if (previous != null && readAtEpochMillis < previous.timestamp || beforeStatsReset) {
                    nextCursors = queue.cursors
                    nextStats = queue.stats
                } else {
                    val gap = if (previous == null) -1L else readAtEpochMillis - previous.timestamp
                    val durationDelta = if (gap in 1..MAX_ACTIVE_READING_GAP_MS) gap else 0L
                    val sessionDelta = if (previous == null || previous.restartStats || gap > MAX_ACTIVE_READING_GAP_MS) 1 else 0
                    val chapterDelta = if (previous == null || previous.restartStats || previous.chapterId != position.chapterId) 1 else 0
                    val cursors = queue.cursors + (key to ActivityCursor(readAtEpochMillis, position.chapterId))
                    nextCursors = if (cursors.size <= ReaderProgressLimits.MAX_ENTRIES) cursors else
                        cursors - cursors.minBy { it.value.timestamp }.key
                    nextStats = if (durationDelta > 0L || sessionDelta > 0 || chapterDelta > 0) {
                        val durations = readingDurationByDay(readAtEpochMillis - durationDelta, readAtEpochMillis, zone)
                        val days = durations.keys + if (sessionDelta > 0 || chapterDelta > 0) setOf(day) else emptySet()
                        queue.stats.toMutableMap().apply {
                            for (statDay in days) {
                                val statKey = statDay to key.mediaId.kind
                                val currentStat = get(statKey) ?: StatDelta()
                                put(statKey, StatDelta(
                                    durationMillis = currentStat.durationMillis + (durations[statDay] ?: 0L),
                                    chaptersCompleted = currentStat.chaptersCompleted + if (statDay == day) chapterDelta else 0,
                                    sessionsCount = currentStat.sessionsCount + if (statDay == day) sessionDelta else 0,
                                    updatedAtEpochMillis = maxOf(currentStat.updatedAtEpochMillis, readAtEpochMillis),
                                ))
                            }
                        }
                    } else {
                        queue.stats
                    }
                }
                queue.copy(readings = boundedReadings, cursors = nextCursors, stats = nextStats)
            }
        }
        libraryWakeUp.trySend(Unit)
    }

    suspend fun initialize() = mutex.withLock {
        mutable.update { it.copy(saving = true) }
        try {
            val positions = ReaderProgressLimits.normalized(repository.readerPositions.first())
            val guide = guideRepository.readerGuide.first()
            restored = true
            mutable.update { it.copy(initialized = true, positions = positions, guide = guide,
                storageError = false, error = null) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            mutable.update { it.copy(initialized = true, storageError = true, error = "Reader state could not be restored.") }
        } finally { mutable.update { it.copy(saving = false) } }
    }

    fun record(progress: ReaderReadingProgress) {
        if (!lifetime.isActive || !restored) return
        val next = progress.normalized()
        if (!next.isValid()) {
            mutable.update { it.copy(storageError = true, error = "Invalid reader position identifiers.") }
            return
        }
        pending.update { current ->
            // Bound the queue as well as persisted retention. A replacement of one work keeps its newest position.
            (current - next.work + (next.work to next)).entries.sortedByDescending { it.value.updatedAtEpochMillis }
                .take(ReaderProgressLimits.MAX_ENTRIES).associate { it.toPair() }
        }
        debounce?.cancel()
        debounce = scope.launch {
            delay(750)
            if (!mutable.value.storageError) drain()
        }
    }

    fun completeGuide(version: Int = READER_GUIDE_VERSION) {
        if (!lifetime.isActive || !restored || mutable.value.storageError) return
        scope.launch {
            mutex.withLock {
                mutable.update { it.copy(saving = true) }
                try {
                    require(version in 1..1000)
                    withContext(NonCancellable) {
                        guideRepository.completeReaderGuide(version)
                        mutable.update { it.copy(guide = ReaderGuideState(maxOf(it.guide.completedVersion, version)),
                            storageError = false, error = null) }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    mutable.update { it.copy(storageError = true, error = "Reader guide completion could not be saved.") }
                } finally { mutable.update { it.copy(saving = false) } }
            }
        }
    }

    /** Failed writes retain the latest queue; retry must be an explicit host/user action. */
    fun retry() {
        if (!lifetime.isActive) return
        scope.launch {
            initialize()
            if (restored && !mutable.value.storageError) drain()
        }
    }

    /** Replace committed library data only after existing reader writes finish. */
    suspend fun <T> withLibraryReplacement(timestamp: () -> Long, replace: suspend () -> T): T = libraryMutex.withLock {
        withContext(NonCancellable) {
            val startedAt = timestamp()
            check(mediaLibraryEpochMillis(startedAt)) { "Library replacement clock is outside the supported range." }
            val result = replace()
            var cutoff = startedAt
            try {
                val completedAt = timestamp()
                check(mediaLibraryEpochMillis(completedAt)) { "Library replacement clock is outside the supported range." }
                cutoff = maxOf(startedAt, completedAt)
            } finally {
                // The database replacement has committed: obsolete queued data must not undo it,
                // even if reading the completion clock fails afterward.
                libraryQueue.update { queue -> queue.copy(readings = emptyMap(), cursors = emptyMap(), stats = emptyMap(),
                    statsReset = library?.readingStatsReset ?: queue.statsReset,
                    replacementCutoffEpochMillis = maxOf(queue.replacementCutoffEpochMillis, cutoff)) }
            }
            mutable.update { it.copy(libraryWriteError = false) }
            result
        }
    }

    fun flushLibraryWrites() {
        val queue = libraryQueue.value
        if (lifetime.isActive && (queue.readings.isNotEmpty() || queue.stats.isNotEmpty())) {
            scope.launch { drainLibrary() }
        }
    }

    /** Commit one captured reading batch before exporting the app-owned library. */
    suspend fun exportLibraryData(): MediaLibraryExportData? {
        val store = library ?: return null
        currentCoroutineContext().ensureActive()
        return libraryMutex.withLock {
            try {
                libraryQueue.update { it.withStatsReset(store.readingStatsReset) }
                val batch = libraryQueue.value
                for ((key, reading) in batch.readings) {
                    currentCoroutineContext().ensureActive()
                    commitLibraryReading(store, key, reading)
                }
                currentCoroutineContext().ensureActive()
                commitReadingStats(store, batch)
                mutable.update { it.copy(libraryWriteError = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(libraryWriteError = true) }
                throw failure
            }
            currentCoroutineContext().ensureActive()
            // Keep replacement and later reader writes outside the committed snapshot.
            store.exportLibraryData().also { currentCoroutineContext().ensureActive() }
        }
    }

    private suspend fun commitLibraryReading(store: MediaLibraryStore, key: MediaLibraryWorkKey,
        reading: LibraryReading? = libraryQueue.value.readings[key]) {
        if (reading == null) return
        withContext(NonCancellable) {
            store.writeReading(reading.work, reading.position, readAtEpochMillis = reading.position.updatedAtEpochMillis)
            libraryQueue.update { queue ->
                if (queue.readings[key] === reading) queue.copy(readings = queue.readings - key) else queue
            }
        }
    }

    private suspend fun commitReadingStats(store: MediaLibraryStore, captured: LibraryQueue? = null) {
        libraryQueue.update { it.withStatsReset(store.readingStatsReset) }
        val batch = captured ?: libraryQueue.value
        val snapshot = batch.stats
        if (snapshot.isEmpty()) return
        for ((statKey, delta) in snapshot) {
            withContext(NonCancellable) {
                store.recordReadingActivity(
                    day = statKey.first,
                    kind = statKey.second,
                    durationDeltaMillis = delta.durationMillis,
                    chaptersDelta = delta.chaptersCompleted,
                    sessionsDelta = delta.sessionsCount,
                    updatedAtEpochMillis = delta.updatedAtEpochMillis,
                    resetGeneration = batch.statsReset.generation,
                )
                libraryQueue.update { queued ->
                    val queue = queued.withStatsReset(store.readingStatsReset)
                    // A completed old write must never subtract activity accumulated after a clear.
                    if (queue.statsReset.generation != batch.statsReset.generation) return@update queue
                    val current = queue.stats[statKey] ?: return@update queue
                    val remainingDuration = (current.durationMillis - delta.durationMillis).coerceAtLeast(0L)
                    val remainingChapters = (current.chaptersCompleted - delta.chaptersCompleted).coerceAtLeast(0)
                    val remainingSessions = (current.sessionsCount - delta.sessionsCount).coerceAtLeast(0)
                    if (remainingDuration == 0L && remainingChapters == 0 && remainingSessions == 0) {
                        queue.copy(stats = queue.stats - statKey)
                    } else {
                        queue.copy(stats = queue.stats + (statKey to current.copy(
                            durationMillis = remainingDuration,
                            chaptersCompleted = remainingChapters,
                            sessionsCount = remainingSessions,
                        )))
                    }
                }
            }
        }
    }

    private suspend fun drainLibrary(): Boolean {
        val store = library ?: return true
        return libraryMutex.withLock {
            try {
                for (key in libraryQueue.value.readings.keys) commitLibraryReading(store, key)
                commitReadingStats(store)
                mutable.update { it.copy(libraryWriteError = false) }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(libraryWriteError = true) }
                false
            }
        }
    }

    private suspend fun drain(): Boolean = mutex.withLock {
        if (!restored) return@withLock false
        mutable.update { it.copy(saving = true) }
        try {
            while (true) {
                val value = pending.value.values.firstOrNull() ?: break
                withContext(NonCancellable) {
                    repository.saveReaderProgress(value)
                    mutable.update { it.copy(positions = ReaderProgressLimits.save(it.positions, value)) }
                    pending.update { if (it[value.work] == value) it - value.work else it }
                }
            }
            mutable.update { it.copy(storageError = false, error = null) }
            true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            mutable.update { it.copy(storageError = true, error = "Reading position could not be saved.") }
            false
        } finally { mutable.update { it.copy(saving = false) } }
    }

    /** Shutdown drains the last displayed positions before storage closes; failure is not hidden. */
    suspend fun close() = withContext(NonCancellable) {
        libraryQueue.update { it.copy(open = false) }
        lifetime.cancelAndJoin()
        libraryWakeUp.cancel()
        val librarySaved = (libraryQueue.value.readings.isEmpty() && libraryQueue.value.stats.isEmpty()) || drainLibrary()
        val legacySaved = pending.value.isEmpty() || drain()
        mutable.update { it.copy(saving = false) }
        check(librarySaved && legacySaved) { "Reading position could not be saved at shutdown." }
    }

    private companion object {
        const val MAX_ACTIVE_READING_GAP_MS = 120_000L
    }
}
