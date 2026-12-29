@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.CValue
import platform.AVFoundation.AVLayerVideoGravityResize
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.CoreGraphics.CGRect
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeGetEnd
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.AVFoundation.CMTimeRangeValue

@Composable
internal actual fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier,
): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val nsUrl = remember(url) { NSURL.URLWithString(url) } ?: return false

    val player = remember(nsUrl, headers, controller) {
        val options: Map<Any?, Any?> = if (headers.isNotEmpty()) {
            mapOf("AVURLAssetHTTPHeaderFieldsKey" to headers)
        } else {
            emptyMap()
        }
        val asset = AVURLAsset(uRL = nsUrl, options = options)
        val item = AVPlayerItem(asset = asset)
        AVPlayer(playerItem = item)
    }

    val containerView = remember(player) {
        IosVideoPlayerContainerView(player)
    }

    fun samplePosition() {
        val seconds = CMTimeGetSeconds(player.currentTime())
        if (seconds.isFinite()) controller.reportPosition((seconds * 1000.0).toLong())
    }

    DisposableEffect(player, controller) {
        controller.resetForSource()

        controller.onPlay = {
            player.play()
            if (controller.playbackSpeed != 1f) {
                player.rate = controller.playbackSpeed
            }
        }
        controller.onSamplePosition = ::samplePosition
        controller.onPause = {
            player.pause()
            samplePosition()
        }
        controller.onSeekTo = { ms ->
            val targetTime = CMTimeMakeWithSeconds(ms / 1000.0, preferredTimescale = 600)
            player.seekToTime(targetTime)
        }
        controller.onSetSpeed = { speed ->
            if (player.timeControlStatus == AVPlayerTimeControlStatusPlaying) {
                player.rate = speed
            }
        }
        controller.onSetMuted = { muted ->
            player.muted = muted
        }
        controller.onSetScaleMode = { mode ->
            containerView.updateGravity(mode)
        }

        player.muted = controller.muted
        containerView.updateGravity(controller.scaleMode)
        val center = NSNotificationCenter.defaultCenter
        val item = checkNotNull(player.currentItem)
        var attached = true
        val ended = center.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, item, NSOperationQueue.mainQueue) {
            if (attached) controller.markEnded()
        }
        val failed = center.addObserverForName(AVPlayerItemFailedToPlayToEndTimeNotification, item, NSOperationQueue.mainQueue) {
            if (attached) controller.errorMessage = item.error?.localizedDescription ?: "Playback failed"
        }
        if (controller.startPositionMs > 0) controller.onSeekTo?.invoke(controller.startPositionMs)
        if (controller.startPlaying && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            controller.play()
        } else {
            controller.reportPlayWhenReady(false)
        }

        onDispose {
            attached = false
            center.removeObserver(ended)
            center.removeObserver(failed)
            controller.onPlay = null
            controller.onPause = null
            controller.onSamplePosition = null
            controller.onSeekTo = null
            controller.onSetSpeed = null
            controller.onSetMuted = null
            controller.onSetScaleMode = null
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }

    LaunchedEffect(player, controller) {
        // AVPlayer readiness and timeControlStatus are sampled here, including a paused initial load.
        pollPlaybackProgress(snapshotFlow {
            if (controller.ended || controller.errorMessage != null ||
                (!controller.playWhenReady && !controller.isPlaying && !controller.isBuffering)) PlaybackPolling.IDLE
            else controller.activePollingMode
        }) {
            if (controller.ended || controller.errorMessage != null) return@pollPlaybackProgress
            val item = player.currentItem
            if (item != null) {
                when (item.status) {
                    AVPlayerItemStatusFailed -> {
                        controller.isBuffering = false
                        controller.isPlaying = false
                        controller.errorMessage = item.error?.localizedDescription ?: "Playback failed"
                    }
                    AVPlayerItemStatusReadyToPlay -> {
                        val status = player.timeControlStatus
                        val wasPlaying = controller.isPlaying
                        controller.isPlaying = status == AVPlayerTimeControlStatusPlaying
                        controller.isBuffering = status == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
                        if (wasPlaying && !controller.isPlaying && !controller.isBuffering) {
                            controller.reportPlayWhenReady(false)
                        }
                        val durationSec = CMTimeGetSeconds(item.duration)
                        if (durationSec.isFinite() && durationSec > 0.0) {
                            controller.durationMs = (durationSec * 1000.0).toLong()
                        }
                        samplePosition()
                        val ranges = item.loadedTimeRanges
                        val lastRange = ranges.lastOrNull() as? NSValue
                        if (lastRange != null) {
                            val endSec = CMTimeGetSeconds(CMTimeRangeGetEnd(lastRange.CMTimeRangeValue))
                            if (endSec.isFinite() && endSec >= 0.0) {
                                controller.bufferedMs = (endSec * 1000.0).toLong()
                            }
                        }
                    }
                }
            }
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        UIKitView(
            modifier = Modifier.fillMaxSize(),
            factory = { containerView },
            update = { view ->
                view.updateGravity(controller.scaleMode)
                view.layoutPlayerLayer()
            },
        )
    }
    return true
}

private class IosVideoPlayerContainerView(
    player: AVPlayer,
) : UIView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val playerLayer = AVPlayerLayer.playerLayerWithPlayer(player)

    init {
        backgroundColor = UIColor.blackColor
        playerLayer.videoGravity = AVLayerVideoGravityResizeAspect
        layer.addSublayer(playerLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        layoutPlayerLayer()
    }

    fun layoutPlayerLayer() {
        playerLayer.frame = bounds
    }

    fun updateGravity(mode: VideoScaleMode) {
        playerLayer.videoGravity = when (mode) {
            VideoScaleMode.FIT -> AVLayerVideoGravityResizeAspect
            VideoScaleMode.FILL -> AVLayerVideoGravityResize
            VideoScaleMode.ZOOM -> AVLayerVideoGravityResizeAspectFill
        }
    }
}
