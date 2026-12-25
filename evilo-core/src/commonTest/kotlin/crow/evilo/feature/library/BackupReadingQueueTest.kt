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
