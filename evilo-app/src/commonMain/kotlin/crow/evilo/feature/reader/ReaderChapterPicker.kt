package crow.evilo.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloOrderToggle
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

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
): List<ChapterEntry> {
    val needle = rawQuery.trim()
    val filtered = if (needle.isEmpty() && readFilter == ChapterReadFilter.ALL) {
        entries
    } else {
        entries.filter { entry ->
            val title = if (useDisplayTitle) entry.displayTitle else entry.chapter.title
            readFilter.matches(entry.chapter.id, readChapterIds) &&
                (needle.isEmpty() || title.contains(needle, ignoreCase = true) ||
                    chapterDisplayNumber(entry).contains(needle, ignoreCase = true))
        }
    }
    return if (reversed) filtered.asReversed() else filtered
}

/** Retains original chapter indices. Selection dispatches once, after ordinary sheet dismissal. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val readChapterIds = readState?.readIds.orEmpty()
    val readFilterAvailable = readState?.isAvailable == true
    val effectiveReadFilter = if (readFilterAvailable) readFilter else ChapterReadFilter.ALL
    val projection = remember(state.chapters) { chapterGroups(state.chapters) }
    var selectedGroup by remember(state.selectedItem?.id) { mutableStateOf(projection.groupFor(state.chapterIndex ?: -1)) }
    val effectiveGroup = effectiveChapterGroup(projection.groups, selectedGroup)
    val groupEntries = remember(projection, effectiveGroup) { projection.entriesFor(effectiveGroup) }
    val showReadFilter = readFilterAvailable && groupEntries.isNotEmpty()
    val filtersActive = filterQuery.isNotBlank() || effectiveReadFilter != ChapterReadFilter.ALL
    val entries = remember(groupEntries, filterQuery, reversed, effectiveGroup, effectiveReadFilter, readChapterIds) {
        filterAndOrderChapters(
            entries = groupEntries,
            rawQuery = filterQuery,
            reversed = reversed,
            useDisplayTitle = effectiveGroup != null,
            readFilter = effectiveReadFilter,
            readChapterIds = readChapterIds,
        )
    }
    LaunchedEffect(effectiveGroup, reversed, state.chapterIndex, filterQuery.isBlank(), effectiveReadFilter) {
        if (entries.isEmpty()) return@LaunchedEffect
        val targetRow = if (filterQuery.isBlank() && effectiveReadFilter == ChapterReadFilter.ALL) {
            entries.indexOfFirst { it.sourceIndex == state.chapterIndex }.coerceAtLeast(0)
        } else {
            0
        }
        list.scrollToItem(targetRow)
    }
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
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (groupEntries.size > 1) {
                        EviloOrderToggle(
                            reversed = reversed,
                            enabled = !selecting,
                            onToggle = { reversed = !reversed },
                        )
                    } else {
                        androidx.compose.foundation.layout.Spacer(Modifier.size(1.dp))
                    }
                    TextButton(
                        onClick = onDismiss,
                        enabled = !selecting,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.home_cancel)) }
                }
                if (groupEntries.size > 1 || filterQuery.isNotEmpty()) {
                    EviloSearchField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        hint = stringResource(Res.string.reader_chapter_filter_hint),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Small),
                        enabled = !selecting,
                        showHistory = false,
                    )
                }
                ChapterGroupSelector(projection.groups, effectiveGroup, { selectedGroup = it }, enabled = !selecting && !state.busy)
                if (showReadFilter) {
                    ChapterReadFilterSelector(
                        selected = effectiveReadFilter,
                        onSelect = { readFilter = it },
                        enabled = !selecting && !state.busy,
                        modifier = Modifier.padding(vertical = EviloSpacing.Small),
                    )
                }
                if (entries.isEmpty() && filtersActive && groupEntries.isNotEmpty()) {
                    val emptyDescription = when {
                        filterQuery.isNotBlank() && effectiveReadFilter != ChapterReadFilter.ALL ->
                            stringResource(Res.string.reader_chapter_filter_empty_combined)
                        filterQuery.isNotBlank() ->
                            stringResource(Res.string.reader_chapter_filter_empty_hint, filterQuery.trim())
                        effectiveReadFilter == ChapterReadFilter.UNREAD ->
                            stringResource(Res.string.reader_chapter_filter_empty_unread)
                        else -> stringResource(Res.string.reader_chapter_filter_empty_read)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EviloEmptyState(
                            icon = EviloIcons.Search,
                            title = stringResource(Res.string.reader_chapter_filter_empty),
                            description = emptyDescription,
                        ) {
                            MediaDetailActionButton(
                                label = stringResource(Res.string.home_clear_filters),
                                icon = EviloIcons.Close,
                                enabled = !selecting,
                                onClick = {
                                    filterQuery = ""
                                    readFilter = ChapterReadFilter.ALL
                                },
                            )
                        }
                    }
                } else {
                    LazyColumn(state = list, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                        items(entries, key = { "${it.sourceIndex}:${it.chapter.id}" }) { entry ->
                            val index = entry.sourceIndex
                            val chapter = entry.chapter
                            val current = index == state.chapterIndex
                            val displayTitle = if (effectiveGroup == null) chapter.title else entry.displayTitle
                            val isRead = readState?.isRead(chapter.id) == true
                            Surface(
                                color = if (current) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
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
                                    .semantics { selected = current }) {
                                Row(Modifier.padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(displayTitle, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            if (readState != null) stringResource(
                                                Res.string.reader_chapter_number_status,
                                                chapterDisplayNumber(entry),
                                                stringResource(if (isRead) Res.string.chapter_read_state_read else Res.string.chapter_read_state_unread),
                                            ) else stringResource(Res.string.reader_chapter_number, chapterDisplayNumber(entry)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (chapter.id in downloadedChapterIds) {
                                        Icon(
                                            EviloIcons.Download,
                                            stringResource(Res.string.downloads_downloaded_chapter),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = EviloSpacing.Small),
                                        )
                                    }
                                    if (current) Icon(EviloIcons.Check, stringResource(Res.string.reader_current_chapter))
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
                        }
                    }
                }
            }
        }
    }
}
