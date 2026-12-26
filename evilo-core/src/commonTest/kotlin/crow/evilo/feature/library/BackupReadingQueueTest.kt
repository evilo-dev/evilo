package crow.evilo.feature.library

import crow.evilo.feature.reader.ReaderExperienceStore
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BackupReadingQueueTest {
    @Test
    fun exportImmediatelyIncludesQueuedActivityForEveryMediaKindWithoutDebounceOrDuplicates() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.queueReading()
            val works = MediaKind.entries.associateWith { kind ->
                fixture.work.copy(key = fixture.work.key.copy(mediaId = MediaId("plug", kind, "work")))
            }
            for ((kind, work) in works) {
                when (kind) {
                    MediaKind.MANGA -> Unit // queueReading already recorded its two visible pages.
                    MediaKind.NOVEL -> {
                        fixture.reader.recordReading(work, "live", 1000L, textCharacter = 100)
                        fixture.reader.recordReading(work, "live", 2000L, textCharacter = 200)
                    }
                    MediaKind.ANIME, MediaKind.FILM -> {
                        fixture.reader.recordVideo(work, "live", 1000L, 1000L, 10_000L, false)
                        fixture.reader.recordVideo(work, "live", 2000L, 2000L, 10_000L, false)
                    }
                }
            }
            assertEquals(null, fixture.backend.position(fixture.work.key).first())
            val startedAt = testScheduler.currentTime
            val data = fixture.exportData()
            assertEquals(startedAt, testScheduler.currentTime, "Immediate export must not wait for the debounce timer.")
            assertEquals(4, data.positions.size)
            assertEquals(4, data.history.size)
            assertEquals(2, data.positions.getValue(works.getValue(MediaKind.MANGA).key).imageIndex)
            assertEquals(200, data.positions.getValue(works.getValue(MediaKind.NOVEL).key).textCharacter)
            for (kind in listOf(MediaKind.ANIME, MediaKind.FILM)) {
                assertEquals(2000L, data.positions.getValue(works.getValue(kind).key).videoPositionMs)
            }
            assertTrue(data.positions.values.all { it.updatedAtEpochMillis == 2000L })
            assertTrue(data.history.all { it.readAtEpochMillis == 2000L })
            assertEquals(MediaKind.entries.toSet(), data.readingStats.map { it.kind }.toSet())
            assertTrue(data.readingStats.all { it.durationMillis == 1000L && it.sessionsCount == 1 && it.chaptersCompleted == 1 })
            val again = fixture.exportData()
            assertEquals(data.positions, again.positions)
            assertEquals(data.readingStats, again.readingStats, "A second export must not add the same activity again.")
            assertFalse(fixture.reader.state.value.libraryWriteError)
        } finally { fixture.close() }
    }

    @Test
    fun exportWaitsForAnInflightReaderWriteBeforeTakingTheLibrarySnapshot() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) { entered.complete(Unit); release.await() }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
            }
        }
        try {
            fixture.queueReading()
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertTrue(entered.isCompleted)
            val exporting = async { fixture.exportData() }
            runCurrent()
            assertFalse(exporting.isCompleted, "Export must wait for the reader's existing library write.")
            release.complete(Unit)
            val data = exporting.await()
            assertEquals(2000L, data.positions.getValue(fixture.work.key).updatedAtEpochMillis)
            assertEquals(2000L, data.history.single().readAtEpochMillis)
            assertEquals(1000L, data.readingStats.single().durationMillis)
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun exportRejectsFailedQueuedPositionsWithoutReadingAStaleSnapshotAndCanRetry() = runTest {
        var reject = true
        var snapshots = 0
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (reject) error("Export fixture position write failed.")
                    backend.writeReading(work, position, readAtEpochMillis)
                }
                override suspend fun exportLibraryData(): MediaLibraryExportData {
                    snapshots++
                    return backend.exportLibraryData()
                }
            }
        }
        try {
            fixture.queueReading()
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertTrue(fixture.reader.state.value.libraryWriteError)
            val failure = assertFailsWith<IllegalStateException> { fixture.exportData() }
            assertEquals("Export fixture position write failed.", failure.message)
            assertEquals(0, snapshots, "Failed queued writes must prevent a supposedly complete export.")
            assertEquals(null, fixture.backend.position(fixture.work.key).first())
            reject = false
            val data = fixture.exportData()
            assertEquals(2, data.positions.getValue(fixture.work.key).imageIndex)
            assertEquals(1000L, data.readingStats.single().durationMillis)
            assertFalse(fixture.reader.state.value.libraryWriteError)
        } finally { reject = false; fixture.close() }
    }

    @Test
    fun exportRejectsFailedQueuedStatisticsAndRetriesWithoutDuplicatingCommittedPositions() = runTest {
        var reject = true
        var snapshots = 0
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
                    chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) {
                    if (reject) error("Export fixture statistics write failed.")
                    backend.recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)
                }
                override suspend fun exportLibraryData(): MediaLibraryExportData {
                    snapshots++
                    return backend.exportLibraryData()
                }
            }
        }
        try {
            fixture.queueReading()
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertTrue(fixture.reader.state.value.libraryWriteError)
            assertEquals(2, fixture.backend.position(fixture.work.key).first()?.imageIndex)
            val failure = assertFailsWith<IllegalStateException> { fixture.exportData() }
            assertEquals("Export fixture statistics write failed.", failure.message)
            assertEquals(0, snapshots)
            reject = false
            val data = fixture.exportData()
            assertEquals(1000L, data.readingStats.single().durationMillis)
            assertEquals(1000L, fixture.exportData().readingStats.single().durationMillis)
            assertEquals(1, data.history.size)
            assertFalse(fixture.reader.state.value.libraryWriteError)
        } finally { reject = false; fixture.close() }
    }

    @Test
    fun exportCapturesOneBatchAndLeavesActivityReceivedDuringItsWriteForTheNextExport() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) { entered.complete(Unit); release.await() }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
            }
        }
        try {
            fixture.queueReading()
            val exporting = async { fixture.exportData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            fixture.reader.recordReading(fixture.work, "live", 3000L, imageIndex = 3)
            val novel = fixture.work.copy(key = fixture.work.key.copy(mediaId = MediaId("plug", MediaKind.NOVEL, "later")))
            fixture.reader.recordReading(novel, "intro", 2100L, textCharacter = 10)
            fixture.reader.recordReading(novel, "intro", 3100L, textCharacter = 20)
            release.complete(Unit)
            val first = exporting.await()
            assertEquals(setOf(fixture.work.key), first.positions.keys)
            assertEquals(2, first.positions.getValue(fixture.work.key).imageIndex)
            assertEquals(1000L, first.readingStats.single().durationMillis)
            val next = fixture.exportData()
            assertEquals(3, next.positions.getValue(fixture.work.key).imageIndex)
            assertEquals(20, next.positions.getValue(novel.key).textCharacter)
            assertEquals(2000L, next.readingStats.single { it.kind == MediaKind.MANGA }.durationMillis)
            assertEquals(1000L, next.readingStats.single { it.kind == MediaKind.NOVEL }.durationMillis)
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun exportRespectsAStatisticsResetDuringItsWriteWithoutConsumingTheNewGeneration() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) { entered.complete(Unit); release.await() }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
            }
        }
        try {
            fixture.queueReading()
            val exporting = async { fixture.exportData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            fixture.backend.clearReadingStats()
            fixture.nowMillis = 3500L
            fixture.reader.recordReading(fixture.work, "fresh", 3000L, imageIndex = 3)
            release.complete(Unit)
            val first = exporting.await()
            assertTrue(first.readingStats.isEmpty(), "The captured pre-reset statistics must not reappear in the backup.")
            assertEquals(2, first.positions.getValue(fixture.work.key).imageIndex)
            val next = fixture.exportData()
            assertEquals(3, next.positions.getValue(fixture.work.key).imageIndex)
            assertEquals(500L, next.readingStats.single().durationMillis)
            assertEquals(1, next.readingStats.single().sessionsCount)
            assertEquals(1, next.readingStats.single().chaptersCompleted)
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun exportHoldsTheReaderWriteLockUntilTheSnapshotIsTakenBeforeReplacement() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun exportLibraryData(): MediaLibraryExportData {
                    entered.complete(Unit)
                    release.await()
                    return backend.exportLibraryData()
                }
            }
        }
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            val exporting = async { fixture.exportData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            val restoring = async { fixture.service.restore(prepared, BackupRestoreMode.REPLACE) }
            runCurrent()
            assertFalse(restoring.isCompleted, "Replacement must not change the library while its export snapshot is pending.")
            release.complete(Unit)
            val data = exporting.await()
            assertEquals(2, data.positions.getValue(fixture.work.key).imageIndex)
            assertEquals(1000L, data.readingStats.single().durationMillis)
            restoring.await()
            fixture.assertRestored()
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun cancelledExportFinishesItsStartedWriteButDoesNotReadASnapshotOrLoseQueuedStatistics() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var snapshots = 0
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) { entered.complete(Unit); release.await() }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
                override suspend fun exportLibraryData(): MediaLibraryExportData {
                    snapshots++
                    return backend.exportLibraryData()
                }
            }
        }
        try {
            fixture.queueReading()
            val exporting = async { fixture.exportData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            exporting.cancel()
            release.complete(Unit)
            exporting.join()
            assertTrue(exporting.isCancelled)
            assertEquals(0, snapshots)
            assertEquals(2, fixture.backend.position(fixture.work.key).first()?.imageIndex)
            assertTrue(fixture.backend.readingStats().first().isEmpty())
            val data = fixture.exportData()
            assertEquals(1000L, data.readingStats.single().durationMillis)
            assertEquals(1, data.history.size)
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun replacementCannotBeOverwrittenByPendingReadingAfterFlushOrShutdown() = runTest {
        val fixture = Fixture(this)
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            fixture.service.restore(prepared, BackupRestoreMode.REPLACE)
            fixture.reader.flushLibraryWrites()
            runCurrent()
            fixture.assertRestored()
            fixture.reader.close()
            fixture.assertRestored()
        } finally { fixture.close() }
    }

    @Test
    fun replacementWaitsForAnInflightReaderWriteBeforeApplyingTheBackup() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun writeReading(work: MediaLibraryWorkSnapshot, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
                    if (!release.isCompleted) {
                        entered.complete(Unit)
                        release.await()
                    }
                    backend.writeReading(work, position, readAtEpochMillis)
                }
            }
        }
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertTrue(entered.isCompleted)
            val restoring = async { fixture.service.restore(prepared, BackupRestoreMode.REPLACE) }
            runCurrent()
            assertFalse(restoring.isCompleted, "Replacement must serialize with the existing reader write.")
            release.complete(Unit)
            restoring.await()
            fixture.reader.flushLibraryWrites()
            runCurrent()
            fixture.assertRestored()
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun activityCollectedDuringReplacementAndItsLateSamplesCannotOverwriteTheBackup() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun importLibraryData(data: MediaLibraryExportData, mode: BackupRestoreMode): MediaLibraryImportResult {
                    entered.complete(Unit)
                    release.await()
                    return backend.importLibraryData(data, mode)
                }
            }
        }
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            val restoring = async { fixture.service.restore(prepared, BackupRestoreMode.REPLACE) }
            runCurrent()
            assertTrue(entered.isCompleted)
            fixture.reader.recordReading(fixture.work, "during", 2600L, imageIndex = 8)
            fixture.reader.flushLibraryWrites()
            fixture.nowMillis = 2800L
            release.complete(Unit)
            restoring.await()
            runCurrent()
            fixture.assertRestored()
            fixture.reader.recordReading(fixture.work, "late-during", 2700L, imageIndex = 9)
            fixture.reader.flushLibraryWrites()
            runCurrent()
            fixture.assertRestored()
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun failedReplacementRetainsPendingReadingAndStatistics() = runTest {
        val fixture = Fixture(this) { backend ->
            object : MediaLibraryStore by backend {
                override suspend fun importLibraryData(data: MediaLibraryExportData, mode: BackupRestoreMode): MediaLibraryImportResult =
                    error("Backup fixture replacement was rejected.")
            }
        }
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            assertFailsWith<IllegalStateException> { fixture.service.restore(prepared, BackupRestoreMode.REPLACE) }
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertEquals("live", fixture.backend.position(fixture.work.key).first()?.chapterId)
            assertEquals(2000L, fixture.backend.position(fixture.work.key).first()?.updatedAtEpochMillis)
            assertEquals(1000L, fixture.backend.readingStats().first().single().durationMillis)
        } finally { fixture.close() }
    }

    @Test
    fun mergeKeepsPendingNewerReadingInsteadOfDiscardingLocalActivity() = runTest {
        val fixture = Fixture(this)
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            fixture.service.restore(prepared, BackupRestoreMode.MERGE)
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertEquals("live", fixture.backend.position(fixture.work.key).first()?.chapterId)
            assertEquals(2000L, fixture.backend.history().first().single().readAtEpochMillis)
            assertEquals(1000L, fixture.backend.readingStats().first().single { it.day != BACKUP_DAY }.durationMillis)
        } finally { fixture.close() }
    }

    @Test
    fun replacementRejectsLateOldSamplesButAllowsFreshReadingAfterTheCutoff() = runTest {
        val fixture = Fixture(this)
        try {
            val prepared = fixture.backup()
            fixture.queueReading()
            fixture.service.restore(prepared, BackupRestoreMode.REPLACE)
            fixture.reader.recordReading(fixture.work, "late", 2200L, imageIndex = 9)
            fixture.reader.flushLibraryWrites()
            runCurrent()
            fixture.assertRestored()
            fixture.reader.recordReading(fixture.work, "fresh", 3000L, imageIndex = 3)
            fixture.reader.flushLibraryWrites()
            runCurrent()
            assertEquals("fresh", fixture.backend.position(fixture.work.key).first()?.chapterId)
            assertEquals(3, fixture.backend.position(fixture.work.key).first()?.imageIndex)
            val fresh = fixture.backend.readingStats().first().single { it.day != BACKUP_DAY }
            assertEquals(0L, fresh.durationMillis)
            assertEquals(1, fresh.chaptersCompleted)
            assertEquals(1, fresh.sessionsCount)
            assertEquals(100L, fixture.backend.readingStats().first().single { it.day == BACKUP_DAY }.durationMillis)
        } finally { fixture.close() }
    }

    private class Fixture(scope: CoroutineScope, wrap: (MemoryMediaLibraryStore) -> MediaLibraryStore = { it }) {
        var nowMillis = 2500L
        private val clock = object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(nowMillis)
        }
        val backend = MemoryMediaLibraryStore(clock)
        private val library = wrap(backend)
        val work = MediaLibraryWorkSnapshot(MediaLibraryWorkKey("src", MediaId("plug", MediaKind.MANGA, "work"), "a".repeat(64)), "Live Work")
        private val restored = MediaLibraryPosition("restored", imageIndex = 7, updatedAtEpochMillis = 500L)
        private val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        private val settings = ReaderSettingsStore(preferences, scope)
        private val histories = SearchHistoryStore(preferences, scope)
        val reader = ReaderExperienceStore(preferences, scope, library = library)
        val service = MediaLibraryBackupService(library, preferences, settings, histories, clock, experienceStore = reader)

        suspend fun backup(): PreparedLibraryBackup {
            val source = MemoryMediaLibraryStore(clock)
            source.writeReading(work.copy(title = "Restored Work"), restored)
            source.recordReadingActivity(BACKUP_DAY, MediaKind.MANGA, 100L, chaptersDelta = 1, sessionsDelta = 1, updatedAtEpochMillis = 500L)
            val exporter = MediaLibraryBackupService(source, preferences, settings, histories, clock)
            return service.prepareImport(exporter.exportJson())
        }

        suspend fun exportData(): MediaLibraryExportData = service.prepareImport(service.exportJson()).data

        fun queueReading() {
            reader.recordReading(work, "live", 1000L, imageIndex = 1)
            reader.recordReading(work, "live", 2000L, imageIndex = 2)
        }

        suspend fun assertRestored() {
            assertEquals(restored, backend.position(work.key).first(), "Old queued positions must not replace backup positions.")
            assertEquals(500L, backend.history().first().single().readAtEpochMillis)
            assertEquals(100L, backend.readingStats().first().single().durationMillis, "Old reader statistics must not recreate or alter backup statistics.")
        }

        suspend fun close() {
            reader.close()
            settings.close()
            histories.close()
        }
    }

    private companion object {
        const val BACKUP_DAY = "2026-12-01"
    }
}
