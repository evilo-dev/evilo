package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.video_web_headers_unsupported
import crow.evilo.ui.eviloStringResource as stringResource

internal expect fun browserVideoMount(
    id: String,
    url: String,
    startSeconds: Double,
    autoPlay: Boolean,
    muted: Boolean,
    playbackRate: Double,
    objectFit: String,
    onPlay: (Boolean) -> Unit,
    onPaused: () -> Unit,
    onBuffering: (Boolean) -> Unit,
    onSeek: (Double) -> Unit,
    onProgress: (Double, Double, Double) -> Unit,
    onEnded: () -> Unit,
    onError: (String) -> Unit,
): Boolean

internal expect fun browserVideoLayout(
    id: String,
    leftPx: Double,
    topPx: Double,
    widthPx: Double,
    heightPx: Double,
    visible: Boolean,
)

internal expect fun browserVideoPlay(id: String)
internal expect fun browserVideoPause(id: String)
internal expect fun browserVideoSeek(id: String, seconds: Double)
internal expect fun browserVideoSetRate(id: String, rate: Double)
internal expect fun browserVideoSetMuted(id: String, muted: Boolean)
internal expect fun browserVideoSetObjectFit(id: String, objectFit: String)
internal expect fun browserVideoUnmount(id: String)

private var nextWebVideoId = 0

private fun VideoScaleMode.toCssObjectFit(): String = when (this) {
    VideoScaleMode.FIT -> "contain"
    VideoScaleMode.FILL -> "fill"
    VideoScaleMode.ZOOM -> "cover"
}

/**
 * Web inline video player backed by a positioned HTML5 `<video>` element.
 * Returns false whenever custom HTTP headers are required, because browsers cannot attach
 * arbitrary headers to `<video>` media requests.
 */
@Composable
internal actual fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier,
): Boolean {
    val headersUnsupported = stringResource(Res.string.video_web_headers_unsupported)
    if (headers.isNotEmpty()) {
        SideEffect {
            controller.usesNativeControls = false
            controller.fallbackHint = headersUnsupported
        }
        return false
    }

    val videoId = remember(url, controller) { "evilo-video-${++nextWebVideoId}" }
    val density = LocalDensity.current.density.toDouble().coerceAtLeast(1.0)
    var viewportRect by remember(videoId) { mutableStateOf<Rect?>(null) }
    var mounted by remember(videoId) { mutableStateOf(true) }

    SideEffect {
        controller.usesNativeControls = mounted
        controller.fallbackHint = null
    }

    DisposableEffect(videoId, url, controller) {
        controller.resetForSource()
        val ok = browserVideoMount(
            id = videoId,
            url = url,
            startSeconds = controller.startPositionMs / 1000.0,
            autoPlay = controller.startPlaying,
            muted = controller.muted,
            playbackRate = controller.playbackSpeed.toDouble(),
            objectFit = controller.scaleMode.toCssObjectFit(),
            onPlay = { playing ->
                controller.reportPlayWhenReady(true)
                controller.isPlaying = playing
            },
            onPaused = {
                controller.reportPlayWhenReady(false)
                controller.isPlaying = false
            },
            onBuffering = { buffering ->
                controller.isBuffering = buffering
                if (buffering) controller.isPlaying = false
            },
            onSeek = { seconds ->
                if (seconds.isFinite() && seconds >= 0.0) controller.reportSeek((seconds * 1000.0).toLong())
            },
            onProgress = { positionSec, durationSec, bufferedSec ->
                if (durationSec.isFinite() && durationSec > 0.0) {
                    controller.durationMs = (durationSec * 1000.0).toLong()
                }
                if (positionSec.isFinite() && positionSec >= 0.0) {
                    controller.reportPosition((positionSec * 1000.0).toLong())
                }
                if (bufferedSec.isFinite() && bufferedSec >= 0.0) {
                    controller.bufferedMs = (bufferedSec * 1000.0).toLong()
                }
            },
            onEnded = {
                controller.markEnded()
            },
            onError = { message ->
                controller.isBuffering = false
                controller.isPlaying = false
                controller.errorMessage = message.ifBlank { "Playback failed" }
            },
        )
        mounted = ok
        if (ok) {
            controller.onPlay = { browserVideoPlay(videoId) }
            controller.onPause = { browserVideoPause(videoId) }
            controller.onSeekTo = { ms -> browserVideoSeek(videoId, ms / 1000.0) }
            controller.onSetSpeed = { speed -> browserVideoSetRate(videoId, speed.toDouble()) }
            controller.onSetMuted = { muted -> browserVideoSetMuted(videoId, muted) }
            controller.onSetScaleMode = { mode -> browserVideoSetObjectFit(videoId, mode.toCssObjectFit()) }
        }
        onDispose {
            controller.onPlay = null
            controller.onPause = null
            controller.onSeekTo = null
            controller.onSetSpeed = null
            controller.onSetMuted = null
            controller.onSetScaleMode = null
            controller.usesNativeControls = false
            browserVideoUnmount(videoId)
        }
    }

    LaunchedEffect(videoId, viewportRect, controller.overlayObscured, density, mounted) {
        if (!mounted) return@LaunchedEffect
        val rect = viewportRect
        val visible = rect != null && rect.width > 0f && rect.height > 0f && !controller.overlayObscured
        if (rect != null) {
            browserVideoLayout(
                id = videoId,
                leftPx = rect.left / density,
                topPx = rect.top / density,
                widthPx = rect.width / density,
                heightPx = rect.height / density,
                visible = visible,
            )
        } else {
            browserVideoLayout(videoId, 0.0, 0.0, 0.0, 0.0, false)
        }
    }

    if (!mounted) return false

    Box(
        modifier = modifier
            .background(Color.Black)
            .onGloballyPositioned { coords ->
                viewportRect = coords.boundsInWindow()
            },
    )
    return true
}
