package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackProgressPollerTest {
    @Test
    fun controlVisibilityAndPlaybackIntentDetermineThePollingMode() {
        val player = AnimeVideoController()
        player.controlsVisible = true
        assertEquals(PlaybackPolling.VISIBLE, player.pollingMode)
        player.isBuffering = false
        player.isPlaying = true
        player.controlsVisible = false
        assertEquals(PlaybackPolling.HIDDEN, player.pollingMode)
        player.overlayObscured = true
        player.controlsVisible = true
        assertEquals(PlaybackPolling.HIDDEN, player.pollingMode)
        player.overlayObscured = false
        assertEquals(PlaybackPolling.VISIBLE, player.pollingMode)
        player.pause()
        player.isPlaying = false
        assertEquals(PlaybackPolling.IDLE, player.pollingMode)
        player.play()
        player.isBuffering = true
        assertEquals(PlaybackPolling.VISIBLE, player.pollingMode)
        player.errorMessage = "offline"
        assertEquals(PlaybackPolling.IDLE, player.pollingMode)
        player.errorMessage = null
        player.markEnded()
        assertEquals(PlaybackPolling.IDLE, player.pollingMode)
    }

    @Test
    fun delayedNativePauseSamplesTheActualStoppingFrame() = runTest {
        val session = VideoPlaybackSession().apply { restore("episode", null) }
        val player = session.controller.apply {
            isBuffering = false
            isPlaying = true
        }
        val modes = MutableStateFlow(player.pollingMode)
        val positions = mutableListOf<Long>()
        backgroundScope.launch {
            pollPlaybackProgress(modes) {
                player.reportPosition(10_000L + currentTime)
                if (session.takeProgress(player, currentTime)) positions += player.positionMs
            }
        }
        advanceTimeBy(200L)
        player.pause()
        modes.value = player.pollingMode
        advanceTimeBy(80L)
        player.isPlaying = false
        modes.value = player.pollingMode
        advanceTimeBy(2_000L)
        assertEquals(listOf(10_000L, 10_280L), positions)
        assertEquals(PlaybackPolling.IDLE, player.pollingMode)
    }

    @Test
    fun adaptivePollingSwitchesIntervalsImmediatelyAndIgnoresDuplicates() = runTest {
        val polling = MutableSharedFlow<PlaybackPolling>()
        val samples = mutableListOf<Long>()
        backgroundScope.launch {
            pollPlaybackProgress(polling) { samples += currentTime }
        }
        runCurrent()

        polling.emit(PlaybackPolling.IDLE)
        runCurrent()
        polling.emit(PlaybackPolling.IDLE)
        advanceTimeBy(1_000L)
        assertEquals(emptyList(), samples)

        polling.emit(PlaybackPolling.VISIBLE)
        advanceTimeBy(100L)
        polling.emit(PlaybackPolling.VISIBLE)
        advanceTimeBy(450L)
        assertEquals(listOf(1_000L, 1_250L, 1_500L), samples)

        polling.emit(PlaybackPolling.HIDDEN)
        advanceTimeBy(300L)
        polling.emit(PlaybackPolling.HIDDEN)
        advanceTimeBy(1_250L)
        assertEquals(listOf(1_000L, 1_250L, 1_500L, 1_550L, 2_300L, 3_050L), samples)

        polling.emit(PlaybackPolling.VISIBLE)
        advanceTimeBy(300L)
        polling.emit(PlaybackPolling.IDLE)
        runCurrent()
        polling.emit(PlaybackPolling.IDLE)
        advanceTimeBy(1_000L)
        assertEquals(
            listOf(1_000L, 1_250L, 1_500L, 1_550L, 2_300L, 3_050L, 3_100L, 3_350L, 3_400L),
            samples,
        )
    }

    @Test
    fun hiddenToIdleFlushesOnceAndCancellationStopsWithoutTrailingSample() = runTest {
        val polling = MutableSharedFlow<PlaybackPolling>()
        val samples = mutableListOf<Long>()
        val job = backgroundScope.launch {
            pollPlaybackProgress(polling) { samples += currentTime }
        }
        runCurrent()

        polling.emit(PlaybackPolling.HIDDEN)
        advanceTimeBy(800L)
        polling.emit(PlaybackPolling.IDLE)
        runCurrent()
        advanceTimeBy(1_000L)
        assertEquals(listOf(0L, 750L, 800L), samples)

        polling.emit(PlaybackPolling.HIDDEN)
        advanceTimeBy(760L)
        job.cancel()
        runCurrent()
        advanceTimeBy(1_500L)
        assertEquals(listOf(0L, 750L, 800L, 1_800L, 2_550L), samples)
    }
}
