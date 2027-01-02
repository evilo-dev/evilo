package crow.evilo.feature.reader

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.chapter_bookmark_state_bookmarked
import crow.evilo.app.resources.chapter_bookmark_state_unbookmarked
import crow.evilo.app.resources.my_chapter_bookmark_add
import crow.evilo.app.resources.my_chapter_bookmark_load_error
import crow.evilo.app.resources.my_chapter_bookmark_remove_named
import crow.evilo.app.resources.my_untitled_chapter
import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.libraryBookmarkFor
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/**
 * Resolves the current chapter bookmark target only for a validated manga or novel work.
 * Videos, unvalidated works, and chapters from another work stay non-bookmarkable.
 */
internal fun chapterBookmarkTarget(
    state: MediaBrowserState,
    verifiedWork: MediaLibraryWorkSnapshot?,
    chapter: MediaChapter,
): Pair<MediaLibraryWorkSnapshot, MediaLibraryChapter>? {
    if (state.kind != MediaKind.MANGA && state.kind != MediaKind.NOVEL) return null
    val work = verifiedWork ?: return null
    return chapter.libraryBookmarkFor(work.key)?.let { work to it }
}

/**
 * One chapter's bookmark state. Pending writes overlay stored records so the toggle
 * updates immediately, and clear when the store emits or the write fails.
 */
@Stable
internal class ChapterBookmarkState internal constructor(
    private val title: () -> String,
    private val stored: () -> Boolean?,
    private val pending: () -> Boolean?,
    private val failed: () -> Boolean,
    private val retryLoad: () -> Unit,
    private val onToggle: () -> Unit,
) {
    val chapterTitle: String get() = title()
    val bookmarked: Boolean? get() = pending() ?: stored()
    val saving: Boolean get() = pending() != null
    val loadFailed: Boolean get() = failed()

    fun toggle() = onToggle()
    fun retry() = retryLoad()
}

@Composable
internal fun rememberChapterBookmarkState(
    library: MediaLibraryStore?,
    work: MediaLibraryWorkSnapshot?,
    chapter: MediaLibraryChapter?,
    chapterTitle: String,
    scope: CoroutineScope,
    onFailure: () -> Unit,
): ChapterBookmarkState? {
    if (library == null || work == null || chapter == null) return null
    val workKey = work.key
    val chapterId = chapter.id
    val stored = remember(workKey, chapterId) { mutableStateOf<Boolean?>(null) }
    val pending = remember(workKey, chapterId) { mutableStateOf<Boolean?>(null) }
    val failed = remember(workKey, chapterId) { mutableStateOf(false) }
    val retryToken = remember(workKey, chapterId) { mutableIntStateOf(0) }
    val currentTitle = rememberUpdatedState(chapterTitle)
    val currentLibrary = rememberUpdatedState(library)
    val currentWork = rememberUpdatedState(work)
    val currentChapter = rememberUpdatedState(chapter)
    val currentScope = rememberUpdatedState(scope)
    val currentFailure = rememberUpdatedState(onFailure)
    val retry = retryToken.intValue
    LaunchedEffect(library, workKey, chapterId, retry) {
        failed.value = false
        try {
            library.bookmark(workKey, chapterId).collect { next ->
                val value = next != null
                stored.value = value
                if (pending.value == value) pending.value = null
                failed.value = false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            pending.value = null
            failed.value = true
        }
    }
    return remember(workKey, chapterId) {
        ChapterBookmarkState(
            title = { currentTitle.value },
            stored = { stored.value },
            pending = { pending.value },
            failed = { failed.value },
            retryLoad = { retryToken.intValue++ },
            onToggle = onToggle@{
                val current = stored.value ?: return@onToggle
                if (pending.value != null || failed.value) return@onToggle
                val target = !current
                pending.value = target
                val store = currentLibrary.value
                val snapshot = currentWork.value
                val targetChapter = currentChapter.value
                currentScope.value.launch {
                    try {
                        store.setBookmark(snapshot, targetChapter, target)
                    } catch (cancelled: CancellationException) {
                        if (pending.value == target) pending.value = null
                        throw cancelled
                    } catch (_: Exception) {
                        if (pending.value == target) pending.value = null
                        currentFailure.value()
                    }
                }
            },
        )
    }
}

@Composable
internal fun ChapterBookmarkButton(
    state: ChapterBookmarkState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val name = state.chapterTitle.ifBlank { stringResource(Res.string.my_untitled_chapter) }
    if (state.loadFailed) {
        IconButton(
            onClick = state::retry,
            enabled = enabled,
            modifier = modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Refresh, stringResource(Res.string.my_chapter_bookmark_load_error))
        }
        return
    }
    val selected = state.bookmarked == true
    val action = stringResource(
        if (selected) Res.string.my_chapter_bookmark_remove_named else Res.string.my_chapter_bookmark_add,
        name,
    )
    val stateLabel = stringResource(
        if (selected) Res.string.chapter_bookmark_state_bookmarked else Res.string.chapter_bookmark_state_unbookmarked,
    )
    IconToggleButton(
        checked = selected,
        onCheckedChange = { state.toggle() },
        enabled = enabled && state.bookmarked != null && !state.saving,
        modifier = modifier.size(EviloLayout.MinimumTouchTarget).semantics {
            contentDescription = action
            stateDescription = stateLabel
        },
    ) {
        EviloAnimatedIcon(
            if (selected) EviloIcons.BookmarkChecked else EviloIcons.Bookmark,
            contentDescription = null,
        )
    }
}
