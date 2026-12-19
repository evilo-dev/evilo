@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderTtsAndStatsTest {
    @Test
    fun readerSettingsClampsTtsSpeechRateAndPersistsIntent() = runTest {
        assertEquals(50, ReaderSettings(ttsSpeechRatePercent = 10).normalized().ttsSpeechRatePercent)
        assertEquals(200, ReaderSettings(ttsSpeechRatePercent = 400).normalized().ttsSpeechRatePercent)
        assertEquals(125, ReaderSettings(ttsSpeechRatePercent = 125).normalized().ttsSpeechRatePercent)

        val prefs = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val store = ReaderSettingsStore(prefs, this)
        try {
            store.initialize()
            store.dispatch(ReaderSettingsIntent.TtsSpeed(150))
            store.state.first { it.settings.ttsSpeechRatePercent == 150 && !it.saving }
            assertEquals(150, prefs.readerSettings.first().ttsSpeechRatePercent)
        } finally {
            store.close()
        }
    }

    @Test
    fun readerExperienceStoreAccumulatesBoundedReadingDurationAndChapterTransitions() = runTest {
        val prefs = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(prefs, this, library = library)
        val key = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.NOVEL, "book-1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Book One")
        try {
            // Timestamps in 2026-12-19 UTC.
            val baseMs = 1_797_648_000_000L
            store.recordReading(work, "ch1", readAtEpochMillis = baseMs, textCharacter = 0)
            store.recordReading(work, "ch1", readAtEpochMillis = baseMs + 30_000L, textCharacter = 500)
            // Transition to ch2 within gap counts 1 chapter transition + 20s duration (plus initial ch1 = 2 chapters).
            store.recordReading(work, "ch2", readAtEpochMillis = baseMs + 50_000L, textCharacter = 0)
            // Huge idle gap (10 minutes) does not inflate active duration, starts a new session instead.
            store.recordReading(work, "ch2", readAtEpochMillis = baseMs + 650_000L, textCharacter = 200)
            store.close()

            val stats = library.readingStats().first()
            assertEquals(1, stats.size)
            val stat = stats.single()
            assertEquals(MediaKind.NOVEL, stat.kind)
            assertEquals(50_000L, stat.durationMillis)
            assertEquals(2, stat.chaptersCompleted)
            assertEquals(2, stat.sessionsCount)
        } finally {
            store.close()
        }
    }
}
