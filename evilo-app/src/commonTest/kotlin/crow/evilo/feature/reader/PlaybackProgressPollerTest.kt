package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackProgressPollerTest {
    @Test
    fun playbackPauseResumeAndCancellationKeepOnlyOneTicker() = runTest {
        val activity = MutableSharedFlow<Boolean>()
        val samples = mutableListOf<Long>()
        val job = backgroundScope.launch {
            pollPlaybackProgress(activity) { samples += currentTime }
        }
        runCurrent()
        activity.emit(false)
        advanceTimeBy(1000)
        assertEquals(emptyList(), samples)
        activity.emit(true)
        advanceTimeBy(100)
        activity.emit(true)
        advanceTimeBy(520)
        activity.emit(false)
        runCurrent()
        activity.emit(false)
        advanceTimeBy(1000)
        assertEquals(listOf(1000L, 1250L, 1500L, 1620L), samples)
        activity.emit(true)
        advanceTimeBy(260)
        job.cancel()
        advanceTimeBy(1000)
        assertEquals(listOf(1000L, 1250L, 1500L, 1620L, 2620L, 2870L), samples)
    }
}
