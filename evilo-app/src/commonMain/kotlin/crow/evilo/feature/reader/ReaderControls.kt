package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.app.SessionImages
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloAppBarAction
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import crow.evilo.ui.eviloStringResource as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderToolbar(title: String, chapter: String, visible: Boolean, onBack: () -> Unit, onClose: () -> Unit,
    onSettings: () -> Unit, onChapters: () -> Unit, insets: WindowInsets,
    bookmarkState: ChapterBookmarkState? = null) {
    Surface(color = crow.evilo.ui.eviloAppBarColor(MaterialTheme.colorScheme),
        shadowElevation = if (visible) crow.evilo.ui.EviloElevation.AppBar else crow.evilo.ui.EviloElevation.Flat) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
        EviloBarTransition(visible) {
        TopAppBar(title = {
            Column {
                EviloEllipsisText(title, maxLines = 1, copyText = title, style = MaterialTheme.typography.titleMedium)
                EviloEllipsisText(chapter, maxLines = 1, copyText = chapter, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                Icon(EviloIcons.Back, stringResource(Res.string.source_back))
            }
        },
            actions = {
                IconButton(onClick = onChapters, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                    Icon(EviloIcons.Book, stringResource(Res.string.plan_chapter_picker))
                }
                EviloAppBarAction(bookmarkState != null) {
                    // Keep the last chapter's visual only for the exit; never dispatch to it.
                    var previous by remember { mutableStateOf(bookmarkState) }
                    androidx.compose.runtime.SideEffect { if (bookmarkState != null) previous = bookmarkState }
                    (bookmarkState ?: previous)?.let { ChapterBookmarkButton(it, enabled = visible && bookmarkState != null) }
                }
                IconButton(onClick = onSettings, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                    Icon(EviloIcons.Settings, stringResource(Res.string.reader_settings))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                    Icon(EviloIcons.Close, stringResource(Res.string.source_disconnect))
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent,
                scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent),
            windowInsets = WindowInsets(0, 0, 0, 0))
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovelReaderControls(
    state: MediaBrowserState,
    chapterTitle: String,
    position: State<Int>,
    count: Int,
    enabled: Boolean,
    onPage: (Int) -> Unit,
    onChapter: (Int) -> Unit,
    onChapters: () -> Unit,
    onSettings: () -> Unit,
    ttsSupported: Boolean = false,
    ttsActive: Boolean = false,
    onToggleTts: () -> Unit = {},
    searchAvailable: Boolean = false,
    searchActive: Boolean = false,
    onSearch: () -> Unit = {},
    onJump: () -> Unit = {},
    jumpEnabled: Boolean = true,
    onTranslate: (() -> Unit)? = null,
    translated: Boolean = false,
) {
    val chapter = state.chapterIndex ?: return
    val adjacent = remember(state.chapters, chapter) {
        chapterAdjacentIndex(state.chapters, chapter, -1) to chapterAdjacentIndex(state.chapters, chapter, 1)
    }
    val groupEntries = remember(state.chapters, chapter) {
        val projection = chapterGroups(state.chapters)
        val current = projection.entries.firstOrNull { it.sourceIndex == chapter }
        if (projection.groups.isEmpty()) projection.entries else projection.entries.filter { it.groupId == current?.groupId }
    }
    val groupPosition = groupEntries.indexOfFirst { it.sourceIndex == chapter }.coerceAtLeast(0)
    val labelIdentity = listOf(state.selectedItem?.id, state.chapters.getOrNull(chapter)?.id)
    var target by remember(state.chapterIndex, count, enabled) { mutableStateOf<Float?>(null) }
    val seekInteraction = remember(state.chapterIndex, count, enabled) {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    LaunchedEffect(seekInteraction) {
        seekInteraction.interactions.collect { event ->
            if (event is androidx.compose.foundation.interaction.DragInteraction.Cancel) target = null
        }
    }
    val scheme = MaterialTheme.colorScheme
    val displayPage = if (count > 0) {
        (target?.let { kotlin.math.round(it).toInt() } ?: position.value).coerceIn(0, count - 1) + 1
    } else 0
    val percent = if (count > 0) (displayPage * 100) / count.coerceAtLeast(1) else 0
    val progressLabel = stringResource(Res.string.reader_experience_seek)
    val progressState = stringResource(Res.string.reader_novel_position, displayPage, count, percent)
    val canJump = enabled && count > 0 && jumpEnabled
    val prevEnabled = enabled && adjacent.first != null && !state.busy
    val nextEnabled = enabled && adjacent.second != null && !state.busy

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier
                .widthIn(max = EviloLayout.ReaderMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainerLow.copy(alpha = 0.98f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    Column(Modifier.weight(1f)) {
                        EviloEllipsisText(
                            chapterTitle, copyText = chapterTitle,
                            maxLines = 1,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (groupEntries.size > 1) {
                            EviloAnimatedText(
                                stringResource(Res.string.reader_chapter_position, groupPosition + 1, groupEntries.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                identity = labelIdentity,
                            )
                        }
                    }
                    if (count > 0) {
                        EviloAnimatedText(
                            stringResource(Res.string.reader_novel_position, displayPage, count, percent),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = scheme.primary,
                            identity = labelIdentity,
                        )
                    }
                }
                if (count > 1) {
                    androidx.compose.material3.Slider(
                        value = target ?: position.value.toFloat(),
                        onValueChange = { if (enabled) target = it },
                        onValueChangeFinished = {
                            if (enabled) target?.let { onPage(kotlin.math.round(it).toInt().coerceIn(0, count - 1)) }
                            target = null
                        },
                        valueRange = 0f..(count - 1).toFloat(),
                        enabled = enabled,
                        interactionSource = seekInteraction,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = progressLabel
                            stateDescription = progressState
                        },
                    )
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val compactActions = maxWidth < (if (onTranslate == null) 510.dp else 560.dp) ||
                        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                    if (compactActions) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ReaderChapterButton(
                                    onClick = { adjacent.first?.let(onChapter) },
                                    enabled = prevEnabled,
                                ) {
                                    Icon(EviloIcons.PreviousChapter, stringResource(Res.string.source_previous_chapter))
                                }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    if (onTranslate != null) {
                                        val label = stringResource(if (translated) Res.string.translate_result else Res.string.translate_action)
                                        crow.evilo.ui.EviloButton(label, onTranslate,
                                            icon = EviloIcons.Language, enabled = enabled, maxLines = 2,
                                            contentDescription = stringResource(Res.string.translate_open),
                                            tone = if (translated) crow.evilo.ui.EviloButtonTone.PRIMARY else crow.evilo.ui.EviloButtonTone.TONAL)
                                    }
                                }
                                ReaderChapterButton(
                                    onClick = { adjacent.second?.let(onChapter) },
                                    enabled = nextEnabled,
                                ) {
                                    Icon(EviloIcons.NextChapter, stringResource(Res.string.source_next_chapter))
                                }
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(
                                    EviloSpacing.ExtraSmall, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                            ) {
                                NovelReaderActionIcons(
                                    enabled = enabled,
                                    searchAvailable = searchAvailable,
                                    searchActive = searchActive,
                                    onSearch = onSearch,
                                    onChapters = onChapters,
                                    ttsSupported = ttsSupported,
                                    ttsActive = ttsActive,
                                    onToggleTts = onToggleTts,
                                    onSettings = onSettings,
                                    jumpEnabled = canJump,
                                    onJump = onJump,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.TextButton(
                                onClick = { adjacent.first?.let(onChapter) },
                                enabled = prevEnabled,
                                modifier = Modifier.weight(1f, fill = false)
                                    .heightIn(min = EviloLayout.MinimumTouchTarget),
                                contentPadding = PaddingValues(horizontal = EviloSpacing.Small),
                            ) {
                                Icon(EviloIcons.PreviousChapter, null, Modifier.padding(end = 4.dp))
                                Text(
                                    stringResource(Res.string.source_previous_chapter),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                if (onTranslate != null) crow.evilo.ui.EviloIconButton(EviloIcons.Language,
                                    stringResource(Res.string.translate_open), onTranslate, selected = translated,
                                    enabled = enabled, style = crow.evilo.ui.EviloIconButtonStyle.INSET)
                                NovelReaderActionIcons(
                                    enabled = enabled,
                                    searchAvailable = searchAvailable,
                                    searchActive = searchActive,
                                    onSearch = onSearch,
                                    onChapters = onChapters,
                                    ttsSupported = ttsSupported,
                                    ttsActive = ttsActive,
                                    onToggleTts = onToggleTts,
                                    onSettings = onSettings,
                                    jumpEnabled = canJump,
                                    onJump = onJump,
                                )
                            }
                            androidx.compose.material3.TextButton(
                                onClick = { adjacent.second?.let(onChapter) },
                                enabled = nextEnabled,
                                modifier = Modifier.weight(1f, fill = false)
                                    .heightIn(min = EviloLayout.MinimumTouchTarget),
                                contentPadding = PaddingValues(horizontal = EviloSpacing.Small),
                            ) {
                                Text(
                                    stringResource(Res.string.source_next_chapter),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(EviloIcons.NextChapter, null, Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelReaderActionIcons(
    enabled: Boolean,
    searchAvailable: Boolean,
    searchActive: Boolean,
    onSearch: () -> Unit,
    onChapters: () -> Unit,
    ttsSupported: Boolean,
    ttsActive: Boolean,
    onToggleTts: () -> Unit,
    onSettings: () -> Unit,
    jumpEnabled: Boolean,
    onJump: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    if (searchAvailable) {
        IconButton(
            onClick = onSearch,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(
                EviloIcons.Search,
                stringResource(Res.string.novel_search_open),
                tint = if (searchActive) scheme.primary else scheme.onSurface,
            )
        }
    }
    ReaderJumpPageButton(enabled = jumpEnabled, onClick = onJump)
    IconButton(
        onClick = onChapters,
        enabled = enabled,
        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.Book, stringResource(Res.string.novel_chapters))
    }
    if (ttsSupported) {
        IconButton(
            onClick = onToggleTts,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(
                EviloIcons.VolumeUp,
                stringResource(Res.string.tts_read_aloud),
                tint = if (ttsActive) scheme.primary else scheme.onSurface,
            )
        }
    }
    IconButton(
        onClick = onSettings,
        enabled = enabled,
        modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.Font, stringResource(Res.string.novel_typography))
    }
}

@Composable
internal fun ReaderJumpPageButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.PageJump, stringResource(Res.string.reader_jump_page))
    }
}

@Composable
internal fun ReaderControls(state: MediaBrowserState, position: State<Int>, count: Int, images: SessionImages,
    reverse: Boolean, enabled: Boolean, onPage: (Int) -> Unit, onChapter: (Int) -> Unit,
    showPreview: Boolean, novel: Boolean, attemptFor: (Int) -> Int, onReload: (Int) -> Unit,
    onJump: () -> Unit = {}, jumpEnabled: Boolean = true) {
    val chapter = state.chapterIndex ?: return
    val adjacent = remember(state.chapters, chapter) {
        chapterAdjacentIndex(state.chapters, chapter, -1) to chapterAdjacentIndex(state.chapters, chapter, 1)
    }
    val groupEntries = remember(state.chapters, chapter) {
        val projection = chapterGroups(state.chapters)
        val current = projection.entries.firstOrNull { it.sourceIndex == chapter }
        if (projection.groups.isEmpty()) projection.entries else projection.entries.filter { it.groupId == current?.groupId }
    }
    val groupPosition = groupEntries.indexOfFirst { it.sourceIndex == chapter }.coerceAtLeast(0)
    val labelIdentity = listOf(state.selectedItem?.id, state.chapters.getOrNull(chapter)?.id)
    var novelTarget by remember(state.chapterIndex, count, enabled) { mutableStateOf<Float?>(null) }
    val seekInteraction = remember(state.chapterIndex, count, enabled) { androidx.compose.foundation.interaction.MutableInteractionSource() }
    LaunchedEffect(seekInteraction) { seekInteraction.interactions.collect { event ->
        if (event is androidx.compose.foundation.interaction.DragInteraction.Cancel) novelTarget = null
    } }
    val selectedUnit = (novelTarget?.let { kotlin.math.round(it).toInt() } ?: position.value)
        .coerceIn(0, (count - 1).coerceAtLeast(0))
    val displayPage = if (count > 0) selectedUnit + 1 else 0
    val percent = if (count > 0) (displayPage * 100) / count.coerceAtLeast(1) else 0
    val progressLabel = stringResource(Res.string.reader_experience_seek)
    val progressState = if (novel) stringResource(Res.string.reader_novel_position, displayPage, count, percent)
    else readerUnitLabel(state, selectedUnit, count)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxWidth().padding(horizontal = EviloSpacing.Large),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (showPreview && count > 0) ReaderPageThumbnails(state, position.value, count, images, reverse, enabled,
                onPage, attemptFor, onReload)
            if (count > 1 && position.value == count - 1) EviloAnimatedText(
                stringResource(Res.string.reader_last_page),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                identity = labelIdentity)
            Row(
                modifier = Modifier.padding(top = EviloSpacing.ExtraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            ) {
                if (count > 0) EviloAnimatedText(if (novel) stringResource(Res.string.reader_novel_position, displayPage, count, percent)
                    else readerUnitLabel(state, selectedUnit, count),
                    style = MaterialTheme.typography.labelMedium, identity = labelIdentity)
                ReaderJumpPageButton(enabled = enabled && count > 0 && jumpEnabled, onClick = onJump)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ReaderChapterButton(onClick = { adjacent.first?.let(onChapter) }, enabled = enabled && adjacent.first != null && !state.busy) {
                    Icon(EviloIcons.PreviousChapter, stringResource(Res.string.source_previous_chapter))
                }
                Box(Modifier.weight(1f)) {
                    if (count > 1 && !novel) ReaderProgressScrubber(state, position, count, images, reverse, enabled, onPage, attemptFor)
                    else if (count > 1) androidx.compose.material3.Slider(
                        value = (novelTarget ?: position.value.toFloat()).coerceIn(0f, (count - 1).toFloat()),
                        onValueChange = { if (enabled) novelTarget = it },
                        onValueChangeFinished = {
                            if (enabled) novelTarget?.let { onPage(kotlin.math.round(it).toInt().coerceIn(0, count - 1)) }
                            novelTarget = null
                        },
                        valueRange = 0f..(count - 1).toFloat(),
                        enabled = enabled,
                        interactionSource = seekInteraction,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = progressLabel
                            stateDescription = progressState
                        },
                    )
                }
                ReaderChapterButton(onClick = { adjacent.second?.let(onChapter) }, enabled = enabled && adjacent.second != null && !state.busy) {
                    Icon(EviloIcons.NextChapter, stringResource(Res.string.source_next_chapter))
                }
            }
            if (groupEntries.size > 1) EviloAnimatedText(
                stringResource(Res.string.reader_chapter_position, groupPosition + 1, groupEntries.size),
                style = MaterialTheme.typography.labelSmall, identity = labelIdentity)
        }
    }
}

@Composable
private fun ReaderChapterButton(onClick: () -> Unit, enabled: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.small, color = scheme.surfaceContainerHigh) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            content = content,
        )
    }
}
