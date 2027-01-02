package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.LocalEviloPageActive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import crow.evilo.ui.eviloStringResource as stringResource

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
            val author = obj["author"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val date = obj["date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            AnimeCommentItem(author = author, content = content, date = date)
        }
    }.getOrDefault(emptyList())
}

internal fun animeEpisodeGridColumns(maxWidth: Dp): Int = when {
    maxWidth >= 840.dp -> 6
    maxWidth >= 600.dp -> 5
    maxWidth >= 420.dp -> 4
    else -> 3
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
    readState: ChapterReadState? = null,
    onSearchFocusChange: (Boolean) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val gridState = rememberLazyGridState()
    val enabled = !busy && LocalEviloPageActive.current
    val workId = projection.entries.firstOrNull()?.chapter?.itemId
    var query by rememberSaveable(workId) { mutableStateOf("") }
    var filter by rememberSaveable(workId) { mutableStateOf(ChapterReadFilter.ALL) }
    val readAvailable = readState?.isAvailable == true
    val effectiveFilter = if (readAvailable) filter else ChapterReadFilter.ALL
    val readIds = readState?.readIds.orEmpty()
    val filteredEntries = remember(entries, query, effectiveGroup, effectiveFilter, readIds) {
        filterAndOrderChapters(entries, query, reversed = false, useDisplayTitle = effectiveGroup != null,
            readFilter = effectiveFilter, readChapterIds = readIds)
    }
    val filtersActive = query.isNotBlank() || effectiveFilter != ChapterReadFilter.ALL
    val latestSearchFocus = rememberUpdatedState(onSearchFocusChange)
    DisposableEffect(Unit) { onDispose { latestSearchFocus.value(false) } }
    val hasStreams = streams.size > 1
    val hasGroups = projection.groups.size > 1
    val headerCount = (if (hasStreams) 1 else 0) + (if (hasGroups) 1 else 0)

    LaunchedEffect(currentChapterIndex, effectiveGroup, filteredEntries, headerCount, readAvailable) {
        val pos = filteredEntries.indexOfFirst { it.sourceIndex == currentChapterIndex }
        if (pos >= 0) {
            val targetIndex = headerCount + pos
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == targetIndex }) {
                if (EviloMotion.durationScale <= 0f) gridState.scrollToItem(targetIndex)
                else gridState.animateScrollToItem(targetIndex)
            }
        } else gridState.scrollToItem(0)
    }

    Column(modifier.fillMaxSize()) {
        // Keep the editor and watched choices available while the grid follows a distant episode.
        Surface(Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium)
            .animateContentSize(EviloMotion.spatialSpec()), shape = MaterialTheme.shapes.medium,
            color = colors.surfaceContainerLow.copy(alpha = 0.75f),
            border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.55f))) {
            Column(Modifier.fillMaxWidth().padding(EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloSearchField(query, { query = it }, stringResource(Res.string.episode_filter_search_hint),
                    enabled = enabled, showHistory = false, textFieldModifier = Modifier.onFocusChanged { latestSearchFocus.value(it.isFocused) })
                if (readAvailable) ChapterReadFilterSelector(filter, { filter = it }, enabled = enabled,
                    horizontalPadding = 0.dp, episode = true)
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val maxColumns = animeEpisodeGridColumns(maxWidth - EviloSpacing.Large * 2)
            val columns = if (readState != null) maxOf(1, maxColumns - 1) else maxColumns
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = EviloSpacing.Large,
                    end = EviloSpacing.Large,
                    top = EviloSpacing.Medium,
                    bottom = EviloSpacing.ExtraLarge,
                ),
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (hasStreams) {
                    item(key = "anime-streams", span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = EviloSpacing.Small),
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
                                        enabled = enabled,
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                        label = { Text(crow.evilo.ui.displayText(stream.title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = if (selected) {
                                            { Icon(EviloIcons.Check, null, Modifier.size(16.dp)) }
                                        } else null,
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasGroups) {
                    item(key = "anime-groups", span = { GridItemSpan(maxLineSpan) }) {
                        ChapterGroupSelector(
                            groups = projection.groups,
                            selectedGroup = effectiveGroup,
                            onSelect = onSelectGroup,
                            enabled = enabled,
                            horizontalPadding = 0.dp,
                            modifier = Modifier.padding(bottom = EviloSpacing.Small),
                        )
                    }
                }

                if (filteredEntries.isEmpty()) item(key = "anime-empty", span = { GridItemSpan(maxLineSpan) }) {
                    EviloEmptyState(EviloIcons.Episodes,
                        stringResource(if (filtersActive) Res.string.episode_filter_no_matches else Res.string.episode_filter_empty_group),
                        if (filtersActive) stringResource(Res.string.episode_filter_empty_hint) else "",
                        compact = true) {
                        if (filtersActive) EviloButton(stringResource(Res.string.reader_chapter_clear_filters),
                            onClick = { query = ""; filter = ChapterReadFilter.ALL }, icon = EviloIcons.Close, enabled = enabled)
                    }
                }
                items(filteredEntries, key = { "ep:${it.sourceIndex}:${it.chapter.id}" }) { entry ->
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
                    val label = crow.evilo.ui.displayText(if (effectiveGroup == null) entry.chapter.title else entry.displayTitle)
                    val isRead = readState?.isRead(entry.chapter.id) == true
                    val cellModifier = Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = EviloMotion.componentSpec(),
                            placementSpec = EviloMotion.spatialSpec(),
                            fadeOutSpec = EviloMotion.exitSpec(),
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(EviloLayout.BorderWidth, borderColor, RoundedCornerShape(12.dp))
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                        ) { if (!selected) onSelectEpisode(entry.sourceIndex) }
                    if (readState == null) {
                        Box(
                            modifier = cellModifier.heightIn(min = EviloLayout.MinimumTouchTarget)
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
                    } else {
                        Column(
                            modifier = cellModifier.heightIn(min = 64.dp)
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.labelLarge,
                                color = fg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isRead) Res.string.episode_watched_state_watched
                                        else Res.string.episode_watched_state_unwatched,
                                    ),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isRead) colors.primary else colors.onSurfaceVariant,
                                )
                                ChapterReadToggle(
                                    read = isRead,
                                    pending = readState.isPending(entry.chapter.id),
                                    enabled = enabled,
                                    chapterTitle = label,
                                    onToggle = { readState.toggle(entry.chapter.id) },
                                    episode = true,
                                )
                            }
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
                        val authorName = comment.author.ifBlank {
                            stringResource(Res.string.anime_comment_anonymous)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = authorName,
                                modifier = Modifier.weight(1f),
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
                                    maxLines = 1,
                                    softWrap = false,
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
