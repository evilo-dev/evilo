package crow.evilo.feature.reader

import android.graphics.Matrix
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

@OptIn(UnstableApi::class)
@Composable
internal actual fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier,
): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember(context, url, headers, controller) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
    }

    var videoWidth by remember(player) { mutableIntStateOf(0) }
    var videoHeight by remember(player) { mutableIntStateOf(0) }
    var textureViewRef by remember(player) { mutableStateOf<TextureView?>(null) }

    fun sampleProgress() {
        if (controller.ended) return
        player.duration.takeIf { it > 0L }?.let { controller.durationMs = it }
        controller.reportPosition(player.currentPosition)
        controller.bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
    }

    // Bind player commands and listener, and release cleanly on dispose.
    DisposableEffect(player, controller) {
        controller.resetForSource()

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                controller.isBuffering = playbackState == Player.STATE_BUFFERING
                val dur = player.duration
                if (dur > 0L) controller.durationMs = dur
                if (playbackState == Player.STATE_ENDED) controller.markEnded()
                controller.bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // The lifecycle can pause Media3 directly, before the polling coroutine runs.
                if (!isPlaying) sampleProgress()
                controller.isPlaying = isPlaying
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                controller.reportPlayWhenReady(player.playWhenReady)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                // A paused seek can complete without ever entering the polling loop.
                if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED)) sampleProgress()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                controller.isBuffering = false
                controller.isPlaying = false
                controller.errorMessage = error.localizedMessage ?: error.errorCodeName
            }
        }

        player.addListener(listener)

        controller.onPlay = { player.play() }
        controller.onSamplePosition = ::sampleProgress
        controller.onPause = { player.pause() }
        controller.onSeekTo = { ms -> player.seekTo(ms) }
        controller.onSetSpeed = { speed -> player.playbackParameters = PlaybackParameters(speed) }
        controller.onSetMuted = { muted -> player.volume = if (muted) 0f else 1f }
        player.playbackParameters = PlaybackParameters(controller.playbackSpeed)
        player.volume = if (controller.muted) 0f else 1f
        player.setMediaItem(MediaItem.fromUri(url), controller.startPositionMs)
        player.playWhenReady = controller.startPlaying && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        controller.reportPlayWhenReady(player.playWhenReady)
        player.prepare()

        onDispose {
            controller.onPlay = null
            controller.onPause = null
            controller.onSamplePosition = null
            controller.onSeekTo = null
            controller.onSetSpeed = null
            controller.onSetMuted = null
            controller.onSetScaleMode = null
            player.removeListener(listener)
            player.clearVideoTextureView(textureViewRef)
            player.release()
        }
    }

    // Pause when Activity/Lifecycle pauses.
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(player, controller) {
        pollPlaybackProgress(snapshotFlow { controller.pollingMode }, ::sampleProgress)
    }

    val mode = controller.scaleMode
    DisposableEffect(textureViewRef, videoWidth, videoHeight, mode) {
        val view = textureViewRef
        val listener = android.view.View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (view != null && (r - l != oldR - oldL || b - t != oldB - oldT)) {
                applyTextureScale(view, videoWidth, videoHeight, mode)
            }
        }
        if (view != null) {
            view.addOnLayoutChangeListener(listener)
            applyTextureScale(view, videoWidth, videoHeight, mode)
        }
        onDispose { view?.removeOnLayoutChangeListener(listener) }
    }

    Box(modifier = modifier.background(Color.Black)) {
        // Attach exactly once per player. Progress updates must not rebind the decoder surface.
        androidx.compose.runtime.key(player) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TextureView(ctx).also {
                        textureViewRef = it
                        player.setVideoTextureView(it)
                    }
                },
            )
        }
    }
    return true
}

private fun applyTextureScale(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    scaleMode: VideoScaleMode,
) {
    val viewWidth = textureView.width.toFloat()
    val viewHeight = textureView.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) {
        textureView.setTransform(Matrix())
        return
    }

    val viewRatio = viewWidth / viewHeight
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()

    var scaleX = 1f
    var scaleY = 1f
    when (scaleMode) {
        VideoScaleMode.FIT -> {
            if (videoRatio > viewRatio) {
                scaleY = viewRatio / videoRatio
            } else {
                scaleX = videoRatio / viewRatio
            }
        }
        VideoScaleMode.FILL -> {
            // Stretch to fill viewport exactly.
            scaleX = 1f
            scaleY = 1f
        }
        VideoScaleMode.ZOOM -> {
            if (videoRatio > viewRatio) {
                scaleX = videoRatio / viewRatio
            } else {
                scaleY = viewRatio / videoRatio
            }
        }
    }

    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    }
    textureView.setTransform(matrix)
}
