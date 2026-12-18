package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource

internal data class AnimeCommentItem(
    val author: String,
    val content: String,
    val date: String,
)

private val AnimeCommentsJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun parseAnimeComments(raw: String?): List<AnimeCommentItem> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val element = AnimeCommentsJson.parseToJsonElement(raw)
        val array = element as? JsonArray ?: return emptyList()
        array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val content = obj["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (content.isEmpty()) return@mapNotNull null
            val author = obj["author"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "Anonymous" }
            val date = obj["date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            AnimeCommentItem(author = author, content = content, date = date)
        }
    }.getOrDefault(emptyList())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnimeEpisodesPanel(
    projection: ChapterGroups,
    effectiveGroup: ChapterGroupId?,
    entries: List<ChapterEntry>,
    currentChapterIndex: Int,
    busy: Boolean,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    onSelectGroup: (ChapterGroupId) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    onSelectStream: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
    ) {
        if (streams.size > 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EviloSpacing.Large)
                    .padding(top = EviloSpacing.Medium),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Text(
                    text = stringResource(Res.string.anime_stream_line),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    streams.forEachIndexed { idx, stream ->
                        val selected = idx == activeStreamIndex
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectStream(idx) },
                            label = { Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (selected) {
                                { Icon(EviloIcons.Check, null, Modifier.size(16.dp)) }
                            } else null,
                        )
                    }
                }
            }
        }

        if (projection.groups.size > 1) {
            ChapterGroupSelector(
                groups = projection.groups,
                selectedGroup = effectiveGroup,
                onSelect = onSelectGroup,
                enabled = !busy,
                modifier = Modifier.padding(top = if (streams.size > 1) 0.dp else EviloSpacing.Medium),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EviloSpacing.Large)
                .padding(
                    top = if (projection.groups.size > 1 || streams.size > 1) 0.dp else EviloSpacing.Medium,
                    bottom = EviloSpacing.ExtraLarge,
                ),
        ) {
            val columns = when {
                maxWidth >= 840.dp -> 6
                maxWidth >= 600.dp -> 5
                maxWidth >= 420.dp -> 4
                else -> 3
            }
            val spacing = EviloSpacing.Small
            val rows = remember(entries, columns) { entries.chunked(columns) }
            Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                rows.forEach { rowEntries ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                    ) {
                        rowEntries.forEach { entry ->
                            val selected = entry.sourceIndex == currentChapterIndex
                            val bg by animateColorAsState(
                                targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-bg",
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-fg",
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-border",
                            )
                            val label = if (effectiveGroup == null) entry.chapter.title else entry.displayTitle
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .border(EviloLayout.BorderWidth, borderColor, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !busy && !selected) { onSelectEpisode(entry.sourceIndex) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        repeat(columns - rowEntries.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AnimeCommentsPanel(
    comments: List<AnimeCommentItem>,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    if (comments.isEmpty()) {
        Box(
            modifier = modifier.padding(EviloSpacing.Large),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Icon(
                    imageVector = EviloIcons.Comment,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = stringResource(Res.string.anime_comments_empty),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(Res.string.anime_comments_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            items(comments) { comment ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(EviloSpacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = comment.author,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (comment.date.isNotBlank()) {
                                Text(
                                    text = comment.date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = comment.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                    }
                }
            }
        }
    }
}
