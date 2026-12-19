package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Retains original chapter indices. Selection dispatches once, after ordinary sheet dismissal. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderChapterPicker(
    state: MediaBrowserState,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    downloadedChapterIds: Set<String> = emptySet(),
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val latestState by rememberUpdatedState(state)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestDismiss by rememberUpdatedState(onDismiss)
    var selecting by remember { mutableStateOf(false) }
    val projection = remember(state.chapters) { chapterGroups(state.chapters) }
    var selectedGroup by remember(state.selectedItem?.id) { mutableStateOf(projection.groupFor(state.chapterIndex ?: -1)) }
    val effectiveGroup = effectiveChapterGroup(projection.groups, selectedGroup)
    val entries = remember(projection, effectiveGroup) { projection.entriesFor(effectiveGroup) }
    LaunchedEffect(entries, state.chapterIndex) {
        val currentRow = entries.indexOfFirst { it.sourceIndex == state.chapterIndex }
        if (entries.isNotEmpty()) list.scrollToItem(currentRow.coerceAtLeast(0))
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
                Row(Modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Large),
                    horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !selecting) { Text(stringResource(Res.string.home_cancel)) }
                }
                ChapterGroupSelector(projection.groups, effectiveGroup, { selectedGroup = it }, enabled = !selecting && !state.busy)
                LazyColumn(state = list, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(entries, key = { "${it.sourceIndex}:${it.chapter.id}" }) { entry ->
                        val index = entry.sourceIndex
                        val chapter = entry.chapter
                        val current = index == state.chapterIndex
                        Surface(onClick = {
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
                        }, enabled = !state.busy && !selecting,
                            color = if (current) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                else androidx.compose.ui.graphics.Color.Transparent,
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics { selected = current }) {
                            Row(Modifier.padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (effectiveGroup == null) chapter.title else entry.displayTitle, style = MaterialTheme.typography.bodyLarge)
                                    Text(stringResource(Res.string.reader_chapter_number,
                                        chapter.number?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: (index + 1).toString()),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            }
                        }
                    }
                }
            }
        }
    }
}
