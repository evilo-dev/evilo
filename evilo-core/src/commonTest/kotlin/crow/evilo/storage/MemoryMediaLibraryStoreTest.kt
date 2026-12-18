package crow.evilo.storage

import crow.evilo.feature.library.MediaLibraryBookmark
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryReopenReference
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.reader.ReaderReadingProgress
import crow.evilo.feature.reader.ReaderWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class MemoryMediaLibraryStoreTest {
    @Test
    fun expandingWindowsPreserveThePageContractAndKindFilter() = runTest {
        val library = MemoryMediaLibraryStore(LibraryTestClock(1000))
        val manga = work("manga")
        val novel = work("novel", kind = MediaKind.NOVEL)
        for (entry in listOf(manga, novel)) {
            library.setFavorite(entry, true)
            library.writeReading(entry, progress(100))
            library.setBookmark(entry, MediaLibraryChapter("ch", "Chapter"), true)
        }
        val kind = MediaKind.MANGA
        assertEquals(library.history(kind).first(), library.historyWindow(kind, 501).first())
        assertEquals(library.bookmarks(kind).first(), library.bookmarksWindow(kind, 501).first())
        assertEquals(library.favorites(null).first(), library.favoritesWindow(null, 501).first())
        assertEquals(library.updates(kind).first(), library.updatesWindow(kind, 501).first())
        assertFailsWith<IllegalArgumentException> { library.history(kind, 501) }
        assertFailsWith<IllegalArgumentException> { library.historyWindow(kind, 0) }
    }

    @Test
    fun scopedAndGlobalErasesRejectQueuedHistoryButKeepResumePositions() = runTest {
        val clock = LibraryTestClock(100)
        val library = MemoryMediaLibraryStore(clock)
        val manga = work("manga")
        val novel = work("novel", kind = MediaKind.NOVEL)
        library.setFavorite(manga, true)
        library.writeReading(manga, progress(80, "a"))
        library.writeReading(novel, progress(90, "b"))
        assertEquals(listOf(novel.key, manga.key), library.history().first().map { it.work.key })
        assertEquals(listOf(manga.key), library.history(MediaKind.MANGA).first().map { it.work.key })

        library.removeHistory(manga.key)
        // The resume anchor was observed later than the read event. Only that event is cut off.
        library.writeReading(manga, progress(105, "c"), readAtEpochMillis = 100)
        assertEquals("c", library.position(manga.key).first()?.chapterId)
        assertEquals(listOf(novel.key), library.history().first().map { it.work.key })
        library.writeReading(manga, progress(103, "stale"), readAtEpochMillis = 101)
        assertEquals("c", library.history(MediaKind.MANGA).first().single().position.chapterId)

        clock.time = 110
        library.clearHistory()
        library.writeReading(novel, progress(109, "d"))
        library.writeReading(work("new"), progress(110, "e"))
        assertTrue(library.history().first().isEmpty())
        assertEquals("d", library.position(novel.key).first()?.chapterId)
        assertNotNull(library.favorite(manga.key).first())
        library.writeReading(novel, progress(111, "f"))
        assertEquals(listOf(novel.key), library.history().first().map { it.work.key })
    }

    @Test
    fun bookmarksPageByKindAndKeepTheirCopiedMetadata() = runTest {
        val clock = LibraryTestClock(100)
        val library = MemoryMediaLibraryStore(clock)
        val authors = mutableListOf("Author")
        val manga = work("manga").copy(authors = authors)
        val novel = work("novel", kind = MediaKind.NOVEL)
        val first = MediaLibraryChapter("chapter:1", "First")
        val second = MediaLibraryChapter("chapter:2", "Second")
        val latest = MediaLibraryChapter("chapter:3", "Third")
        library.setBookmark(manga, second, true)
        library.setBookmark(manga, first, true)
        library.setBookmark(novel, first, true)
        authors[0] = "Changed by caller"
        clock.time = 110
        library.setBookmark(manga, first.copy(title = "Renamed"), true)
        library.setBookmark(manga, latest, true)

        val saved = MediaLibraryBookmark(manga.copy(authors = listOf("Author")), first, 100L)
        assertEquals(saved, library.bookmark(manga.key, first.id).first())
        assertEquals(listOf(latest, first, second), library.bookmarks(MediaKind.MANGA).first().map { it.chapter })
        assertEquals(listOf(saved), library.bookmarks(MediaKind.MANGA, limit = 1, offset = 1).first())
        assertEquals(novel.key, library.bookmarks(MediaKind.NOVEL).first().single().work.key)
        assertNull(library.bookmark(manga.key.copy(publisherId = "b".repeat(64)), first.id).first())
        assertTrue(library.bookmarks(MediaKind.FILM).first().isEmpty())
        assertFailsWith<IllegalArgumentException> { library.setBookmark(work("film", kind = MediaKind.FILM), first, true) }
        assertFailsWith<IllegalArgumentException> { MediaLibraryChapter("https://provider.example/chapter") }
    }

    @Test
    fun bookmarksDoNotJoinFavoriteChecksOrDependOnDiscovery() = runTest {
        val library = MemoryMediaLibraryStore(LibraryTestClock(100))
        val work = work("manga")
        val publicWork = work.copy(reopenReference = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/work")))
        val first = MediaLibraryChapter("first", "First")
        val second = MediaLibraryChapter("second", "Bookmarked")
        library.setBookmark(publicWork, second, true)
        assertNull(library.favorite(work.key).first())
        assertTrue(library.favoritesForRefresh().isEmpty())
        assertTrue(library.updates().first().isEmpty())
        assertTrue(library.history().first().isEmpty())
        assertNull(library.position(work.key).first())
        assertNull(library.applyChapterList(work.key, 1L, listOf(first, second)))

        library.setFavorite(work, true)
        val favorite = library.favoritesForRefresh().single()
        assertEquals(0, library.applyChapterList(work.key, favorite.generation, listOf(first)))
        val discovered = second.copy(title = "Discovered")
        assertEquals(1, library.applyChapterList(work.key, favorite.generation, listOf(first, discovered)))
        library.setBookmark(publicWork, first, true)
        assertEquals(favorite, library.favoritesForRefresh().single())
        assertEquals(discovered, library.updates().first().single().chapter)
        assertEquals(second, library.bookmark(work.key, second.id).first()?.chapter)

        library.removeFavorite(work.key)
        assertTrue(library.favoritesForRefresh().isEmpty())
        assertTrue(library.updates().first().isEmpty())
        assertEquals(work, library.snapshot(work.key).first())
        library.setBookmark(work, first, false)
        assertEquals(second, library.bookmarks(MediaKind.MANGA).first().single().chapter)
        assertNotNull(library.snapshot(work.key).first())
        library.removeBookmark(work.key, second.id)
        assertNull(library.bookmark(work.key, second.id).first())
        assertNull(library.snapshot(work.key).first())
    }

    @Test
    fun clearingOneKindRejectsOnlyItsQueuedReads() = runTest {
        val clock = LibraryTestClock(100)
        val library = MemoryMediaLibraryStore(clock)
        val manga = work("manga")
        val novel = work("novel", kind = MediaKind.NOVEL)
        val chapter = MediaLibraryChapter("chapter")
        library.setBookmark(manga.copy(title = "Title at bookmark creation"), chapter, true)
        library.writeReading(manga, progress(80))
        library.writeReading(novel, progress(90))
        library.clearHistory(MediaKind.MANGA)
        assertEquals(listOf(novel.key), library.history().first().map { it.work.key })
        assertEquals(progress(80), library.position(manga.key).first())
        assertEquals(manga, library.bookmark(manga.key, chapter.id).first()?.work)

        library.writeReading(manga, progress(105, "queued"), readAtEpochMillis = 100)
        library.writeReading(work("another-manga"), progress(99))
        library.writeReading(novel, progress(100))
        assertEquals(progress(105, "queued"), library.position(manga.key).first())
        assertTrue(library.history(MediaKind.MANGA).first().isEmpty())
        assertEquals(100L, library.history(MediaKind.NOVEL).first().single().readAtEpochMillis)
        library.writeReading(manga, progress(106), readAtEpochMillis = 101)
        assertEquals(101L, library.history(MediaKind.MANGA).first().single().readAtEpochMillis)
    }

    @Test
    fun firstCompleteListIsBaselineAndOldGenerationsCannotRestoreFeed() = runTest {
        val clock = LibraryTestClock(100)
        val library = MemoryMediaLibraryStore(clock)
        val work = work("series", kind = MediaKind.FILM)
        library.setFavorite(work, true)
        assertTrue(library.history().first().isEmpty())
        val favorite = library.favoritesForRefresh().single()
        val first = MediaLibraryChapter("e:1", "First")
        val second = MediaLibraryChapter("e:2", "Second")
        assertEquals(0, library.applyChapterList(work.key, favorite.generation, listOf(first)))
        assertTrue(library.updates().first().isEmpty())
        assertFailsWith<IllegalArgumentException> {
            library.applyChapterList(work.key, favorite.generation, listOf(second, second))
        }
        assertEquals(1, library.applyChapterList(work.key, favorite.generation, listOf(second, first.copy(title = "Renamed"))))
        assertEquals(100L, library.updates().first().single().discoveredAtEpochMillis)
        assertEquals(0, library.applyChapterList(work.key, favorite.generation, emptyList()))
        assertEquals(0, library.applyChapterList(work.key, favorite.generation, listOf(second, first)))
        assertEquals(second, library.updates().first().single().chapter)
        assertTrue(library.updates(MediaKind.MANGA).first().isEmpty())

        library.setFavorite(work, true)
        assertEquals(favorite.generation, library.favorite(work.key).first()?.generation)
        library.removeFavorite(work.key)
        assertTrue(library.updates().first().isEmpty())
        assertNull(library.applyChapterList(work.key, favorite.generation, listOf(second)))
        library.setFavorite(work, true)
        val replacement = library.favoritesForRefresh().single()
        assertNotEquals(favorite.generation, replacement.generation)
        assertNull(library.applyChapterList(work.key, favorite.generation, listOf(second)))
        assertEquals(0, library.applyChapterList(work.key, replacement.generation, emptyList()))
        assertEquals(1, library.applyChapterList(work.key, replacement.generation, listOf(second)))
    }

    @Test
    fun publisherProofIsRequiredAndConfirmedLegacyImportNeverCreatesHistoryOrOverwritesPosition() = runTest {
        val library = MemoryMediaLibraryStore(LibraryTestClock(100))
        val old = ReaderReadingProgress(ReaderWorkKey("source", "plugin", "MANGA:provider:id"), "c1",
            imageIndex = 0, offset = 12, updatedAtEpochMillis = 80)
        val original = work("provider:id")
        assertEquals(0, library.importLegacyPositions(listOf(old)))
        assertNull(library.position(original.key).first())
        assertFailsWith<IllegalStateException> { library.importLegacyPositions(listOf(old)) { error("No proof yet") } }
        assertEquals(1, library.importLegacyPositions(listOf(old)) { original.key.publisherId })
        assertEquals(progress(80, "c1").copy(imageIndex = 0, offset = 12), library.position(original.key).first())
        assertNull(library.snapshot(original.key).first())
        assertTrue(library.history().first().isEmpty())
        assertTrue(library.favorites().first().isEmpty())

        library.writeReading(original, progress(110, "new"), readAtEpochMillis = null)
        assertEquals(0, library.importLegacyPositions(listOf(old)) { original.key.publisherId })
        assertEquals("new", library.position(original.key).first()?.chapterId)
        assertTrue(library.history().first().isEmpty())

        val other = original.key.copy(publisherId = "b".repeat(64))
        assertEquals(0, library.importLegacyPositions(listOf(old)) { other.publisherId })
        assertNull(library.position(other).first())
        assertNull(library.position(original.key.copy(sourceId = "other")).first())
    }

    @Test
    fun aNewSnapshotWithoutAPublicReferenceRemovesTheOldUrlAndCannotBeRevertedByOldSave() = runTest {
        val library = MemoryMediaLibraryStore(LibraryTestClock(100))
        val publicWork = work("id").copy(reopenReference = assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/library/id")))
        library.setFavorite(publicWork, true)
        assertNotNull(library.favorite(publicWork.key).first()?.work?.reopenReference)
        library.writeReading(publicWork.copy(reopenReference = null), progress(102), readAtEpochMillis = null)
        library.writeReading(publicWork, progress(101), readAtEpochMillis = null)
        library.writeReading(publicWork, progress(102), readAtEpochMillis = null)
        assertNull(library.favorite(publicWork.key).first()?.work?.reopenReference)
        library.removeFavorite(publicWork.key)
        assertNotNull(library.position(publicWork.key).first())
    }

    @Test
    fun storedReferencesAndIdentityRejectCredentialsAndInvalidSyntax() {
        val urls = listOf("https://user@provider.example/work", "https://provider.example/work?token=secret",
            "https://provider.example/work?", "https://provider.example/work#fragment", "https://provider.example/work%3Ftoken",
            "https://provider.example/work;session=secret", "https://provider.example/%2e%2e/work", "//provider.example/work")
        for (url in urls) assertNull(MediaLibraryReopenReference.parse(url))
        assertNotNull(MediaLibraryReopenReference.parse("https://provider.example/work/%E9%9B%AA"))
        assertFailsWith<IllegalArgumentException> { work("id").key.copy(sourceId = "source:other") }
        assertFailsWith<IllegalArgumentException> { work("id").key.copy(publisherId = "not-a-fingerprint") }
    }

    private fun work(value: String, kind: MediaKind = MediaKind.MANGA) =
        MediaLibraryWorkSnapshot(MediaLibraryWorkKey("source", MediaId("plugin", kind, value), "a".repeat(64)), value)

    private fun progress(timestamp: Long, chapter: String = "chapter") = MediaLibraryPosition(chapter, updatedAtEpochMillis = timestamp)

    private class LibraryTestClock(var time: Long) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(time)
    }
}
