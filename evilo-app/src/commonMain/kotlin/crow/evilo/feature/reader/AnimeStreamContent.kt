package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.CancellationException
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun AnimeTheatreFallback(
    episodeTitle: String,
    streamTitle: String?,
    message: String,
    onOpenExternal: (() -> Unit)?,
    onCopyUrl: (() -> Unit)?,
    onRetry: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        modifier = Modifier.padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
    ) {
        Surface(
            shape = CircleShape,
            color = colors.primaryContainer.copy(alpha = 0.9f),
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = EviloIcons.Play,
                    contentDescription = episodeTitle,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = streamTitle?.takeIf { it.isNotBlank() } ?: episodeTitle,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null || onOpenExternal != null || onCopyUrl != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (onRetry != null) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.app_retry))
                    }
                }
                if (onOpenExternal != null) {
                    Button(
                        onClick = onOpenExternal,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Play, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.anime_external_player))
                    }
                }
                if (onCopyUrl != null) {
                    OutlinedButton(
                        onClick = onCopyUrl,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Link, null, Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.anime_copy_stream_url), color = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * Compact inline stream player for mixed chapters that embed a stream unit alongside text/images.
 */
@Composable
internal fun AnimeStreamContent(
    streams: List<MediaStream>,
    episodeTitle: String,
    session: MediaSourceSession,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (streams.isEmpty()) return
    val stream = streams.first()
    val playback = remember(session, stream) { VideoPlaybackSession() }
    val controller = playback.controller
    val approvedRequest = remember(session, stream, controller) {
        approvedPlaybackRequest(stream, session::approveStreamRequest)
    }
    val externalUrl = remember(session, stream, controller) {
        externalPlaybackUrl(stream, session::externalStreamUrl)
    }
    val uriHandler = LocalUriHandler.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)
    val active = LocalEviloPageActive.current
    val toggleLabel = stringResource(Res.string.reader_toggle_controls)

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(Modifier.animeStreamTapSemantics(active, toggleLabel, onTap)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val renderedInline = if (approvedRequest != null && controller.errorMessage == null) {
                key(controller) {
                    PlatformInlineVideoSurface(
                        url = approvedRequest.url,
                        headers = approvedRequest.headers,
                        title = episodeTitle,
                        controller = controller,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else false

            if (!renderedInline) {
                AnimeTheatreFallback(
                    episodeTitle = episodeTitle,
                    streamTitle = stream.title,
                    message = controller.errorMessage ?: controller.fallbackHint ?: stringResource(
                        if (approvedRequest == null) Res.string.video_unapproved else Res.string.source_external_player_description),
                    onRetry = if (controller.errorMessage != null || approvedRequest == null) ({ playback.retry() }) else null,
                    onOpenExternal = if (externalUrl != null) ({
                        try {
                            uriHandler.openUri(externalUrl)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            toasts.show((failure.message ?: failure.toString()).take(2000), title = errorTitle, error = true)
                        }
                    }) else null,
                    onCopyUrl = null,
                )
            }
        }
    }
}

internal fun Modifier.animeStreamTapSemantics(
    active: Boolean,
    label: String,
    onTap: () -> Unit,
): Modifier = if (active) {
    clickable(
        interactionSource = null,
        indication = null,
        onClickLabel = label,
        role = Role.Button,
        onClick = onTap,
    )
} else Modifier
