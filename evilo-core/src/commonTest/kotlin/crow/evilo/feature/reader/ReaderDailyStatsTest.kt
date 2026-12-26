@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.reader

import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.DailyReadingStat
import crow.evilo.feature.library.MediaLibraryExportData
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ReaderDailyStatsTest {
    @Test
    fun crossingLocalMidnightSplitsTwentySecondsBetweenBothDates() = runTest {
        val zone = TimeZone.currentSystemDefault()
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), this, library = library)
        try {
            store.recordReading(work(), "chapter", epoch("2026-12-19T23:59:50", zone), textCharacter = 1)
            store.recordReading(work(), "chapter", epoch("2026-12-20T00:00:10", zone), textCharacter = 2)
            store.exportLibraryData()
            val stats = library.readingStats().first().associateBy { it.day }
            assertEquals(setOf("2026-12-19", "2026-12-20"), stats.keys)
            assertEquals(10_000L, stats.getValue("2026-12-19").durationMillis)
            assertEquals(10_000L, stats.getValue("2026-12-20").durationMillis)
            assertEquals(20_000L, stats.values.sumOf { it.durationMillis })
            assertEquals(1, stats.getValue("2026-12-19").sessionsCount)
            assertEquals(0, stats.getValue("2026-12-20").sessionsCount)
            assertEquals(0, stats.getValue("2026-12-20").chaptersCompleted)
            assertEquals(2, library.position(work().key).first()?.textCharacter)
        } finally { store.close() }
    }

    @Test
    fun anObservationAtMidnightDoesNotCreateAnEmptyDurationBucket() = runTest {
        val zone = TimeZone.currentSystemDefault()
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), this, library = library)
        try {
            store.recordReading(work(), "chapter", epoch("2026-12-19T23:59:40", zone), textCharacter = 1)
            store.recordReading(work(), "chapter", epoch("2026-12-20T00:00:00", zone), textCharacter = 2)
            store.exportLibraryData()
            val stats = library.readingStats().first()
            assertEquals(listOf("2026-12-19"), stats.map { it.day })
            val stat = stats.single()
            assertEquals("2026-12-19", stat.day)
            assertEquals(20_000L, stat.durationMillis)
            assertEquals(1, stat.sessionsCount)
            assertEquals(1, stat.chaptersCompleted)
        } finally { store.close() }
    }

    @Test
    fun anIdleGapAcrossMidnightAddsNoDurationAndStartsANewSession() = runTest {
        val zone = TimeZone.currentSystemDefault()
        val library = MemoryMediaLibraryStore()
        val store = ReaderExperienceStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), this, library = library)
        try {
            store.recordReading(work(), "chapter", epoch("2026-12-19T23:58:59", zone), textCharacter = 1)
            store.recordReading(work(), "chapter", epoch("2026-12-20T00:01:00", zone), textCharacter = 2)
            store.exportLibraryData()
            val stats = library.readingStats().first().associateBy { it.day }
            assertEquals(setOf("2026-12-19", "2026-12-20"), stats.keys)
            assertEquals(0L, stats.values.sumOf { it.durationMillis })
            assertEquals(1, stats.getValue("2026-12-20").sessionsCount)
            assertEquals(0, stats.getValue("2026-12-20").chaptersCompleted)
        } finally { store.close() }
    }

    @Test
    fun fixedTimeZonesSplitAllMediaKindsAndKeepCountersOnTheObservationDate() = runTest {
        for (zoneId in listOf("UTC", "Asia/Shanghai", "Asia/Kathmandu", "America/St_Johns")) {
            val zone = TimeZone.of(zoneId)
            val library = MemoryMediaLibraryStore()
            var zoneReads = 0
            val store = ReaderExperienceStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), this,
                library = library, timeZone = { zoneReads++; zone })
            try {
                val start = epoch("2026-12-19T23:59:50", zone)
                val end = epoch("2026-12-20T00:00:10", zone)
                for (kind in MediaKind.entries) {
                    store.sample(work(kind), "first", start, 1)
                    store.sample(work(kind), "second", end, 2)
                }
                val exported = store.exportLibraryData()!!
                assertEquals(8, zoneReads, "Capture the time zone once for each observation.")
                assertEquals(8, exported.readingStats.size)
                for (kind in MediaKind.entries) {
                    val stats = exported.readingStats.filter { it.kind == kind }.associateBy { it.day }
                    val before = stats.getValue("2026-12-19")
                    val after = stats.getValue("2026-12-20")
                    assertEquals(10_000L, before.durationMillis, "$zoneId / $kind")
                    assertEquals(10_000L, after.durationMillis, "$zoneId / $kind")
                    assertEquals(1, before.chaptersCompleted)
                    assertEquals(1, after.chaptersCompleted)
                    assertEquals(1, before.sessionsCount)
                    assertEquals(0, after.sessionsCount, "Midnight alone does not create a new session.")
                    assertEquals(end, before.updatedAtEpochMillis)
                    assertEquals(end, after.updatedAtEpochMillis)
                    assertEquals("second", exported.positions.getValue(work(kind).key).chapterId)
                }
            } finally { store.close() }
        }
    }

    @Test
    fun midnightSplitPreservesMillisecondsWithoutRounding() = runTest {
        val zone = TimeZone.of("Asia/Kathmandu")
        val library = MemoryMediaLibraryStore()
        val store = newStore(this, library, zone)
        try {
            store.sample(work(), "chapter", epoch("2026-12-19T23:59:59.625", zone), 1)
            store.sample(work(), "chapter", epoch("2026-12-20T00:00:00.175", zone), 2)
            val stats = store.exportLibraryData()!!.readingStats.associateBy { it.day }
            assertEquals(375L, stats.getValue("2026-12-19").durationMillis)
            assertEquals(175L, stats.getValue("2026-12-20").durationMillis)
            assertEquals(550L, stats.values.sumOf { it.durationMillis })
        } finally { store.close() }
    }

    @Test
    fun exactlyTwoMinutesAcrossMidnightCountsButOneExtraMillisecondIsIdle() = runTest {
        val zone = TimeZone.UTC
        val library = MemoryMediaLibraryStore()
        val store = newStore(this, library, zone)
        try {
            store.sample(work(), "chapter", epoch("2026-12-19T23:59:00", zone), 1)
            store.sample(work(), "chapter", epoch("2026-12-20T00:01:00", zone), 2)
            store.sample(work(), "chapter", epoch("2026-12-20T00:03:00.001", zone), 3)
            val stats = store.exportLibraryData()!!.readingStats.associateBy { it.day }
            assertEquals(60_000L, stats.getValue("2026-12-19").durationMillis)
            assertEquals(60_000L, stats.getValue("2026-12-20").durationMillis)
            assertEquals(120_000L, stats.values.sumOf { it.durationMillis })
            assertEquals(2, stats.values.sumOf { it.sessionsCount })
            assertEquals(1, stats.values.sumOf { it.chaptersCompleted })
        } finally { store.close() }
    }

    @Test
    fun nonexistentMidnightAndSkippedCalendarDateStillSplitRealElapsedTime() = runTest {
        data class Boundary(val zone: String, val start: String, val end: String, val before: String, val after: String)
        val boundaries = listOf(
            Boundary("America/Cuiaba", "1985-11-01T23:59:50", "1985-11-02T01:00:10", "1985-11-01", "1985-11-02"),
            Boundary("Pacific/Apia", "2011-12-29T23:59:50", "2011-12-31T00:00:10", "2011-12-29", "2011-12-31"),
        )
        for (boundary in boundaries) {
            val zone = TimeZone.of(boundary.zone)
            val library = MemoryMediaLibraryStore()
            val store = newStore(this, library, zone)
            try {
                val start = epoch(boundary.start, zone)
                val end = epoch(boundary.end, zone)
                assertEquals(20_000L, end - start, "Use actual elapsed time, not local wall-clock subtraction.")
                store.sample(work(), "chapter", start, 1)
                store.sample(work(), "chapter", end, 2)
                val stats = store.exportLibraryData()!!.readingStats.associateBy { it.day }
                assertEquals(setOf(boundary.before, boundary.after), stats.keys)
                assertEquals(10_000L, stats.getValue(boundary.before).durationMillis)
                assertEquals(10_000L, stats.getValue(boundary.after).durationMillis)
            } finally { store.close() }
        }
    }

    @Test
    fun midnightRollbackCountsATemporaryDateEvenWhenBothEndpointsHaveTheSameDate() = runTest {
        val zone = TimeZone.of("America/Goose_Bay")
        val library = MemoryMediaLibraryStore()
        val store = newStore(this, library, zone)
        try {
            // That date existed for one minute before the clock returned to the previous date.
            store.sample(work(), "chapter", Instant.parse("1988-10-30T01:59:50Z").toEpochMilliseconds(), 1)
            store.sample(work(), "chapter", Instant.parse("1988-10-30T02:01:10Z").toEpochMilliseconds(), 2)
            val stats = store.exportLibraryData()!!.readingStats.associateBy { it.day }
            assertEquals(20_000L, stats.getValue("1988-10-29").durationMillis)
            assertEquals(60_000L, stats.getValue("1988-10-30").durationMillis)
            assertEquals(80_000L, stats.values.sumOf { it.durationMillis })
            assertEquals(1, stats.values.sumOf { it.sessionsCount })
        } finally { store.close() }
    }

    @Test
    fun repeatedClearsAcrossMidnightKeepOnlyTheCurrentGenerationAndCutoff() = runTest {
        val zone = TimeZone.UTC
        val midnight = epoch("2026-12-20T00:00:00", zone)
        val clock = StatsClock(midnight - 5_000L)
        val library = MemoryMediaLibraryStore(clock)
        val store = newStore(this, library, zone)
        try {
            store.sample(work(), "chapter", midnight - 10_000L, 1)
            store.sample(work(), "chapter", midnight - 8_000L, 2)
            library.clearReadingStats()
            store.sample(work(), "chapter", midnight + 5_000L, 3)
            val first = store.exportLibraryData()!!.readingStats.associateBy { it.day }
            assertEquals(5_000L, first.getValue("2026-12-19").durationMillis)
            assertEquals(5_000L, first.getValue("2026-12-20").durationMillis)
            assertEquals(0, first.getValue("2026-12-19").sessionsCount)
            assertEquals(1, first.getValue("2026-12-20").sessionsCount)
            clock.millis = midnight + 7_000L
            library.clearReadingStats()
            store.sample(work(), "chapter", midnight + 7_000L, 4)
            store.sample(work(), "chapter", midnight + 9_000L, 5)
            store.sample(work(), "chapter", midnight + 8_000L, 6)
            val second = store.exportLibraryData()!!.readingStats.single()
            assertEquals("2026-12-20", second.day)
            assertEquals(2_000L, second.durationMillis)
            assertEquals(1, second.sessionsCount)
            assertEquals(1, second.chaptersCompleted)
            assertEquals(5, library.position(work().key).first()?.textCharacter)
        } finally { store.close() }
    }

    @Test
    fun replacementDiscardsOldDailyBucketsAndKeepsImportedStatistics() = runTest {
        val zone = TimeZone.UTC
        val midnight = epoch("2026-12-20T00:00:00", zone)
        val cutoff = midnight + 12_000L
        val library = MemoryMediaLibraryStore(StatsClock(cutoff))
        val store = newStore(this, library, zone)
        try {
            store.sample(work(), "chapter", midnight - 10_000L, 1)
            store.sample(work(), "chapter", midnight + 10_000L, 2)
            val imported = DailyReadingStat("2026-12-19", MediaKind.NOVEL, 1_234L, 2, 3, cutoff)
            store.withLibraryReplacement({ cutoff }) {
                library.importLibraryData(MediaLibraryExportData(readingStats = listOf(imported)), BackupRestoreMode.REPLACE)
            }
            store.sample(work(), "obsolete", midnight + 11_000L, 3)
            store.sample(work(), "current", midnight + 20_000L, 4)
            store.sample(work(), "current", midnight + 25_000L, 5)
            val exported = store.exportLibraryData()!!
            val stats = exported.readingStats.associateBy { it.day }
            assertEquals(imported, stats.getValue("2026-12-19"))
            assertEquals(5_000L, stats.getValue("2026-12-20").durationMillis)
            assertEquals(1, stats.getValue("2026-12-20").sessionsCount)
            assertEquals("current", exported.positions.getValue(work().key).chapterId)
        } finally { store.close() }
    }

    @Test
    fun retryingTheSecondDailyBucketDoesNotDuplicateTheFirstCommittedBucket() = runTest {
        val zone = TimeZone.UTC
        val midnight = epoch("2026-12-20T00:00:00", zone)
        val library = MemoryMediaLibraryStore()
        var fail = true
        val failing = object : MediaLibraryStore by library {
            override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
                chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) {
                if (day == "2026-12-20" && fail) error("Second daily bucket fixture write failed.")
                library.recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)
            }
        }
        val store = newStore(this, failing, zone)
        try {
            store.sample(work(), "chapter", midnight - 10_000L, 1)
            store.sample(work(), "chapter", midnight + 10_000L, 2)
            assertFailsWith<IllegalStateException> { store.exportLibraryData() }
            assertTrue(store.state.value.libraryWriteError)
            assertEquals(10_000L, library.readingStats().first().single().durationMillis)
            fail = false
            val stats = store.exportLibraryData()!!.readingStats.associateBy { it.day }
            assertEquals(10_000L, stats.getValue("2026-12-19").durationMillis)
            assertEquals(10_000L, stats.getValue("2026-12-20").durationMillis)
            assertEquals(1, stats.values.sumOf { it.sessionsCount })
            assertFalse(store.state.value.libraryWriteError)
        } finally { fail = false; store.close() }
    }

    @Test
    fun activityDuringACapturedExportStaysQueuedWithoutDuplicatingEitherDate() = runTest {
        val zone = TimeZone.UTC
        val midnight = epoch("2026-12-20T00:00:00", zone)
        val library = MemoryMediaLibraryStore()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayed = delayedStats(library, entered, release)
        val store = newStore(this, delayed, zone)
        var exporting: Deferred<MediaLibraryExportData?>? = null
        try {
            store.sample(work(), "chapter", midnight - 10_000L, 1)
            store.sample(work(), "chapter", midnight + 10_000L, 2)
            exporting = async { store.exportLibraryData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            store.sample(work(), "chapter", midnight + 20_000L, 3)
            store.sample(work(MediaKind.MANGA), "manga", midnight + 25_000L, 1)
            release.complete(Unit)
            val first = exporting.await()!!
            assertEquals(2, first.readingStats.size)
            assertEquals(20_000L, first.readingStats.sumOf { it.durationMillis })
            assertTrue(first.readingStats.all { it.kind == MediaKind.NOVEL && it.durationMillis == 10_000L })
            assertEquals(2, first.positions.getValue(work().key).textCharacter)
            val second = store.exportLibraryData()!!
            val novel = second.readingStats.filter { it.kind == MediaKind.NOVEL }.associateBy { it.day }
            assertEquals(10_000L, novel.getValue("2026-12-19").durationMillis)
            assertEquals(20_000L, novel.getValue("2026-12-20").durationMillis)
            assertEquals(3, second.positions.getValue(work().key).textCharacter)
            assertEquals(1, second.readingStats.single { it.kind == MediaKind.MANGA }.sessionsCount)
            assertEquals(second, store.exportLibraryData(), "A repeated export must not duplicate any split delta.")
        } finally { release.complete(Unit); exporting?.cancelAndJoin(); store.close() }
    }

    @Test
    fun clearingDuringTheFirstSplitWriteCannotConsumeTheNewGeneration() = runTest {
        val zone = TimeZone.UTC
        val midnight = epoch("2026-12-20T00:00:00", zone)
        val library = MemoryMediaLibraryStore(StatsClock(midnight + 12_000L))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = newStore(this, delayedStats(library, entered, release), zone)
        var exporting: Deferred<MediaLibraryExportData?>? = null
        try {
            store.sample(work(), "chapter", midnight - 10_000L, 1)
            store.sample(work(), "chapter", midnight + 10_000L, 2)
            exporting = async { store.exportLibraryData() }
            runCurrent()
            assertTrue(entered.isCompleted)
            library.clearReadingStats()
            store.sample(work(), "chapter", midnight + 20_000L, 3)
            release.complete(Unit)
            assertTrue(exporting.await()!!.readingStats.isEmpty())
            val stat = store.exportLibraryData()!!.readingStats.single()
            assertEquals("2026-12-20", stat.day)
            assertEquals(8_000L, stat.durationMillis)
            assertEquals(1, stat.sessionsCount)
            assertEquals(1, stat.chaptersCompleted)
            assertEquals(3, library.position(work().key).first()?.textCharacter)
        } finally { release.complete(Unit); exporting?.cancelAndJoin(); store.close() }
    }

    private fun newStore(scope: CoroutineScope, library: MediaLibraryStore, zone: TimeZone) =
        ReaderExperienceStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), scope, library = library, timeZone = { zone })

    private fun ReaderExperienceStore.sample(work: MediaLibraryWorkSnapshot, chapter: String, timestamp: Long, coordinate: Int) {
        when (work.key.mediaId.kind) {
            MediaKind.MANGA -> recordReading(work, chapter, timestamp, imageIndex = coordinate)
            MediaKind.NOVEL -> recordReading(work, chapter, timestamp, textCharacter = coordinate)
            MediaKind.ANIME, MediaKind.FILM -> recordVideo(work, chapter, timestamp, coordinate * 1_000L, 120_000L, false)
        }
    }

    private fun delayedStats(library: MemoryMediaLibraryStore, entered: CompletableDeferred<Unit>, release: CompletableDeferred<Unit>) =
        object : MediaLibraryStore by library {
            override suspend fun recordReadingActivity(day: String, kind: MediaKind, durationDeltaMillis: Long,
                chaptersDelta: Int, sessionsDelta: Int, updatedAtEpochMillis: Long, resetGeneration: Long) {
                if (!release.isCompleted) { entered.complete(Unit); release.await() }
                library.recordReadingActivity(day, kind, durationDeltaMillis, chaptersDelta, sessionsDelta, updatedAtEpochMillis, resetGeneration)
            }
        }

    private class StatsClock(var millis: Long) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    private fun work(kind: MediaKind = MediaKind.NOVEL) = MediaLibraryWorkSnapshot(
        MediaLibraryWorkKey("source", MediaId("plugin", kind, "work"), "a".repeat(64)), "Work",
    )
    private fun epoch(local: String, zone: TimeZone): Long = LocalDateTime.parse(local).toInstant(zone).toEpochMilliseconds()
}
