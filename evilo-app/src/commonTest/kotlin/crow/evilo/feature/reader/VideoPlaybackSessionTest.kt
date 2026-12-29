package crow.evilo.feature.reader

import androidx.compose.ui.input.key.Key
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoPlaybackSessionTest {
    private val saved = MediaLibraryPosition("one", updatedAtEpochMillis = 10L, videoPositionMs = 4200L)

    @Test
    fun restoreOnlyMatchingUnfinishedEpisode() {
        fun start(id: String, completed: Boolean) = VideoPlaybackSession().apply {
            restore(id, saved.copy(videoCompleted = completed))
        }.controller.startPositionMs
        assertEquals(4200L, start("one", false))
        assertEquals(0L, start("two", false))
        assertEquals(0L, start("one", true))
    }

    @Test
    fun switchPreservesPauseAndSettingsAndRejectsOldCallbacks() {
        val session = VideoPlaybackSession()
        session.restore("one", saved)
        val old = session.controller
        old.isBuffering = false
        old.setMuted(true)
        old.setSpeed(1.5f)
        old.seekTo(5000L)
        session.select(1)
        assertEquals(5000L, session.controller.startPositionMs)
        assertFalse(session.controller.startPlaying)
        assertTrue(session.controller.muted)
        assertEquals(1.5f, session.controller.playbackSpeed)
        old.markEnded()
        assertFalse(session.consumeEnd(old))
        assertFalse(session.takeProgress(old))
        session.controller.errorMessage = "network"
        session.retry()
        assertTrue(session.controller.startPlaying)
        assertEquals(5000L, session.controller.startPositionMs)
        assertNull(session.controller.errorMessage)
    }

    @Test
    fun onlyNaturalEndAdvancesOnceAndReplaySeeksToZero() {
        val session = VideoPlaybackSession()
        session.restore("one", saved)
        val player = session.controller
        player.durationMs = 5000
        player.isBuffering = false
        player.seekTo(5000)
        assertFalse(session.consumeEnd(player))
        assertTrue(session.takeProgress(player))
        assertFalse(session.takeProgress(player))
        player.markEnded()
        assertTrue(session.takeProgress(player))
        assertTrue(session.consumeEnd(player))
        player.markEnded()
        assertFalse(session.consumeEnd(player))
        player.play()
        assertEquals(0L, player.positionMs)
        assertFalse(player.ended)
    }

    @Test
    fun bufferingFailuresAndUnavailableHistoryNeverReplaceSavedProgress() {
        val session = VideoPlaybackSession()
        session.restore("one", saved)
        val player = session.controller
        player.positionMs = 0
        assertFalse(session.takeProgress(player))
        player.errorMessage = "unavailable"
        session.retry()
        assertEquals(4200L, session.controller.startPositionMs)
        val readFailed = VideoPlaybackSession()
        readFailed.restore("one", null, writable = false)
        readFailed.controller.markEnded()
        assertFalse(readFailed.takeProgress(readFailed.controller))
    }

    @Test
    fun autoNextStaysInSourceGroupAndNeverWraps() {
        val item = MediaId("plugin", MediaKind.ANIME, "work")
        fun episode(id: String, group: String) = MediaChapter(item, id, id, "https://example.org/$id",
            extensions = mapOf("chapter.group.id" to group, "chapter.group.name" to group))
        val episodes = chapterGroups(listOf(episode("one", "a"), episode("dub", "b"), episode("two", "a")))
        assertEquals(2, episodes.nextEpisode(0))
        assertNull(episodes.nextEpisode(1))
        assertNull(episodes.nextEpisode(2))
    }

    @Test
    fun formatVideoTimeBoundaries() {
        assertEquals("00:00", formatVideoTime(Long.MIN_VALUE))
        assertEquals("00:00", formatVideoTime(-1L))
        assertEquals("00:00", formatVideoTime(0L))
        assertEquals("00:00", formatVideoTime(999L))
        assertEquals("00:01", formatVideoTime(1_000L))
        assertEquals("00:59", formatVideoTime(59_999L))
        assertEquals("01:00", formatVideoTime(60_000L))
        assertEquals("59:59", formatVideoTime(3_599_999L))
        assertEquals("1:00:00", formatVideoTime(3_600_000L))
        assertEquals("1:01:01", formatVideoTime(3_661_000L))
        assertEquals("100:00:00", formatVideoTime(360_000_000L))
        assertEquals("2562047788015:12:55", formatVideoTime(Long.MAX_VALUE))
    }

    @Test
    fun keyboardShortcutResolverMapsMediaKeysAndBlocksOverlaysOrModifiers() {
        assertEquals(AnimePlayerKeyAction.TOGGLE_PLAY_PAUSE, resolveAnimePlayerKeyAction(Key.Spacebar, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.TOGGLE_PLAY_PAUSE, resolveAnimePlayerKeyAction(Key.K, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.SEEK_BACKWARD, resolveAnimePlayerKeyAction(Key.DirectionLeft, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.SEEK_BACKWARD, resolveAnimePlayerKeyAction(Key.J, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.SEEK_FORWARD, resolveAnimePlayerKeyAction(Key.DirectionRight, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.SEEK_FORWARD, resolveAnimePlayerKeyAction(Key.L, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.TOGGLE_MUTE, resolveAnimePlayerKeyAction(Key.M, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.TOGGLE_FULLSCREEN, resolveAnimePlayerKeyAction(Key.F, active = true, overlayOpen = false, fullscreen = false))
        assertEquals(AnimePlayerKeyAction.EXIT_FULLSCREEN, resolveAnimePlayerKeyAction(Key.Escape, active = true, overlayOpen = false, fullscreen = true))
        assertNull(resolveAnimePlayerKeyAction(Key.Escape, active = true, overlayOpen = false, fullscreen = false))

        // Overlays, inactive pages, and modified shortcuts (e.g. Alt+Left browser back) must not be hijacked.
        assertNull(resolveAnimePlayerKeyAction(Key.Spacebar, active = false, overlayOpen = false, fullscreen = false))
        assertNull(resolveAnimePlayerKeyAction(Key.Spacebar, active = true, overlayOpen = true, fullscreen = false))
        assertNull(resolveAnimePlayerKeyAction(Key.DirectionLeft, active = true, overlayOpen = false, fullscreen = false, hasModifier = true))
        assertNull(resolveAnimePlayerKeyAction(Key.M, active = true, overlayOpen = true, fullscreen = false))
    }

    @Test
    fun episodeSearchDoesNotConsumeTypingAsPlaybackShortcuts() {
        for (key in listOf(Key.K, Key.M, Key.F, Key.J, Key.L, Key.Spacebar, Key.DirectionLeft, Key.DirectionRight)) {
            assertNull(resolveAnimePlayerKeyAction(key, active = true, overlayOpen = false,
                fullscreen = false, textInputFocused = true))
        }
        assertEquals(AnimePlayerKeyAction.TOGGLE_PLAY_PAUSE, resolveAnimePlayerKeyAction(Key.K,
            active = true, overlayOpen = false, fullscreen = false, textInputFocused = false))
    }
}
