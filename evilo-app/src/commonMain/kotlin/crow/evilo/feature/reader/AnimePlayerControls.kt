package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AnimePlayerOverlay(
    visible: Boolean,
    fullscreen: Boolean,
    episodeTitle: String,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    controller: AnimeVideoController,
    onBack: () -> Unit,
    onSelectStream: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenExternal: (() -> Unit)?,
    onToggleFullscreen: () -> Unit,
    onSeekBy: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(EviloMotion.componentSpec()),
        exit = fadeOut(EviloMotion.exitSpec()),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f)),
        ) {
            // Top Bar
            val topInsets = if (fullscreen) {
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            } else {
                Modifier
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent),
                        ),
                    )
                    .then(topInsets)
                    .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            ) {
                val actionCount = 1 + (if (fullscreen) 1 else 0) + 1 + (if (onOpenExternal != null) 1 else 0)
                val streamMaxWidth = if (streams.size > 1) {
                    val itemCount = actionCount + 2
                    val gaps = EviloSpacing.ExtraSmall * (itemCount - 1)
                    val available = maxWidth - EviloLayout.MinimumTouchTarget * actionCount - gaps
                    (available - 80.dp).coerceIn(EviloLayout.MinimumTouchTarget, 120.dp)
                } else {
                    0.dp
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
                    }
                    Text(
                        text = episodeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (streams.size > 1) {
                        val activeStream = streams.getOrNull(activeStreamIndex)
                        val streamTitle = activeStream?.title ?: stringResource(Res.string.anime_stream_line)
                        val switchLabel = stringResource(Res.string.anime_switch_stream)
                        val currentState = stringResource(Res.string.anime_current_stream, streamTitle)
                        Box(
                            modifier = Modifier
                                .widthIn(min = EviloLayout.MinimumTouchTarget, max = streamMaxWidth)
                                .heightIn(min = EviloLayout.MinimumTouchTarget)
                                .clip(CircleShape)
                                .clickable(
                                    onClickLabel = switchLabel,
                                    role = Role.Button,
                                ) { onSelectStream((activeStreamIndex + 1) % streams.size) }
                                .semantics { stateDescription = currentState },
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.18f),
                                contentColor = Color.White,
                            ) {
                                Text(
                                    text = streamTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    if (fullscreen) {
                        IconButton(
                            onClick = onOpenEpisodes,
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Episodes, stringResource(Res.string.anime_tab_episodes), tint = Color.White)
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Settings, stringResource(Res.string.anime_player_settings), tint = Color.White)
                    }
                    if (onOpenExternal != null) {
                        IconButton(
                            onClick = onOpenExternal,
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Link, stringResource(Res.string.anime_external_player), tint = Color.White)
                        }
                    }
                }
            }

            // Center Controls: Rewind 10s, Play/Pause pill, Forward 10s
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Surface(
                    onClick = { onSeekBy(-10) },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = EviloIcons.Replay10,
                            contentDescription = stringResource(Res.string.anime_replay_10s),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Surface(
                    onClick = { controller.togglePlayPause() },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val centerState = when {
                            controller.isBuffering -> 0
                            controller.isPlaying -> 1
                            else -> 2
                        }
                        AnimatedContent(
                            targetState = centerState,
                            transitionSpec = {
                                (fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.8f)) togetherWith
                                    (fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.8f))
                            },
                            label = "anime-center-play-state",
                        ) { stateCode ->
                            when (stateCode) {
                                0 -> CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp),
                                )
                                1 -> Icon(
                                    imageVector = EviloIcons.Pause,
                                    contentDescription = stringResource(Res.string.anime_pause),
                                    modifier = Modifier.size(28.dp),
                                )
                                else -> Icon(
                                    imageVector = EviloIcons.Play,
                                    contentDescription = stringResource(Res.string.anime_play),
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }
                }

                Surface(
                    onClick = { onSeekBy(10) },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = EviloIcons.Forward10,
                            contentDescription = stringResource(Res.string.anime_forward_10s),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Bottom Bar: Time + MD3 Expressive Scrubber + Mute + Fullscreen
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .then(
                        if (fullscreen) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val compact = LocalDensity.current.fontScale > 1.3f || maxWidth < 320.dp
                    if (compact) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = formatVideoTime(controller.positionMs),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = Color.White,
                                )
                                Text(
                                    text = formatVideoTime(controller.durationMs),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            ) {
                                AnimeVideoScrubber(
                                    positionMs = controller.positionMs,
                                    bufferedMs = controller.bufferedMs,
                                    durationMs = controller.durationMs,
                                    onSeekTo = { controller.seekTo(it) },
                                    modifier = Modifier.weight(1f),
                                )
                                AnimeMuteButton(controller)
                                AnimeFullscreenButton(fullscreen, onToggleFullscreen)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            Text(
                                text = formatVideoTime(controller.positionMs),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = Color.White,
                            )
                            AnimeVideoScrubber(
                                positionMs = controller.positionMs,
                                bufferedMs = controller.bufferedMs,
                                durationMs = controller.durationMs,
                                onSeekTo = { controller.seekTo(it) },
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatVideoTime(controller.durationMs),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            AnimeMuteButton(controller)
                            AnimeFullscreenButton(fullscreen, onToggleFullscreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeMuteButton(controller: AnimeVideoController) {
    IconButton(
        onClick = { controller.setMuted(!controller.muted) },
        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(
            imageVector = if (controller.muted) EviloIcons.VolumeOff else EviloIcons.VolumeUp,
            contentDescription = stringResource(
                if (controller.muted) Res.string.anime_unmute else Res.string.anime_mute,
            ),
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun AnimeFullscreenButton(fullscreen: Boolean, onToggleFullscreen: () -> Unit) {
    IconButton(
        onClick = onToggleFullscreen,
        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(
            imageVector = if (fullscreen) EviloIcons.FullscreenExit else EviloIcons.Fullscreen,
            contentDescription = stringResource(
                if (fullscreen) Res.string.anime_fullscreen_exit else Res.string.anime_fullscreen_enter,
            ),
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * MD3 Expressive video scrubber: thick rounded track, buffered progress indicator,
 * vertical pill thumb that morphs while dragging, floating time tooltip on drag, zero jump frames.
 */
@Composable
private fun AnimeVideoScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableIntStateOf(1) }

    val activeFraction = if (dragging) dragFraction else (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 8.dp else 5.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-track-h",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (dragging) 22.dp else 16.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-thumb-h",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (dragging) 6.dp else 4.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-thumb-w",
    )

    val activeColor = MaterialTheme.colorScheme.primary
    val bufferedColor = Color.White.copy(alpha = 0.45f)
    val inactiveColor = Color.White.copy(alpha = 0.22f)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestDuration by rememberUpdatedState(durationMs)
    val progressLabel = stringResource(Res.string.anime_progress)
    LaunchedEffect(durationMs <= 0L) {
        if (durationMs <= 0L) dragging = false
    }

    Box(
        modifier = modifier
            .height(EviloLayout.MinimumTouchTarget)
            .semantics {
                contentDescription = progressLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f,
                    range = 0f..1f,
                )
                if (durationMs <= 0L) {
                    disabled()
                } else {
                    setProgress { value ->
                        val duration = latestDuration
                        if (duration <= 0L) {
                            false
                        } else {
                            latestOnSeekTo((value.coerceIn(0f, 1f) * duration).roundToLong())
                            true
                        }
                    }
                }
            }
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dur = latestDuration
                    if (dur > 0L) {
                        val frac = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnSeekTo((frac * dur).roundToLong())
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (latestDuration <= 0L) return@detectHorizontalDragGestures
                        dragging = true
                        dragFraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (!dragging || latestDuration <= 0L) return@detectHorizontalDragGestures
                        change.consume()
                        dragFraction = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        if (!dragging) return@detectHorizontalDragGestures
                        val dur = latestDuration
                        val target = (dragFraction * dur).roundToLong()
                        dragging = false
                        if (dur > 0L) latestOnSeekTo(target)
                    },
                    onDragCancel = {
                        dragging = false
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Floating time tooltip while dragging
        val previewMs = (dragFraction * durationMs.coerceAtLeast(0L)).roundToLong()
        val tooltipX = (dragFraction * trackWidthPx).roundToInt()
        AnimatedVisibility(
            visible = dragging && durationMs > 0L,
            enter = fadeIn(EviloMotion.componentSpec()),
            exit = fadeOut(EviloMotion.exitSpec()),
            modifier = Modifier
                .offset {
                    val approxHalfWidth = with(density) { 28.dp.roundToPx() }
                    IntOffset(
                        x = (tooltipX - approxHalfWidth).coerceIn(0, (trackWidthPx - approxHalfWidth * 2).coerceAtLeast(0)),
                        y = with(density) { (-34).dp.roundToPx() },
                    )
                },
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.85f),
                contentColor = Color.White,
            ) {
                Text(
                    text = formatVideoTime(previewMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            val cy = size.height / 2f
            val th = trackHeight.toPx()
            val radius = CornerRadius(th / 2f, th / 2f)

            // Inactive background track
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, cy - th / 2f),
                size = Size(size.width, th),
                cornerRadius = radius,
            )
            // Buffered track
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = bufferedColor,
                    topLeft = Offset(0f, cy - th / 2f),
                    size = Size(size.width * bufferedFraction, th),
                    cornerRadius = radius,
                )
            }
            // Active played track
            val playedWidth = (size.width * activeFraction).coerceIn(0f, size.width)
            if (playedWidth > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, cy - th / 2f),
                    size = Size(playedWidth, th),
                    cornerRadius = radius,
                )
            }
            // Vertical pill thumb
            val tw = thumbWidth.toPx()
            val tHeight = thumbHeight.toPx()
            val thumbX = playedWidth.coerceIn(tw / 2f, (size.width - tw / 2f).coerceAtLeast(tw / 2f))
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbX - tw / 2f, cy - tHeight / 2f),
                size = Size(tw, tHeight),
                cornerRadius = CornerRadius(tw / 2f, tw / 2f),
            )
        }
    }
}
