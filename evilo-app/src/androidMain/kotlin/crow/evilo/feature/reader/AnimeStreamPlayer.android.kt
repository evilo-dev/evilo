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
import kotlinx.coroutines.delay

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
    var videoWidth by remember(url) { mutableIntStateOf(0) }
    var videoHeight by remember(url) { mutableIntStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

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
                controller.isPlaying = isPlaying
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                    textureViewRef?.let { tv ->
                        applyTextureScale(tv, videoWidth, videoHeight, controller.scaleMode)
                    }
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
        controller.onPause = { player.pause() }
        controller.onSeekTo = { ms -> player.seekTo(ms) }
        controller.onSetSpeed = { speed -> player.playbackParameters = PlaybackParameters(speed) }
        controller.onSetMuted = { muted -> player.volume = if (muted) 0f else 1f }
        controller.onSetScaleMode = { mode ->
            textureViewRef?.let { tv ->
                applyTextureScale(tv, videoWidth, videoHeight, mode)
            }
        }

        player.playbackParameters = PlaybackParameters(controller.playbackSpeed)
        player.volume = if (controller.muted) 0f else 1f
        player.setMediaItem(MediaItem.fromUri(url), controller.startPositionMs)
        player.playWhenReady = controller.startPlaying && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        player.prepare()

        onDispose {
            controller.onPlay = null
            controller.onPause = null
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

    // Poll position and buffered progress every 250ms while playing or buffering.
    LaunchedEffect(player, controller) {
        while (true) {
            val dur = player.duration
            if (dur > 0L) controller.durationMs = dur
            controller.positionMs = player.currentPosition.coerceAtLeast(0L)
            controller.bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
            delay(250L)
        }
    }

    // Re-apply scale matrix whenever scaleMode or video dimensions change.
    LaunchedEffect(textureViewRef, videoWidth, videoHeight, controller.scaleMode) {
        textureViewRef?.let { tv ->
            applyTextureScale(tv, videoWidth, videoHeight, controller.scaleMode)
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    textureViewRef = this
                    addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                        applyTextureScale(view as TextureView, videoWidth, videoHeight, controller.scaleMode)
                    }
                    player.setVideoTextureView(this)
                }
            },
            update = { view ->
                textureViewRef = view
                player.setVideoTextureView(view)
                applyTextureScale(view, videoWidth, videoHeight, controller.scaleMode)
            },
        )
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
