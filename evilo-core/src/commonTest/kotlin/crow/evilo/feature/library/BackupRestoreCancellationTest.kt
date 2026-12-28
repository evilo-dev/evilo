package crow.evilo.feature.library

import androidx.datastore.core.DataStore
import crow.evilo.appearance.ThemePreset
import crow.evilo.feature.reader.ImageSettings
import crow.evilo.feature.reader.ReaderDirection
import crow.evilo.feature.reader.ReaderExperienceStore
import crow.evilo.feature.reader.ReaderFit
import crow.evilo.feature.reader.ReaderGuideState
import crow.evilo.feature.reader.ReaderLayout
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ReaderWorkKey
import crow.evilo.feature.reader.ReaderWorkOverride
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.PluginValues
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BackupRestoreCancellationTest {
    @Test
    fun cancellingReplacementAfterLibraryCommitFinishesPreferencesWithoutReportingSuccess() = runTest {
        assertCancelledRestoreCompletes(BackupRestoreMode.REPLACE)
    }

    @Test
    fun cancellingMergeAfterLibraryCommitFinishesPreferencesWithoutLosingLocalEntries() = runTest {
        assertCancelledRestoreCompletes(BackupRestoreMode.MERGE)
    }

    private suspend fun TestScope.assertCancelledRestoreCompletes(mode: BackupRestoreMode) {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            val prepared = fixture.backup()
            fixture.data.blockOverrides = true
            var reportedCompletion = false
            val restoring = async {
                fixture.service.restore(prepared, mode)
                reportedCompletion = true
            }
            runCurrent()
            assertTrue(fixture.data.entered.isCompleted)
            fixture.assertLibraryImported()
            restoring.cancel()
            runCurrent()
            fixture.data.release.complete(Unit)
            restoring.join()
            assertTrue(restoring.isCancelled, "Finishing an accepted commit must not disguise caller cancellation as success.")
            assertFalse(reportedCompletion)
            fixture.assertPreferencesRestored(mode)
            fixture.assertControllersRestored(mode)
            assertEquals(1, fixture.data.updates, "Reader settings, work overrides and search history must share one preference transaction.")
        } finally { fixture.close() }
    }

    @Test
    fun restorePublishesAllReaderPreferencesTogetherAndWaitsForControllerReloads() = runTest {
        for (mode in BackupRestoreMode.entries) {
            val fixture = Fixture(this)
            try {
                fixture.initialize()
                val prepared = fixture.backup()
                fixture.data.blockOverrides = true
                val restoring = async { fixture.service.restore(prepared, mode) }
                runCurrent()
                assertTrue(fixture.data.entered.isCompleted)
                assertEquals(fixture.local, fixture.data.data.first(),
                    "A blocked preference transaction must not publish a new global setting alongside old overrides/history.")
                fixture.data.release.complete(Unit)
                val summary = restoring.await()
                assertTrue(summary.readerSettingsRestored)
                assertEquals(1, summary.workOverridesRestored)
                assertEquals(1, summary.searchHistoriesRestored)
                fixture.assertPreferencesRestored(mode)
                fixture.assertControllersRestored(mode)
                assertEquals(1, fixture.data.updates)
            } finally { fixture.close() }
        }
    }

    @Test
    fun aCallerAlreadyCancelledBeforeRestoreDoesNotModifyLibraryOrPreferences() = runTest {
        for (mode in BackupRestoreMode.entries) {
            val fixture = Fixture(this)
            try {
                fixture.initialize()
                val prepared = fixture.backup()
                var cancellationObserved = false
                val restoring = launch(start = CoroutineStart.UNDISPATCHED) {
                    currentCoroutineContext().cancel()
                    try { fixture.service.restore(prepared, mode) }
                    catch (_: CancellationException) { cancellationObserved = true }
                }
                restoring.join()
                assertTrue(cancellationObserved)
                assertEquals(0, fixture.data.updates)
                assertEquals(fixture.localPosition, fixture.library.position(fixture.work.key).first())
                assertEquals(fixture.local, fixture.data.data.first())
                assertEquals(fixture.local.readerSettings, fixture.settings.state.value.settings)
            } finally { fixture.close() }
        }
    }

    @Test
    fun failedPreferenceTransactionDoesNotPublishOnlySomeBackupPreferences() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            val prepared = fixture.backup()
            fixture.data.failOverrides = true
            val failure = assertFailsWith<IllegalStateException> {
                fixture.service.restore(prepared, BackupRestoreMode.REPLACE)
            }
            assertEquals(fixture.data.failure.message, failure.message)
            assertTrue(generateSequence<Throwable>(failure) { it.cause }.any { it === fixture.data.failure },
                "Coroutine stack-trace recovery may copy the exception, but must retain the original cause.")
            assertEquals(fixture.local, fixture.data.data.first())
            assertEquals(1, fixture.data.updates)
            // Room/library and DataStore are separate stores: an actual storage failure
            // still propagates after the library import, without claiming cross-store rollback.
            fixture.assertLibraryImported()
        } finally { fixture.close() }
    }

    @Test
    fun mergingEmptyOverrideAndHistoryListsPreservesExistingLocalPreferences() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            val summary = fixture.service.restore(fixture.backup(emptyLists = true), BackupRestoreMode.MERGE)
            assertEquals(0, summary.workOverridesRestored)
            assertEquals(0, summary.searchHistoriesRestored)
            assertEquals(fixture.local.copy(
                readerSettings = fixture.backupSettings,
                themeMode = crow.evilo.appearance.ThemeMode.SYSTEM,
                themePreset = crow.evilo.appearance.ThemePreset.TEAL,
                customThemeColors = crow.evilo.appearance.CustomThemeColors(),
                pageTransition = crow.evilo.appearance.PageTransitionStyle.SLIDE_FADE,
                motionPace = crow.evilo.appearance.MotionPace.STANDARD,
                themeReveal = true,
                imageSettings = ImageSettings(),
            ), fixture.data.data.first())
            assertEquals(fixture.backupSettings, fixture.settings.state.value.settings)
            assertEquals(fixture.local.readerWorkOverrides, fixture.settings.state.value.workOverrides)
            assertEquals(fixture.local.searchHistories.associate { it.scope to it.queries }, fixture.histories.entries.value)
            assertEquals(1, fixture.data.updates)
        } finally { fixture.close() }
    }

    private class GatedDataStore(initial: EviloPreferences) : DataStore<EviloPreferences> {
        private val delegate = MemoryDataStore(initial)
        override val data = delegate.data
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val failure = IllegalStateException("Fixture preference transaction failed.")
        var blockOverrides = false
        var failOverrides = false
        var updates = 0
        override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
            updates++
            return delegate.updateData { current ->
                val next = transform(current)
                if (next.readerWorkOverrides != current.readerWorkOverrides) {
                    if (blockOverrides) { entered.complete(Unit); release.await() }
                    if (failOverrides) throw failure
                }
                next
            }
        }
    }

    private class Fixture(scope: TestScope) {
        private val clock = object : Clock { override fun now(): Instant = Instant.fromEpochMilliseconds(10_000L) }
        val work = MediaLibraryWorkSnapshot(MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "work"), "a".repeat(64)), "Local Work")
        private val readerWork = ReaderWorkKey("source", "plugin", "work")
        private val otherWork = ReaderWorkKey("source", "plugin", "local-only")
        val localPosition = MediaLibraryPosition("local", imageIndex = 0, updatedAtEpochMillis = 400L)
        private val backupPosition = MediaLibraryPosition("backup", imageIndex = 7, updatedAtEpochMillis = 500L)
        val backupSettings = ReaderSettings(layout = ReaderLayout.PAGED, direction = ReaderDirection.RIGHT_TO_LEFT, textSizeSp = 23, brightnessPercent = 65)
        private val backupOverrides = listOf(ReaderWorkOverride(readerWork, ReaderLayout.PAGED, ReaderDirection.RIGHT_TO_LEFT, ReaderFit.PAGE))
        private val backupHistories = listOf(SearchHistory(SearchHistoryScope.GlobalMedia, listOf("backup", "shared")))
        private val backupBase = EviloPreferences(
            readerSettings = backupSettings,
            readerWorkOverrides = backupOverrides,
            searchHistories = backupHistories,
        )
        val local = EviloPreferences(
            selectedKind = MediaKind.FILM, showNsfw = true, mergeDuplicatePlugins = false,
            pluginValues = mapOf("fixture-plugin" to PluginValues(7L, mapOf("keep" to "local-value"))),
            themePreset = ThemePreset.ROSE, imageSettings = ImageSettings(memoryCacheMiB = 16), readerGuide = ReaderGuideState(3),
            readerSettings = ReaderSettings(textSizeSp = 17),
            readerWorkOverrides = listOf(ReaderWorkOverride(readerWork, ReaderLayout.CONTINUOUS, ReaderDirection.VERTICAL, ReaderFit.WIDTH),
                ReaderWorkOverride(otherWork, fit = ReaderFit.PAGE)),
            searchHistories = listOf(SearchHistory(SearchHistoryScope.GlobalMedia, listOf("local", "Shared")),
                SearchHistory(SearchHistoryScope.Settings, listOf("appearance"))),
        )
        val data = GatedDataStore(local)
        private val preferences = EviloPreferencesRepository(data)
        val library = MemoryMediaLibraryStore(clock)
        val settings = ReaderSettingsStore(preferences, scope)
        val histories = SearchHistoryStore(preferences, scope)
        private val reader = ReaderExperienceStore(preferences, scope, library = library)
        val service = MediaLibraryBackupService(library, preferences, settings, histories, clock, experienceStore = reader)

        suspend fun initialize() {
            library.writeReading(work, localPosition)
            settings.initialize()
            histories.initialize()
        }
        suspend fun backup(emptyLists: Boolean = false): PreparedLibraryBackup {
            val source = MemoryMediaLibraryStore(clock)
            source.writeReading(work.copy(title = "Backup Work"), backupPosition)
            val backupPreferences = EviloPreferencesRepository(MemoryDataStore(backupBase.copy(
                readerWorkOverrides = if (emptyLists) emptyList() else backupOverrides,
                searchHistories = if (emptyLists) emptyList() else backupHistories,
            )))
            return service.prepareImport(MediaLibraryBackupService(source, backupPreferences, settings, histories, clock).exportJson())
        }
        private fun expectedOverrides(mode: BackupRestoreMode) = if (mode == BackupRestoreMode.REPLACE) backupOverrides
            else backupOverrides + local.readerWorkOverrides.filterNot { it.work == readerWork }
        private fun expectedHistories(mode: BackupRestoreMode) = if (mode == BackupRestoreMode.REPLACE) backupHistories
            else listOf(SearchHistory(SearchHistoryScope.GlobalMedia, listOf("local", "Shared", "backup"))) +
                local.searchHistories.filterNot { it.scope == SearchHistoryScope.GlobalMedia }
        private fun expected(mode: BackupRestoreMode, emptyLists: Boolean = false) = local.copy(
            readerSettings = backupSettings,
            readerWorkOverrides = expectedOverrides(mode),
            searchHistories = expectedHistories(mode),
            themeMode = backupBase.themeMode,
            themePreset = backupBase.themePreset,
            customThemeColors = backupBase.customThemeColors,
            pageTransition = backupBase.pageTransition,
            motionPace = backupBase.motionPace,
            themeReveal = backupBase.themeReveal,
            imageSettings = backupBase.imageSettings,
            catalogDisplaySettings = backupBase.catalogDisplaySettings,
            catalogDisplayOverrides = backupBase.catalogDisplayOverrides,
        )
        suspend fun assertPreferencesRestored(mode: BackupRestoreMode) {
            assertEquals(expected(mode), data.data.first(),
                "Only backup preference fields may change; unrelated settings and plugin KV must survive.")
        }
        fun assertControllersRestored(mode: BackupRestoreMode) {
            assertTrue(settings.state.value.initialized)
            assertEquals(backupSettings, settings.state.value.settings)
            assertEquals(expectedOverrides(mode), settings.state.value.workOverrides)
            assertEquals(expectedHistories(mode).associate { it.scope to it.queries }, histories.entries.value)
        }
        suspend fun assertLibraryImported() {
            assertEquals(backupPosition, library.position(work.key).first())
            assertEquals("Backup Work", library.history().first().single().work.title)
        }
        suspend fun close() {
            data.release.complete(Unit)
            reader.close()
            settings.close()
            histories.close()
        }
    }
}
