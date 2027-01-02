package crow.evilo.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIconButton
import crow.evilo.ui.EviloIconButtonStyle
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSectionHeader
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

internal fun chapterDisplayNumber(entry: ChapterEntry): String =
    entry.chapter.number?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
        ?: (entry.sourceIndex + 1).toString()

internal fun filterAndOrderChapters(
    entries: List<ChapterEntry>,
    rawQuery: String,
    reversed: Boolean,
    useDisplayTitle: Boolean,
    readFilter: ChapterReadFilter = ChapterReadFilter.ALL,
    readChapterIds: Set<String> = emptySet(),
    onlyDownloaded: Boolean = false,
    downloadedChapterIds: Set<String> = emptySet(),
): List<ChapterEntry> {
    val needle = rawQuery.trim()
    val filtered = if (needle.isEmpty() && readFilter == ChapterReadFilter.ALL && !onlyDownloaded) {
        entries
    } else {
        entries.filter { entry ->
            val title = if (useDisplayTitle) entry.displayTitle else entry.chapter.title
            (!onlyDownloaded || entry.chapter.id in downloadedChapterIds) &&
                readFilter.matches(entry.chapter.id, readChapterIds) &&
                (needle.isEmpty() || title.contains(needle, ignoreCase = true) ||
                    chapterDisplayNumber(entry).contains(needle, ignoreCase = true))
        }
    }
    return if (reversed) filtered.asReversed() else filtered
}

/** Retains original chapter indices. Selection dispatches once, after ordinary sheet dismissal. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderChapterPicker(
    state: MediaBrowserState,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    downloadedChapterIds: Set<String> = emptySet(),
    library: MediaLibraryStore? = null,
    work: MediaLibraryWorkKey? = null,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val readState: ChapterReadState? = if (library != null && work != null) {
        val toasts = LocalEviloToastState.current
        val readFailure = stringResource(Res.string.chapter_read_change_error)
        rememberChapterReadState(
            library = library,
            work = work,
            scope = scope,
            onFailure = { toasts.show(readFailure, error = true) },
        )
    } else null
    val latestState by rememberUpdatedState(state)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestDismiss by rememberUpdatedState(onDismiss)
    var selecting by remember { mutableStateOf(false) }
    var filterQuery by rememberSaveable(state.selectedItem?.id) { mutableStateOf("") }
    var reversed by rememberSaveable(state.selectedItem?.id) { mutableStateOf(false) }
    var readFilter by rememberSaveable(state.selectedItem?.id) { mutableStateOf(ChapterReadFilter.ALL) }
    var downloadedOnly by rememberSaveable(state.selectedItem?.id) { mutableStateOf(false) }
    val readChapterIds = readState?.readIds.orEmpty()
    val readFilterAvailable = readState?.isAvailable == true
    val effectiveReadFilter = if (readFilterAvailable) readFilter else ChapterReadFilter.ALL
    val projection = remember(state.chapters) { chapterGroups(state.chapters) }
    var selectedGroup by remember(state.selectedItem?.id) { mutableStateOf(projection.groupFor(state.chapterIndex ?: -1)) }
    val effectiveGroup = effectiveChapterGroup(projection.groups, selectedGroup)
    val groupEntries = remember(projection, effectiveGroup) { projection.entriesFor(effectiveGroup) }
    val showReadFilter = readFilterAvailable && groupEntries.isNotEmpty()
    val showDownloadedFilter = downloadedChapterIds.isNotEmpty() &&
        groupEntries.any { it.chapter.id in downloadedChapterIds }
    val effectiveDownloadedOnly = showDownloadedFilter && downloadedOnly
    LaunchedEffect(showDownloadedFilter) { if (!showDownloadedFilter) downloadedOnly = false }
    val filtersActive = filterQuery.isNotBlank() || effectiveReadFilter != ChapterReadFilter.ALL || effectiveDownloadedOnly
    val entries = remember(groupEntries, filterQuery, reversed, effectiveGroup, effectiveReadFilter,
        readChapterIds, effectiveDownloadedOnly, downloadedChapterIds) {
        filterAndOrderChapters(
            entries = groupEntries,
            rawQuery = filterQuery,
            reversed = reversed,
            useDisplayTitle = effectiveGroup != null,
            readFilter = effectiveReadFilter,
            readChapterIds = readChapterIds,
            onlyDownloaded = effectiveDownloadedOnly,
            downloadedChapterIds = downloadedChapterIds,
        )
    }
    LaunchedEffect(effectiveGroup, reversed, state.chapterIndex, filterQuery.isBlank(), effectiveReadFilter,
        effectiveDownloadedOnly) {
        if (entries.isEmpty()) return@LaunchedEffect
        val targetRow = if (filterQuery.isBlank() && effectiveReadFilter == ChapterReadFilter.ALL &&
            !effectiveDownloadedOnly) {
            entries.indexOfFirst { it.sourceIndex == state.chapterIndex }.coerceAtLeast(0)
        } else {
            0
        }
        list.scrollToItem(targetRow)
    }
    val currentTitle = state.chapterIndex?.let { projection.entries.getOrNull(it) }
        ?.displayTitle?.takeIf { it.isNotBlank() }
    val headerSubtitle = currentTitle?.let { stringResource(Res.string.reader_chapter_now_reading, it) }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (!selecting) onDismiss() }, sheetState = sheet,
            sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
            contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
            scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
            dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
            tonalElevation = 0.dp,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current)) {
            Column(Modifier.fillMaxWidth()) {
                EviloSectionHeader(
                    title = stringResource(Res.string.plan_chapter_picker),
                    count = entries.size.toString(),
                    subtitle = headerSubtitle,
                    modifier = Modifier.padding(start = EviloSpacing.Large, end = EviloSpacing.Small,
                        top = EviloSpacing.ExtraSmall, bottom = EviloSpacing.Small),
                    trailing = {
                        EviloIconButton(
                            icon = EviloIcons.Close,
                            contentDescription = stringResource(Res.string.home_cancel),
                            onClick = onDismiss,
                            enabled = !selecting,
                            style = EviloIconButtonStyle.PLAIN,
                        )
                    },
                    titleMaxLines = 1,
                    subtitleMaxLines = 1,
                )
                if (groupEntries.size > 1 || filterQuery.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.ExtraSmall),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        EviloSearchField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            hint = stringResource(Res.string.reader_chapter_filter_hint),
                            modifier = Modifier.weight(1f),
                            enabled = !selecting,
                            showHistory = false, filled = true,
                        )
                        EviloIconButton(
                            icon = EviloIcons.Down, iconRotationDegrees = if (reversed) 180f else 0f,
                            contentDescription = stringResource(
                                if (reversed) Res.string.reader_chapter_order_desc else Res.string.reader_chapter_order_asc,
                            ),
                            onClick = { reversed = !reversed },
                            enabled = !selecting && !state.busy, style = EviloIconButtonStyle.FILLED,
                        )
                    }
                }
                ChapterGroupSelector(
                    projection.groups, effectiveGroup, { selectedGroup = it },
                    modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                    enabled = !selecting && !state.busy,
                )
                if (showReadFilter) {
                    ChapterReadFilterSelector(
                        selected = effectiveReadFilter,
                        onSelect = { readFilter = it },
                        enabled = !selecting && !state.busy,
                        modifier = Modifier.padding(bottom = EviloSpacing.Small),
                    )
                }
                if (showDownloadedFilter) {
                    ChapterDownloadedFilterSelector(
                        selected = effectiveDownloadedOnly,
                        onToggle = { downloadedOnly = it },
                        enabled = !selecting && !state.busy,
                        modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                if (entries.isEmpty() && filtersActive && groupEntries.isNotEmpty()) {
                    val emptyDescription = when {
                        effectiveDownloadedOnly && (filterQuery.isNotBlank() || effectiveReadFilter != ChapterReadFilter.ALL) ->
                            stringResource(Res.string.reader_chapter_filter_empty_downloaded_combined)
                        effectiveDownloadedOnly ->
                            stringResource(Res.string.reader_chapter_filter_empty_downloaded)
                        filterQuery.isNotBlank() && effectiveReadFilter != ChapterReadFilter.ALL ->
                            stringResource(Res.string.reader_chapter_filter_empty_combined)
                        filterQuery.isNotBlank() ->
                            stringResource(Res.string.reader_chapter_filter_empty_hint, filterQuery.trim())
                        effectiveReadFilter == ChapterReadFilter.UNREAD ->
                            stringResource(Res.string.reader_chapter_filter_empty_unread)
                        else -> stringResource(Res.string.reader_chapter_filter_empty_read)
                    }
                    EviloEmptyState(
                        icon = EviloIcons.Search,
                        title = stringResource(Res.string.reader_chapter_filter_empty),
                        description = emptyDescription,
                        modifier = Modifier.padding(horizontal = EviloSpacing.Large),
                        compact = true,
                    ) {
                        MediaDetailActionButton(
                            label = stringResource(Res.string.reader_chapter_clear_filters),
                            icon = null,
                            enabled = !selecting,
                            onClick = {
                                filterQuery = ""
                                readFilter = ChapterReadFilter.ALL
                                downloadedOnly = false
                            },
                        )
                    }
                } else {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        contentPadding = PaddingValues(vertical = EviloSpacing.Small),
                    ) {
                        itemsIndexed(entries, key = { _, entry -> "${entry.sourceIndex}:${entry.chapter.id}" }) { rowIndex, entry ->
                            val index = entry.sourceIndex
                            val chapter = entry.chapter
                            val current = index == state.chapterIndex
                            val displayTitle = if (effectiveGroup == null) chapter.title else entry.displayTitle
                            val isRead = readState?.isRead(chapter.id) == true
                            Surface(
                                color = if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else Color.Transparent,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.ExtraSmall)
                                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())
                                    .heightIn(min = 64.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable(
                                        enabled = !state.busy && !selecting,
                                        role = Role.Button,
                                        onClickLabel = stringResource(Res.string.chapter_open_action),
                                    ) {
                                        if (!selecting && !latestState.busy) {
                                            selecting = true
                                            scope.launch {
                                                sheet.hide()
                                                if (!latestState.busy && latestState.chapters.getOrNull(index)?.id == chapter.id &&
                                                    latestState.chapters.getOrNull(index)?.itemId == chapter.itemId) {
                                                    latestDismiss()
                                                    if (index != latestState.chapterIndex) latestSelect(index)
                                                } else { selecting = false; latestDismiss() }
                                            }
                                        }
                                    }
                                    .semantics { selected = current },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.Small),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = if (current) MaterialTheme.colorScheme.surface
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ) {
                                        Box(
                                            Modifier.defaultMinSize(minWidth = 32.dp, minHeight = 28.dp)
                                                .padding(horizontal = EviloSpacing.Small),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                chapterDisplayNumber(entry),
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(EviloSpacing.Medium))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            crow.evilo.ui.displayText(displayTitle),
                                            modifier = Modifier.fillMaxWidth(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (readState != null || current) FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            if (readState != null) Text(
                                                stringResource(if (isRead) Res.string.chapter_read_state_read else Res.string.chapter_read_state_unread),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (current) Text(
                                                stringResource(Res.string.reader_current_chapter),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    if (chapter.id in downloadedChapterIds) {
                                        Icon(
                                            EviloIcons.Download,
                                            stringResource(Res.string.downloads_downloaded_chapter),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = EviloSpacing.ExtraSmall)
                                                .size(EviloLayout.InlineIconSize),
                                        )
                                    }
                                    if (readState != null) {
                                        ChapterReadToggle(
                                            read = isRead,
                                            pending = readState.isPending(chapter.id),
                                            enabled = !state.busy && !selecting,
                                            chapterTitle = displayTitle,
                                            onToggle = { readState.toggle(chapter.id) },
                                        )
                                    }
                                }
                            }
                            if (rowIndex < entries.lastIndex) {
                                HorizontalDivider(
                                    Modifier.padding(start = 56.dp, end = EviloSpacing.Large),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
