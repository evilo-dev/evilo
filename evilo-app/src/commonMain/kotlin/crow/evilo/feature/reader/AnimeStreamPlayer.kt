package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.home_error
import crow.evilo.app.resources.source_external_player_description
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/**
 * Platform-specific inline video player surface.
 * Returns true when an inline player is rendered on this platform; false falls back to the
 * styled external-player launcher card.
 */
@Composable
internal expect fun PlatformInlineStreamPlayer(
    url: String,
    headers: Map<String, String>,
    title: String,
    modifier: Modifier = Modifier,
): Boolean

@Composable
internal fun AnimeStreamContent(
    streams: List<MediaStream>,
    episodeTitle: String,
    session: MediaSourceSession,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (streams.isEmpty()) return
    var selectedIndex by remember(streams) { mutableIntStateOf(0) }
    val activeIndex = selectedIndex.coerceIn(0, streams.lastIndex)
    val activeStream = streams[activeIndex]
    val approvedRequest = remember(activeStream, session) {
        runCatching { session.approveStreamRequest(activeStream) }.getOrNull()
    }
    val externalUrl = remember(activeStream, session, approvedRequest) {
        runCatching { session.externalStreamUrl(activeStream) }.getOrNull() ?: approvedRequest?.url
    }
    val uriHandler = LocalUriHandler.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = null, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = EviloLayout.ContentMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(EviloSpacing.Large)
                .animateContentSize(EviloMotion.spatialSpec()),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = Triple(activeStream.url, activeStream.title, approvedRequest),
                transitionSpec = {
                    (fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.98f))
                        .togetherWith(fadeOut(EviloMotion.exitSpec()))
                },
                label = "stream-player",
            ) { (_, streamTitle, inlineRequest) ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                    ) {
                        val renderedInline = if (inlineRequest != null) {
                            PlatformInlineStreamPlayer(
                                url = inlineRequest.url,
                                headers = inlineRequest.headers,
                                title = streamTitle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                        } else false

                        if (!renderedInline) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                    modifier = Modifier.padding(EviloSpacing.Large),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.primaryContainer,
                                        modifier = Modifier.size(64.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = EviloIcons.Anime,
                                                contentDescription = episodeTitle,
                                                tint = colors.onPrimaryContainer,
                                                modifier = Modifier.size(30.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = episodeTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(Res.string.source_external_player_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = streamTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (inlineRequest != null) {
                                    Text(
                                        text = inlineRequest.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (renderedInline) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            uriHandler.openUri(externalUrl ?: error("Stream URL is unavailable."))
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            toasts.show(
                                                (failure.message ?: failure.toString()).take(2000),
                                                title = errorTitle,
                                                error = true,
                                            )
                                        }
                                    },
                                ) { Text("External") }
                            } else {
                                Button(
                                    onClick = {
                                        try {
                                            uriHandler.openUri(externalUrl ?: error("Stream URL is unavailable."))
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            toasts.show(
                                                (failure.message ?: failure.toString()).take(2000),
                                                title = errorTitle,
                                                error = true,
                                            )
                                        }
                                    },
                                ) { Text(streamTitle) }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = streams.size > 1,
                enter = fadeIn(EviloMotion.componentSpec()),
                exit = fadeOut(EviloMotion.exitSpec()),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    streams.forEachIndexed { idx, stream ->
                        val selected = idx == activeIndex
                        val bg by animateColorAsState(
                            if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                            EviloMotion.componentSpec(),
                            label = "stream-chip-bg",
                        )
                        val fg by animateColorAsState(
                            if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            EviloMotion.componentSpec(),
                            label = "stream-chip-fg",
                        )
                        FilledTonalButton(
                            onClick = { selectedIndex = idx },
                            shape = CircleShape,
                        ) {
                            Text(stream.title, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        // Ensure bg is read for smooth transition tracking
                        @Suppress("UNUSED_EXPRESSION")
                        bg
                    }
                }
            }
        }
    }
}
