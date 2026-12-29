package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class MangaProgressRecorderTest {
    private val writes = mutableListOf<Triple<Int, Int, Long>>()
    private val recorder = MangaProgressRecorder { view, time ->
        writes += Triple(view.imageIndex, view.offset, time)
    }

    @Test fun continuousMovementIsBoundedAndIdleSavesExactOffset() {
        repeat(1_000) { recorder.observe(ReaderMangaViewport(0, it, scrolling = true), it.toLong()) }
        recorder.observe(ReaderMangaViewport(0, 999), 1_000L)
        recorder.flush()
        assertEquals(listOf(0, 250, 500, 750, 999), writes.map { it.second })
    }

    @Test fun pageChangesAreImmediateAndPauseFlushesOnlyTheLatestObservationOnce() {
        recorder.observe(ReaderMangaViewport(1, 50), 10L)
        recorder.observe(ReaderMangaViewport(1, 80, true), 20L)
        recorder.observe(ReaderMangaViewport(2, 0, true), 30L)
        recorder.observe(ReaderMangaViewport(2, 20, true), 40L)
        recorder.observe(ReaderMangaViewport(2, 35, true), 50L)
        assertEquals(2, writes.size)
        recorder.flush()
        recorder.flush()
        assertEquals(listOf(Triple(1, 50, 10L), Triple(2, 0, 30L), Triple(2, 35, 50L)), writes)
    }

    @Test fun reversalDoesNotRestoreAnIntermediateOffset() {
        recorder.observe(ReaderMangaViewport(0, 20), 10L)
        recorder.observe(ReaderMangaViewport(0, 60, true), 20L)
        recorder.observe(ReaderMangaViewport(0, 20, true), 30L)
        recorder.flush()
        assertEquals(listOf(Triple(0, 20, 10L)), writes)
    }
}
