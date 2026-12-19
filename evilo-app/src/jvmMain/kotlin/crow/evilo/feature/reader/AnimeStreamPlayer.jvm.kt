package crow.evilo.feature.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.video_desktop_vlc_missing
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.awt.GraphicsEnvironment
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

private object DesktopVlcAvailability {
    val available: Boolean by lazy {
        if (GraphicsEnvironment.isHeadless()) return@lazy false
        try {
            NativeDiscovery().discover()
        } catch (_: Throwable) {
            false
        }
    }
}

private fun vlcMediaOptions(headers: Map<String, String>, startPositionMs: Long): List<String>? {
    val options = mutableListOf<String>()
    for ((rawKey, rawValue) in headers) {
        if (rawValue.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        when (rawKey.lowercase()) {
            "user-agent" -> options += ":http-user-agent=$rawValue"
            "referer" -> options += ":http-referrer=$rawValue"
            else -> return null
        }
    }
    if (startPositionMs > 0L) {
        options += ":start-time=${startPositionMs / 1000.0}"
    }
    return options
}

@Composable
internal actual fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier,
): Boolean {
    val vlcMissingHint = stringResource(Res.string.video_desktop_vlc_missing)
    val mediaOptions = remember(headers, controller.startPositionMs) {
        vlcMediaOptions(headers, controller.startPositionMs)
    }
    if (!DesktopVlcAvailability.available) {
        SideEffect {
            controller.usesNativeControls = false
            controller.fallbackHint = vlcMissingHint
        }
        return false
    }
    if (mediaOptions == null) {
        SideEffect {
            controller.usesNativeControls = false
            controller.fallbackHint = null
        }
        return false
    }

    var currentFrame by remember(url, controller) { mutableStateOf<ImageBitmap?>(null) }
    var initFailed by remember(url, controller) { mutableStateOf(false) }

    val session = remember(url, headers, controller) {
        try {
            val factory = MediaPlayerFactory("--no-video-title-show", "--quiet")
            val player = factory.mediaPlayers().newEmbeddedMediaPlayer()
            DesktopVlcPlayerHolder(factory, player)
        } catch (_: Throwable) {
            null
        }
    }

    if (session == null || initFailed) {
        SideEffect {
            controller.usesNativeControls = false
            controller.fallbackHint = vlcMissingHint
        }
        return false
    }

    SideEffect {
        controller.usesNativeControls = false
        controller.fallbackHint = null
    }

    DisposableEffect(session, url, controller) {
        controller.resetForSource()
        val disposed = AtomicBoolean(false)
        val player = session.player

        val bufferFormatCallback = object : BufferFormatCallbackAdapter() {
            override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat =
                RV32BufferFormat(sourceWidth.coerceAtLeast(1), sourceHeight.coerceAtLeast(1))
        }

        val renderCallback = object : RenderCallback {
            override fun lock(mediaPlayer: MediaPlayer) = Unit

            override fun display(
                mediaPlayer: MediaPlayer,
                nativeBuffers: Array<ByteBuffer>,
                bufferFormat: BufferFormat,
                displayWidth: Int,
                displayHeight: Int,
            ) {
                if (disposed.get() || nativeBuffers.isEmpty()) return
                val width = bufferFormat.width
                val height = bufferFormat.height
                if (width <= 0 || height <= 0) return
                val byteCount = width * height * 4
                val buffer: ByteBuffer = nativeBuffers[0].duplicate()
                if (buffer.remaining() < byteCount) return
                val pixels = ByteArray(byteCount)
                buffer.get(pixels)
                val bitmap = try {
                    val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
                    SkiaImage.makeRaster(info, pixels, width * 4).toComposeImageBitmap()
                } catch (_: Throwable) {
                    null
                } ?: return
                SwingUtilities.invokeLater {
                    if (!disposed.get()) currentFrame = bitmap
                }
            }

            override fun unlock(mediaPlayer: MediaPlayer) = Unit
        }

        val listener = object : MediaPlayerEventAdapter() {
            override fun playing(mediaPlayer: MediaPlayer) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) {
                        controller.isPlaying = true
                        controller.isBuffering = false
                    }
                }
            }

            override fun paused(mediaPlayer: MediaPlayer) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) controller.isPlaying = false
                }
            }

            override fun stopped(mediaPlayer: MediaPlayer) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) controller.isPlaying = false
                }
            }

            override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) controller.isBuffering = newCache < 100f
                }
            }

            override fun finished(mediaPlayer: MediaPlayer) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) controller.markEnded()
                }
            }

            override fun error(mediaPlayer: MediaPlayer) {
                SwingUtilities.invokeLater {
                    if (!disposed.get()) {
                        controller.isBuffering = false
                        controller.isPlaying = false
                        controller.errorMessage = "Playback failed"
                    }
                }
            }

            override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) {
                if (newLength > 0L) {
                    SwingUtilities.invokeLater {
                        if (!disposed.get()) controller.durationMs = newLength
                    }
                }
            }

            override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
                if (newTime >= 0L) {
                    SwingUtilities.invokeLater {
                        if (!disposed.get()) controller.positionMs = newTime
                    }
                }
            }
        }

        try {
            val videoSurface = session.factory.videoSurfaces().newVideoSurface(bufferFormatCallback, renderCallback, true)
            player.videoSurface().set(videoSurface)
            player.events().addMediaPlayerEventListener(listener)

            controller.onPlay = { runCatching { player.controls().play() } }
            controller.onPause = { runCatching { player.controls().pause() } }
            controller.onSeekTo = { ms -> runCatching { player.controls().setTime(ms) } }
            controller.onSetSpeed = { speed -> runCatching { player.controls().setRate(speed) } }
            controller.onSetMuted = { muted -> runCatching { player.audio().setMute(muted) } }
            controller.onSetScaleMode = null

            player.audio().setMute(controller.muted)
            player.controls().setRate(controller.playbackSpeed)
            val args = mediaOptions.toTypedArray()
            if (controller.startPlaying) {
                player.media().play(url, *args)
            } else {
                player.media().startPaused(url, *args)
            }
        } catch (_: Throwable) {
            initFailed = true
        }

        onDispose {
            disposed.set(true)
            controller.onPlay = null
            controller.onPause = null
            controller.onSeekTo = null
            controller.onSetSpeed = null
            controller.onSetMuted = null
            controller.onSetScaleMode = null
            currentFrame = null
            Thread({
                runCatching { player.events().removeMediaPlayerEventListener(listener) }
                runCatching { player.controls().stop() }
                runCatching { player.release() }
                runCatching { session.factory.release() }
            }, "evilo-vlcj-release").apply {
                isDaemon = true
                start()
            }
        }
    }

    LaunchedEffect(session, controller) {
        while (true) {
            runCatching {
                val length = session.player.status().length()
                if (length > 0L) controller.durationMs = length
                val time = session.player.status().time()
                if (time >= 0L) controller.positionMs = time
            }
            delay(250L)
        }
    }

    val contentScale = when (controller.scaleMode) {
        VideoScaleMode.FIT -> ContentScale.Fit
        VideoScaleMode.FILL -> ContentScale.FillBounds
        VideoScaleMode.ZOOM -> ContentScale.Crop
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        currentFrame?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = title,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    return true
}

private class DesktopVlcPlayerHolder(
    val factory: MediaPlayerFactory,
    val player: uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer,
)
