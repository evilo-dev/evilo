package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import crow.evilo.model.MediaStream
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal enum class VideoScaleMode { FIT, FILL, ZOOM }

@Stable
internal class AnimeVideoController(
    val startPositionMs: Long = 0L,
    val startPlaying: Boolean = true,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    var ended by mutableStateOf(false)
        private set

    fun markEnded() {
        if (ended || errorMessage != null) return
        ended = true
        requestedPlay = false
        isPlaying = false
        isBuffering = false
        if (durationMs > 0) positionMs = durationMs
    }

    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(true)
    // A player can stop producing frames while it is still trying to play.
    private var requestedPlay by mutableStateOf<Boolean?>(null)
    val playWhenReady: Boolean
        get() = !ended && (requestedPlay ?: (isPlaying || (isBuffering || errorMessage != null) && startPlaying))
    var positionMs by mutableLongStateOf(startPositionMs)
        private set
    var seekRevision by mutableIntStateOf(0)
        private set
    private var pendingSeek: TimeMark? = null
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var playbackSpeed by mutableFloatStateOf(1f)
        internal set
    private var _muted by mutableStateOf(false)
    val muted: Boolean get() = _muted
    private var _scaleMode by mutableStateOf(VideoScaleMode.FIT)
    val scaleMode: VideoScaleMode get() = _scaleMode
    var errorMessage by mutableStateOf<String?>(null)
    var fallbackHint by mutableStateOf<String?>(null)
    var inlineSupported by mutableStateOf(false)
    var usesNativeControls by mutableStateOf(false)
    var overlayObscured by mutableStateOf(false)
    var controlsVisible by mutableStateOf(false)
    val activePollingMode: PlaybackPolling
        get() = if (controlsVisible && !overlayObscured) PlaybackPolling.VISIBLE else PlaybackPolling.HIDDEN
    // Wait for the backend to stop before taking the final sample of an asynchronous pause.
    val pollingMode: PlaybackPolling
        get() = when {
            ended || errorMessage != null -> PlaybackPolling.IDLE
            isPlaying || (playWhenReady && isBuffering) -> activePollingMode
            else -> PlaybackPolling.IDLE
        }

    internal var onPlay: (() -> Unit)? = null
    internal var onPause: (() -> Unit)? = null
    internal var onSamplePosition: (() -> Unit)? = null
    internal var onSeekTo: ((Long) -> Unit)? = null
    internal var onSetSpeed: ((Float) -> Unit)? = null
    internal var onSetMuted: ((Boolean) -> Unit)? = null
    internal var onSetScaleMode: ((VideoScaleMode) -> Unit)? = null

    fun play() {
        if (ended) seekTo(0L)
        requestedPlay = true
        onPlay?.invoke()
    }

    fun pause() {
        requestedPlay = false
        onPause?.invoke()
    }

    fun togglePlayPause() {
        if (playWhenReady) pause() else play()
    }

    fun reportPlayWhenReady(play: Boolean) {
        requestedPlay = play
    }

    fun reportPosition(ms: Long) {
        // Native players can report zero before restoring the episode's start position.
        if (ended || errorMessage != null || isBuffering || ms < 0L) return
        pendingSeek?.let { request ->
            // A synchronous read right after an asynchronous seek can still see the old frame.
            // Allow normal playback drift and release the guard if the backend clamps the seek.
            val elapsed = request.elapsedNow().inWholeMilliseconds
            val advance = if (playWhenReady) (elapsed * playbackSpeed).toLong() else 0L
            if (elapsed < 1_500L && ms - positionMs !in 0L..(advance + 100L)) return
            pendingSeek = null
        }
        if (ms > 0L) positionMs = ms
    }

    fun seekTo(ms: Long) {
        reportSeek(ms)
        val seek = onSeekTo ?: return
        pendingSeek = clock.markNow()
        seek(positionMs)
    }

    fun reportSeek(ms: Long) {
        pendingSeek = null
        ended = false
        positionMs = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        seekRevision++
    }

    fun seekBy(deltaMs: Long) {
        seekTo(positionMs + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4f)
        playbackSpeed = clamped
        onSetSpeed?.invoke(clamped)
    }

    fun setMuted(muted: Boolean) {
        _muted = muted
        onSetMuted?.invoke(muted)
    }

    fun setScaleMode(mode: VideoScaleMode) {
        _scaleMode = mode
        onSetScaleMode?.invoke(mode)
    }

    fun resetForSource() {
        pendingSeek = null
        requestedPlay = null
        isPlaying = false
        isBuffering = true
        ended = false
        positionMs = startPositionMs
        durationMs = 0L
        bufferedMs = 0L
        errorMessage = null
        fallbackHint = null
    }
}

/**
 * Platform-specific inline video player surface.
 * Returns true when an inline player is rendered on this platform; false falls back to the
 * sleek 16:9 theatre placeholder with external-player launch and stream URL copy.
 */
@Composable
internal expect fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier = Modifier,
): Boolean

internal fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0L) "$hours:$mm:$ss" else "$mm:$ss"
}

// Only the session can authorize handing a URL to another application or the clipboard.
internal fun externalPlaybackUrl(stream: MediaStream?, authorize: (MediaStream) -> String): String? {
    if (stream == null || stream.headers.isNotEmpty()) return null
    return approvedPlaybackRequest(stream, authorize)?.takeIf { it.isNotBlank() }
}

internal fun <T> approvedPlaybackRequest(stream: MediaStream, authorize: (MediaStream) -> T): T? {
    return try {
        authorize(stream)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
