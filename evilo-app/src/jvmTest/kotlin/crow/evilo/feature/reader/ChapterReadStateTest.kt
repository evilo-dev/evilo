package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ChapterReadStateTest {
    @Test
    fun chapterEndDetectionCoversNovelPagedSpreadAndContinuousReaders() {
        assertFalse(readerChapterEndReached(novel = true, paged = true, unitCount = 0, position = 0))
        assertFalse(readerChapterEndReached(novel = true, paged = true, unitCount = 3, position = 1))
        assertTrue(readerChapterEndReached(novel = true, paged = true, unitCount = 3, position = 2))
        assertTrue(readerChapterEndReached(novel = true, paged = false, unitCount = 3, position = 2))
        assertFalse(readerChapterEndReached(novel = true, paged = false, unitCount = 3, position = 1,
            continuousListAtEnd = true))

        val spread = ReaderDisplayGroups(0, 4, ReaderSpread.DOUBLE, wideViewport = true)
        assertFalse(readerChapterEndReached(novel = false, paged = true, unitCount = 4, position = 0, displayGroups = spread))
        assertFalse(readerChapterEndReached(novel = false, paged = true, unitCount = 4, position = 1, displayGroups = spread))
        assertTrue(readerChapterEndReached(novel = false, paged = true, unitCount = 4, position = 2, displayGroups = spread))
        assertTrue(readerChapterEndReached(novel = false, paged = true, unitCount = 4, position = 3, displayGroups = spread))

        assertFalse(readerChapterEndReached(novel = false, paged = false, unitCount = 4, position = 2))
        assertTrue(readerChapterEndReached(novel = false, paged = false, unitCount = 4, position = 3))
        assertTrue(readerChapterEndReached(novel = false, paged = false, unitCount = 4, position = 1,
            continuousListAtEnd = true))
        assertFalse(readerChapterEndReached(novel = false, paged = false, unitCount = 0, position = 0,
            continuousListAtEnd = true))
        assertFalse(readerChapterEndReached(novel = false, paged = false, unitCount = 4, position = -1))
    }

    @Test
    fun failedCompletionRecordingReportsWithoutThrowing() = runTest {
        val key = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.MANGA, "w"), "a".repeat(64))
        val store = object : MediaLibraryStore by MemoryMediaLibraryStore() {
            override suspend fun setChapterRead(key: MediaLibraryWorkKey, chapterId: String, read: Boolean) {
                error("Storage rejected the read state.")
            }
        }
        var failures = 0
        recordChapterCompleted(store, key, "ch", { failures++ })
        assertEquals(1, failures)
        recordChapterCompleted(store, key, null) { failures++ }
        recordChapterCompleted(store, null, "ch") { failures++ }
        recordChapterCompleted(null, key, "ch") { failures++ }
        assertEquals(1, failures, "Missing targets must not report a storage failure.")

        val working = MemoryMediaLibraryStore()
        recordChapterCompleted(working, key, "ch")
        assertEquals(setOf("ch"), working.chapterReads(key).first())
    }

    @Test
    fun completionRecorderAttributesEndOnlyToTheCurrentWorkAndChapter() = runTest {
        val library = MemoryMediaLibraryStore()
        val firstKey = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.NOVEL, "first"), "a".repeat(64))
        val secondKey = MediaLibraryWorkKey("src", MediaId("plug", MediaKind.NOVEL, "second"), "b".repeat(64))
        var work by mutableStateOf(firstKey)
        var chapterId by mutableStateOf<String?>("ch-1")
        var completed by mutableStateOf(false)
        val scene = ImageComposeScene(200, 80, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier) {
                ChapterCompletionRecorder(library, work, chapterId, completed)
            }
        }
        try {
            settle(scene)
            assertTrue(library.chapterReads(firstKey).first().isEmpty())
            assertFalse(library.chapterRead(firstKey, "ch-1").first())

            chapterId = "ch-2"
            completed = true
            settle(scene)
            assertEquals(setOf("ch-2"), library.chapterReads(firstKey).first())
            assertFalse(library.chapterRead(firstKey, "ch-1").first())

            completed = false
            chapterId = "ch-1"
            settle(scene)
            assertEquals(setOf("ch-2"), library.chapterReads(firstKey).first())

            completed = true
            settle(scene)
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(firstKey).first())

            work = secondKey
            chapterId = "ch-1"
            completed = true
            settle(scene)
            assertEquals(setOf("ch-1"), library.chapterReads(secondKey).first())
            assertEquals(setOf("ch-1", "ch-2"), library.chapterReads(firstKey).first(),
                "Completing another work must not change the previous work's read state.")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(16) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
