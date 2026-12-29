package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class MediaCatalogCoverPreloadTest {
    @Test fun largeCatalogOnlyReadsTheFourRequestedEntries() = runTest {
        val reads = mutableListOf<Int>()
        val items = object : AbstractList<Int>() {
            override val size = 100_000
            override fun get(index: Int) = index.also { reads += it }
        }
        val loaded = mutableListOf<Int>()
        flowOf(100).preloadCoverWindows(items, Int.MAX_VALUE) { loaded += it }
        assertEquals(listOf(101, 102, 103, 104), reads)
        assertEquals(reads, loaded)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun scrollingCancelsAndRestartsEvenAtTheSameIndex() = runTest {
        val lastVisible = MutableStateFlow<Int?>(0)
        val gate = CompletableDeferred<Unit>()
        var cancelled = false
        val requests = mutableListOf<Int>()
        backgroundScope.launch {
            lastVisible.preloadCoverWindows(listOf(0, 1, 2, 3), 2) {
                requests += it
                try {
                    gate.await()
                } catch (failure: CancellationException) {
                    cancelled = true
                    throw failure
                }
            }
        }
        runCurrent()
        assertEquals(listOf(1), requests)
        lastVisible.value = null
        runCurrent()
        assertTrue(cancelled)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(1), requests)
        lastVisible.value = 0
        runCurrent()
        assertEquals(listOf(1, 1, 2), requests)
    }

    @Test fun emptyDisabledAndFooterWindowsAreIgnored() = runTest {
        val items = listOf(0, 1, 2)
        flowOf(null, -1, 2, 3, Int.MAX_VALUE).preloadCoverWindows(items, 4) { error("Invalid window") }
        flowOf(0).preloadCoverWindows(items, 0) { error("Disabled") }
        flowOf(0).preloadCoverWindows(emptyList<Int>(), 4) { error("Empty") }
        val loaded = mutableListOf<Int>()
        flowOf(1).preloadCoverWindows(items, 4) { loaded += it }
        assertEquals(listOf(2), loaded)
    }

    @Test fun jumpingToAnotherWindowAbandonsRemainingOldCovers() = runTest {
        val started = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        flow {
            emit(0)
            started.await()
            emit(6)
        }.preloadCoverWindows((0..9).toList(), 3) { index ->
            events += "start $index"
            if (index == 1) {
                started.complete(Unit)
                try { awaitCancellation() } finally { events += "cancel $index" }
            }
        }
        assertEquals(listOf("start 1", "cancel 1", "start 7", "start 8", "start 9"), events)
    }
}
