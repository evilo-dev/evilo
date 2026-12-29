@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderExperienceStoreTest {
    private class Repository : ReaderReadingProgressRepository, ReaderGuideRepository {
        override val readerPositions = MutableStateFlow<List<ReaderReadingProgress>>(emptyList())
        override val readerGuide = MutableStateFlow(ReaderGuideState())
        var fail = false
        var writes = 0
        override suspend fun saveReaderProgress(progress: ReaderReadingProgress) {
            if (fail) error("https://private.example/chapter?token=secret")
            writes++
            readerPositions.value = ReaderProgressLimits.save(readerPositions.value, progress)
        }
        override suspend fun completeReaderGuide(version: Int) {
            if (fail) error("https://private.example/chapter?token=secret")
            readerGuide.value = ReaderGuideState(version)
        }
    }
    private fun progress(character: Int) = ReaderReadingProgress(ReaderWorkKey("source", "plugin", "work"),
        "chapter", character, updatedAtEpochMillis = character.toLong())

    @Test
    fun movementCoalescesAndShutdownDrainsLastPendingPosition() = runTest {
        val repository = Repository()
        val store = ReaderExperienceStore(repository, this)
        store.initialize()
        store.record(progress(1))
        store.record(progress(2))
        runCurrent()
        assertEquals(0, repository.writes)
        advanceTimeBy(750)
        runCurrent()
        assertEquals(1, repository.writes)
        assertEquals(2, store.state.value.positions.single().textCharacter)
        store.record(progress(3))
        store.close()
        assertEquals(3, repository.readerPositions.value.single().textCharacter)
        assertFalse(store.state.value.saving)
    }

    @Test
    fun libraryReadsCoalesceByVerifiedKeyAndShutdownDrainsTheLastViewport() = runTest {
        val repository = Repository()
        val library = MemoryMediaLibraryStore()
        val writes = mutableListOf<Long?>()
        val countedLibrary = object : MediaLibraryStore by library {
            override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                writes += readAtEpochMillis
                library.writeReading(work, position, readAtEpochMillis)
            }
        }
        val store = ReaderExperienceStore(repository, this, guideRepository = repository, library = countedLibrary)
        val manga = libraryWork(MediaKind.MANGA)
        try {
            store.initialize()
            store.recordReading(manga, "chapter", 100L, imageIndex = 2, offset = 11)
            store.recordReading(manga, "chapter", 101L, imageIndex = 3, offset = 19)
            store.recordReading(manga, "chapter", 99L, imageIndex = 1)
            runCurrent()
            assertTrue(library.history().first().isEmpty())
            advanceTimeBy(750)
            runCurrent()
            assertEquals(listOf<Long?>(101L), writes)
            assertEquals(MediaLibraryPosition("chapter", imageIndex = 3, offset = 19, updatedAtEpochMillis = 101L),
                library.position(manga.key).first())

            val otherPublisher = manga.copy(key = manga.key.copy(publisherId = "b".repeat(64)))
            store.recordReading(manga, "next", 102L, imageIndex = 5, offset = 61)
            store.recordReading(otherPublisher, "other", 103L, imageIndex = 1)
            assertEquals("next", store.loadLibraryPosition(manga.key)?.chapterId)
            assertNull(library.position(otherPublisher.key).first())
            store.close()
            assertEquals(listOf<Long?>(101L, 102L, 103L), writes)
            assertEquals(61, library.position(manga.key).first()?.offset)
            assertEquals("other", library.position(otherPublisher.key).first()?.chapterId)
            assertEquals(0, repository.writes)
        } finally { store.close() }
    }

    @Test
    fun continuousMovementCheckpointsThenSavesTheFinalQuietViewport() = runTest {
        val repository = Repository()
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(repository, this, guideRepository = repository, library = library)
        val work = libraryWork(MediaKind.NOVEL)
        try {
            store.initialize()
            repeat(20) { index ->
                store.recordReading(work, "chapter", 100L + index, textCharacter = index)
                advanceTimeBy(500)
                runCurrent()
                val expected = when (index) {
                    in 0..8 -> null
                    in 9..18 -> 9
                    else -> 19
                }
                assertEquals(expected, library.position(work.key).first()?.textCharacter)
            }
            store.recordReading(work, "chapter", 120L, textCharacter = 20)
            advanceTimeBy(750)
            runCurrent()
            assertEquals(20, library.position(work.key).first()?.textCharacter)
        } finally { store.close() }
    }

    @Test
    fun backgroundFlushPersistsLatestOffsetBeforeDebounceAndAllowsResume() = runTest {
        val repository = Repository()
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(repository, this, guideRepository = repository, library = library)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.initialize()
            store.recordReading(work, "first", 100L, imageIndex = 99, offset = 421)
            store.flushLibraryWrites()
            store.flushLibraryWrites()
            runCurrent()
            assertEquals(421, library.position(work.key).first()?.offset)
            store.recordReading(work, "next", 101L, imageIndex = 0)
            assertEquals("next", store.loadLibraryPosition(work.key)?.chapterId)
            advanceTimeBy(5000)
            runCurrent()
            assertEquals("next", library.position(work.key).first()?.chapterId)
        } finally { store.close() }
    }

    @Test
    fun libraryNeverUsesLegacyPositionsAndCommitsOnlySuppliedReadingCoordinates() = runTest {
        val repository = Repository().also { it.readerPositions.value = listOf(progress(44)) }
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(repository, this, library = library)
        val novel = libraryWork(MediaKind.NOVEL)
        try {
            store.initialize()
            assertEquals(listOf(progress(44)), store.state.value.positions)
            assertNull(store.loadLibraryPosition(novel.key))
            store.recordReading(null, "chapter", 100L, textCharacter = 2)
            store.recordReading(novel, "chapter", 100L, imageIndex = 2)
            store.recordReading(libraryWork(MediaKind.MANGA), "chapter", 100L, textCharacter = 2)
            store.recordReading(libraryWork(MediaKind.FILM), "chapter", 100L, imageIndex = 2)
            store.recordReading(novel, "https://provider.invalid/chapter", 100L, textCharacter = 2)
            runCurrent()
            advanceTimeBy(750)
            runCurrent()
            assertTrue(library.history().first().isEmpty())

            val utf16Offset = "字🌙".length
            store.recordReading(novel, "chapter", 101L, textCharacter = utf16Offset)
            store.close()
            val entry = library.history().first().single()
            assertEquals(novel.key, entry.work.key)
            assertEquals(101L, entry.readAtEpochMillis)
            assertEquals(MediaLibraryPosition("chapter", textCharacter = utf16Offset, updatedAtEpochMillis = 101L), entry.position)
            assertEquals(listOf(progress(44)), repository.readerPositions.value)
        } finally { store.close() }
    }

    @Test
    fun delayedLibraryWriteKeepsTheViewportTimestampAfterHistoryDeletion() = runTest {
        val library = MemoryMediaLibraryStore(object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(100L)
        })
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val manga = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(manga, "chapter", 99L, imageIndex = 4, offset = 51)
            library.removeHistory(manga.key)
            store.close()
            assertEquals(4, library.position(manga.key).first()?.imageIndex)
            assertTrue(library.history().first().isEmpty())
        } finally { store.close() }
    }

    @Test
    fun videoProgressSurvivesQuickReopenAndRejectsOlderSamples() = runTest {
        val repository = Repository()
        val store = ReaderExperienceStore(repository, this, guideRepository = repository, library = MemoryMediaLibraryStore())
        try {
            store.initialize()
            val video = libraryWork(MediaKind.ANIME)
            val book = libraryWork(MediaKind.NOVEL)
            store.recordVideo(book, "episode", 100L, 1000L, 0L, false)
            assertNull(store.loadLibraryPosition(book.key))
            store.recordVideo(video, "episode", 101L, 1200L, 0L, false)
            store.recordVideo(video, "episode", 100L, 1000L, 0L, false)
            assertEquals(1200L, store.loadLibraryPosition(video.key)?.videoPositionMs)
            store.recordVideo(video, "episode", 102L, 1980L, 2000L, true)
            val position = store.loadLibraryPosition(video.key)
            assertEquals(true, position?.videoCompleted)
            assertEquals(2000L, position?.videoPositionMs)
        } finally { store.close() }
    }

    @Test
    fun replayAtZeroSurvivesFlushAndLateProgressFromThePreviousPlayback() = runTest {
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(Repository(), this, library = library)
        try {
            val video = libraryWork(MediaKind.ANIME)
            store.recordVideo(video, "episode", 100L, 2_000L, 2_000L, true)
            store.flushLibraryWrites()
            runCurrent()
            assertEquals(true, library.position(video.key).first()?.videoCompleted)

            store.recordVideo(video, "episode", 200L, 0L, 2_000L, false)
            store.recordVideo(video, "episode", 150L, 1_900L, 2_000L, false)
            assertEquals(0L, store.loadLibraryPosition(video.key)?.videoPositionMs)
            store.flushLibraryWrites()
            runCurrent()
            val saved = library.position(video.key).first()
            assertEquals(0L, saved?.videoPositionMs)
            assertEquals(false, saved?.videoCompleted)
        } finally { store.close() }
    }

    @Test
    fun clearingStatsBeforeFlushDoesNotRestoreQueuedActivityOrDeleteReadingPositions() = runTest {
        val clock = StatsClock(2500L)
        val library = MemoryMediaLibraryStore(clock)
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(work, "chapter", 1000L, imageIndex = 1)
            store.recordReading(work, "chapter", 2000L, imageIndex = 2)
            library.clearReadingStats()
            store.flushLibraryWrites()
            runCurrent()
            val stats = library.readingStats().first()
            assertTrue(stats.isEmpty(), "Pre-clear pending activity was written back: $stats")
            assertEquals(2, library.position(work.key).first()?.imageIndex)
            assertEquals(2000L, library.history().first().single().readAtEpochMillis)
        } finally { store.close() }
        assertTrue(library.readingStats().first().isEmpty())
    }

    @Test
    fun clearingStatsBeforeShutdownDiscardsQueuedStatsButStillSavesTheLastViewport() = runTest {
        val library = MemoryMediaLibraryStore(StatsClock(2500L))
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val work = libraryWork(MediaKind.NOVEL)
        try {
            store.recordReading(work, "chapter", 1000L, textCharacter = 1)
            store.recordReading(work, "chapter", 2000L, textCharacter = 20)
            library.clearReadingStats()
            store.close()
            assertTrue(library.readingStats().first().isEmpty(), "Shutdown must not resurrect pre-clear statistics.")
            assertEquals(20, library.position(work.key).first()?.textCharacter)
            assertEquals(2000L, library.history().first().single().readAtEpochMillis)
        } finally { store.close() }
    }

    @Test
    fun clearingStatsDropsFailedDeltasAndRestartsSessionChapterAndDurationCounts() = runTest {
        val clock = StatsClock(2500L)
        val library = MemoryMediaLibraryStore(clock)
        var failStats = true
        val failing = object : MediaLibraryStore by library {
            override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
                chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) {
                if (failStats) error("Stats fixture write failed.")
                library.recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)
            }
        }
        val store = ReaderExperienceStore(Repository(), this, library = failing)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(work, "chapter", 1000L, imageIndex = 1)
            store.recordReading(work, "chapter", 2000L, imageIndex = 2)
            store.flushLibraryWrites()
            runCurrent()
            assertTrue(store.state.value.libraryWriteError)
            library.clearReadingStats()
            failStats = false
            store.flushLibraryWrites()
            runCurrent()
            assertTrue(library.readingStats().first().isEmpty(), "Retried pre-clear activity must be discarded.")
            assertFalse(store.state.value.libraryWriteError)
            store.recordReading(work, "chapter", 3000L, imageIndex = 3)
            store.flushLibraryWrites()
            runCurrent()
            val stats = library.readingStats().first().single()
            assertEquals(500L, stats.durationMillis, "Only time since the clear at 2500ms may be counted.")
            assertEquals(1, stats.chaptersCompleted)
            assertEquals(1, stats.sessionsCount)
            assertEquals(3, library.position(work.key).first()?.imageIndex)
        } finally { failStats = false; store.close() }
    }

    @Test
    fun anInflightPreClearWriteCannotRestoreOldStatsOrConsumeNewQueuedActivity() = runTest {
        val library = MemoryMediaLibraryStore(StatsClock(2500L))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayed = object : MediaLibraryStore by library {
            override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
                chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) {
                if (!release.isCompleted) {
                    entered.complete(Unit)
                    release.await()
                }
                library.recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)
            }
        }
        val store = ReaderExperienceStore(Repository(), this, library = delayed)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(work, "chapter", 1000L, imageIndex = 1)
            store.recordReading(work, "chapter", 2000L, imageIndex = 2)
            store.flushLibraryWrites()
            runCurrent()
            assertTrue(entered.isCompleted, "The old write must be in flight before clearing.")
            library.clearReadingStats()
            store.recordReading(work, "chapter", 3000L, imageIndex = 3)
            store.flushLibraryWrites()
            release.complete(Unit)
            runCurrent()
            val stats = library.readingStats().first().single()
            assertEquals(500L, stats.durationMillis, "An old completion must neither restore old time nor subtract the new delta.")
            assertEquals(1, stats.chaptersCompleted)
            assertEquals(1, stats.sessionsCount)
            assertEquals(3, library.position(work.key).first()?.imageIndex)
        } finally { release.complete(Unit); store.close() }
    }

    @Test
    fun clearingStatsDoesNotChargeIdleTimeBeforeTheNextReadingSession() = runTest {
        val library = MemoryMediaLibraryStore(StatsClock(200_000L))
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(work, "chapter", 1000L, imageIndex = 1)
            library.clearReadingStats()
            store.recordReading(work, "chapter", 200_100L, imageIndex = 2)
            store.flushLibraryWrites()
            runCurrent()
            val stats = library.readingStats().first().single()
            assertEquals(0L, stats.durationMillis)
            assertEquals(1, stats.chaptersCompleted)
            assertEquals(1, stats.sessionsCount)
        } finally { store.close() }
    }

    @Test
    fun repeatedStatsClearsResetAllMediaKindsWithoutDeletingTheirPositions() = runTest {
        val clock = StatsClock(2500L)
        val library = MemoryMediaLibraryStore(clock)
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val manga = libraryWork(MediaKind.MANGA)
        val novel = libraryWork(MediaKind.NOVEL)
        try {
            store.recordReading(manga, "manga", 1000L, imageIndex = 1)
            store.recordReading(novel, "novel", 1100L, textCharacter = 1)
            library.clearReadingStats()
            store.recordReading(manga, "manga", 3000L, imageIndex = 2)
            store.recordReading(novel, "novel", 3000L, textCharacter = 2)
            store.flushLibraryWrites()
            runCurrent()
            val first = library.readingStats().first()
            assertEquals(setOf(MediaKind.MANGA, MediaKind.NOVEL), first.map { it.kind }.toSet())
            assertTrue(first.all { it.durationMillis == 500L && it.chaptersCompleted == 1 && it.sessionsCount == 1 })
            clock.millis = 3500L
            library.clearReadingStats()
            store.recordReading(manga, "manga", 4000L, imageIndex = 3)
            store.flushLibraryWrites()
            runCurrent()
            val second = library.readingStats().first().single()
            assertEquals(MediaKind.MANGA, second.kind)
            assertEquals(500L, second.durationMillis)
            assertEquals(1, second.sessionsCount)
            assertEquals(2, library.position(novel.key).first()?.textCharacter)
            assertEquals(2, library.history().first().size)
        } finally { store.close() }
    }

    @Test
    fun lateSamplesAtOrBeforeTheStatsClearSavePositionsWithoutRecreatingStatistics() = runTest {
        val library = MemoryMediaLibraryStore(StatsClock(200_000L))
        val store = ReaderExperienceStore(Repository(), this, library = library)
        val work = libraryWork(MediaKind.MANGA)
        try {
            store.recordReading(work, "chapter", 1000L, imageIndex = 1)
            library.clearReadingStats()
            store.recordReading(work, "chapter", 1500L, imageIndex = 2)
            store.recordReading(work, "chapter", 200_000L, imageIndex = 3)
            store.flushLibraryWrites()
            runCurrent()
            assertTrue(library.readingStats().first().isEmpty())
            assertEquals(3, library.position(work.key).first()?.imageIndex)
            assertEquals(200_000L, library.history().first().single().readAtEpochMillis)
        } finally { store.close() }
    }

    private class StatsClock(var millis: Long) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    private fun libraryWork(kind: MediaKind) = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("source", MediaId("plugin", kind, "work"), "a".repeat(64)), "Work",
    )

    @Test
    fun failedPersistenceDoesNotPublishSavedProgressOrCompletionAndRetryKeepsLatestQueue() = runTest {
        val repository = Repository()
        val store = ReaderExperienceStore(repository, this)
        try {
            store.initialize()
            repository.fail = true
            store.record(progress(1))
            advanceTimeBy(750)
            runCurrent()
            assertTrue(store.state.value.storageError)
            assertTrue(store.state.value.positions.isEmpty())
            assertFalse(store.state.value.error.orEmpty().contains("secret"))
            store.record(progress(2))
            repository.fail = false
            store.retry()
            runCurrent()
            assertEquals(2, store.state.value.positions.single().textCharacter)
            repository.fail = true
            store.completeGuide()
            runCurrent()
            assertTrue(store.state.value.guide.needsGuide())
            repository.fail = false
            store.retry()
            runCurrent()
            store.completeGuide()
            runCurrent()
            assertFalse(store.state.value.guide.needsGuide())
        } finally { repository.fail = false; store.close() }
    }

    @Test
    fun failedRestoreDoesNotWriteDefaults() = runTest {
        var writes = 0
        val repository = object : ReaderReadingProgressRepository, ReaderGuideRepository {
            override val readerPositions: Flow<List<ReaderReadingProgress>> = flow { error("Storage read failed") }
            override val readerGuide = MutableStateFlow(ReaderGuideState())
            override suspend fun saveReaderProgress(progress: ReaderReadingProgress) { writes++ }
            override suspend fun completeReaderGuide(version: Int) { writes++ }
        }
        val store = ReaderExperienceStore(repository, this)
        store.initialize()
        store.record(progress(1))
        store.completeGuide()
        runCurrent()
        assertEquals(0, writes)
        assertTrue(store.state.value.storageError)
        store.close()
    }
}
