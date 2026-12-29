package crow.evilo.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import crow.evilo.feature.library.MediaLibraryPosition
import kotlin.time.Clock

private const val VIDEO_PROGRESS_INTERVAL_MS = 3_000L

/** One episode owns the resume point. Each native player gets a fresh controller. */
internal class VideoPlaybackSession {
    var controller by mutableStateOf(AnimeVideoController())
        private set
    var streamIndex by mutableIntStateOf(0)
        private set
    var ready by mutableStateOf(false)
        private set
    private var writable = false
    private var lastPosition = 0L
    private var completed = false
    private var endHandled = false
    private var lastWriteMs: Long? = null
    private var lastSeekRevision = 0

    fun restore(chapterId: String, saved: MediaLibraryPosition?, writable: Boolean = true) {
        if (ready) return
        lastPosition = saved?.takeIf { it.chapterId == chapterId && !it.videoCompleted }
            ?.videoPositionMs?.coerceAtLeast(0L) ?: 0L
        controller = AnimeVideoController(lastPosition)
        this.writable = writable
        ready = true
    }

    fun select(index: Int) {
        if (index < 0 || index == streamIndex) return
        streamIndex = index
        replace(controller.playWhenReady)
    }

    fun retry() = replace(true)

    private fun replace(play: Boolean) {
        val old = controller
        val start = if (old.ended) 0L else old.positionMs
        controller = AnimeVideoController(start, play).apply {
            setSpeed(old.playbackSpeed)
            setMuted(old.muted)
            setScaleMode(old.scaleMode)
        }
        endHandled = false
        lastSeekRevision = 0
        lastWriteMs = null
    }

    fun takeProgress(
        source: AnimeVideoController,
        nowMs: Long = Clock.System.now().toEpochMilliseconds(),
        force: Boolean = false,
    ): Boolean {
        if (!writable || source !== controller || source.errorMessage != null) return false
        val sought = source.seekRevision != lastSeekRevision
        lastSeekRevision = source.seekRevision
        if (!sought && !source.ended && source.positionMs <= 0L) return false
        if (lastPosition == source.positionMs && completed == source.ended) return false
        val previous = lastWriteMs
        if (!force && !sought && !source.ended && source.playWhenReady) {
            if (source.isBuffering) return false
            if (source.isPlaying && previous != null && nowMs - previous in 0L until VIDEO_PROGRESS_INTERVAL_MS) return false
        }
        lastPosition = source.positionMs
        completed = source.ended
        lastWriteMs = nowMs
        return true
    }

    fun consumeEnd(source: AnimeVideoController): Boolean {
        if (source !== controller || !source.ended) {
            if (source === controller) endHandled = false
            return false
        }
        if (endHandled || source.errorMessage != null) return false
        endHandled = true
        return true
    }
}

internal fun ChapterGroups.nextEpisode(index: Int): Int? {
    val current = entries.getOrNull(index) ?: return null
    return entries.firstOrNull { it.sourceIndex > index && it.groupId == current.groupId &&
        it.chapter.itemId == current.chapter.itemId && it.chapter.id != current.chapter.id }?.sourceIndex
}
