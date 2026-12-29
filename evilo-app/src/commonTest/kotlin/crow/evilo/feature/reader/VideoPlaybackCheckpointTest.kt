package crow.evilo.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoPlaybackCheckpointTest {
    @Test
    fun oneMinuteOfPlaybackRecordsTwentyUpdatesPlusTheExactExitPosition() {
        for (interval in listOf(250L, 750L)) {
            val session = VideoPlaybackSession()
            session.restore("episode", null)
            val player = session.controller
            player.isPlaying = true
            player.isBuffering = false
            val writes = (interval..60_000L step interval).filter { now ->
                player.reportPosition(now)
                session.takeProgress(player, now)
            }
            assertEquals(20, writes.size)
            assertEquals(interval, writes.first())
            assertTrue(session.takeProgress(player, 60_000L, force = true))
            assertFalse(session.takeProgress(player, 60_000L, force = true))
            session.select(1)
            assertEquals(60_000L, session.controller.startPositionMs)
            assertFalse(session.takeProgress(player, 60_001L, force = true))
        }
    }

    @Test
    fun pauseDuringRebufferingCapturesLastValidPositionBeforeNativePause() {
        val session = VideoPlaybackSession()
        session.restore("episode", null)
        val player = session.controller
        player.isPlaying = true
        player.isBuffering = false
        player.reportPosition(1_000L)
        assertTrue(session.takeProgress(player, 1_000L))
        player.reportPosition(1_800L)
        assertFalse(session.takeProgress(player, 1_800L))
        player.isBuffering = true
        player.reportPosition(0L)
        player.pause()
        assertTrue(session.takeProgress(player, 1_850L))
        assertEquals(1_800L, player.positionMs)
        assertFalse(session.takeProgress(player, 1_900L, force = true))
        session.select(1)
        assertFalse(session.controller.startPlaying)
        assertEquals(1_800L, session.controller.startPositionMs)
    }

    @Test
    fun recordsFirstNonZeroImmediatelyAndThrottlesContinuousPlayback() {
        val session = VideoPlaybackSession()
        session.restore("episode", null)
        val player = session.controller
        player.isPlaying = true
        player.isBuffering = false

        player.reportPosition(0L)
        assertFalse(session.takeProgress(player, 100L))

        player.reportPosition(1_000L)
        assertTrue(session.takeProgress(player, 1_000L))

        player.reportPosition(2_500L)
        assertFalse(session.takeProgress(player, 2_500L))

        player.reportPosition(3_999L)
        assertFalse(session.takeProgress(player, 3_999L))

        player.reportPosition(4_000L)
        assertTrue(session.takeProgress(player, 4_000L))
        assertFalse(session.takeProgress(player, 7_500L))
    }

    @Test
    fun flushesLatestProgressImmediatelyOnPauseWithoutDuplicates() {
        val session = VideoPlaybackSession()
        session.restore("episode", null)
        val player = session.controller
        player.isPlaying = true
        player.isBuffering = false

        player.reportPosition(1_000L)
        assertTrue(session.takeProgress(player, 1_000L))

        player.reportPosition(2_200L)
        assertFalse(session.takeProgress(player, 2_200L))

        player.reportPosition(2_400L)
        player.isPlaying = false
        assertTrue(session.takeProgress(player, 2_400L))
        assertFalse(session.takeProgress(player, 2_600L))
    }

    @Test
    fun flushesLatestProgressImmediatelyOnManualSeek() {
        val session = VideoPlaybackSession()
        session.restore("episode", null)
        val player = session.controller
        player.isPlaying = true
        player.isBuffering = false

        player.reportPosition(1_000L)
        assertTrue(session.takeProgress(player, 1_000L))

        player.seekTo(45_000L)
        assertTrue(session.takeProgress(player, 1_500L))
        assertFalse(session.takeProgress(player, 1_600L))

        player.reportPosition(46_000L)
        assertFalse(session.takeProgress(player, 2_500L))

        player.reportPosition(48_000L)
        assertTrue(session.takeProgress(player, 4_500L))
    }
}
