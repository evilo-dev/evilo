package crow.evilo.feature.reader

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import crow.evilo.app.resources.*
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/**
 * One work's chapter read state. Pending writes overlay stored records so manual
 * toggles update immediately, and a failed write rolls back when its entry clears.
 */
@Stable
internal class ChapterReadState internal constructor(
    private val stored: () -> Set<String>,
    private val pending: () -> Map<String, Boolean>,
    private val loaded: () -> Boolean,
    private val onToggle: (String) -> Unit,
) {
    val isAvailable: Boolean
        get() = loaded()

    val readIds: Set<String>
        get() {
            val pendingValues = pending()
            if (pendingValues.isEmpty()) return stored()
            return buildSet {
                addAll(stored())
                pendingValues.forEach { (chapterId, read) -> if (read) add(chapterId) else remove(chapterId) }
            }
        }

    fun isRead(chapterId: String): Boolean = pending()[chapterId] ?: (chapterId in stored())

    fun isPending(chapterId: String): Boolean = chapterId in pending()

    fun toggle(chapterId: String) = onToggle(chapterId)
}

@Composable
internal fun rememberChapterReadState(
    library: MediaLibraryStore?,
    work: MediaLibraryWorkKey?,
    scope: CoroutineScope,
    onFailure: () -> Unit,
): ChapterReadState? {
    if (library == null || work == null) return null
    val stored = remember(work) { mutableStateOf<Set<String>>(emptySet()) }
    val pending = remember(work) { mutableStateMapOf<String, Boolean>() }
    val loaded = remember(work) { mutableStateOf(false) }
    val currentLibrary = rememberUpdatedState(library)
    val currentWork = rememberUpdatedState(work)
    val currentScope = rememberUpdatedState(scope)
    val currentFailure = rememberUpdatedState(onFailure)
    LaunchedEffect(library, work) {
        loaded.value = false
        try {
            library.chapterReads(work).collect { next ->
                stored.value = next
                loaded.value = true
                pending.keys.filter { chapterId -> (chapterId in next) == pending[chapterId] }
                    .forEach { chapterId -> pending.remove(chapterId) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            pending.clear()
            loaded.value = false
        }
    }
    return remember(work) {
        ChapterReadState(
            stored = { stored.value },
            pending = { pending },
            loaded = { loaded.value },
            onToggle = { chapterId ->
                if (chapterId !in pending) {
                    val store = currentLibrary.value
                    val key = currentWork.value
                    val currentlyRead = pending[chapterId] ?: (chapterId in stored.value)
                    val target = !currentlyRead
                    pending[chapterId] = target
                    currentScope.value.launch {
                        try {
                            store.setChapterRead(key, chapterId, target)
                        } catch (cancelled: CancellationException) {
                            if (pending[chapterId] == target) pending.remove(chapterId)
                            throw cancelled
                        } catch (_: Exception) {
                            if (pending[chapterId] == target) pending.remove(chapterId)
                            currentFailure.value()
                        }
                    }
                }
            },
        )
    }
}

/**
 * Records one completed chapter under its own work and chapter identity. The effect
 * keys include both IDs so changing chapters cannot attribute completion to another row.
 */
@Composable
internal fun ChapterCompletionRecorder(
    library: MediaLibraryStore?,
    work: MediaLibraryWorkKey?,
    chapterId: String?,
    completed: Boolean,
    onFailure: () -> Unit = {},
) {
    val latestFailure = rememberUpdatedState(onFailure)
    LaunchedEffect(library, work, chapterId, completed) {
        if (completed) recordChapterCompleted(library, work, chapterId) { latestFailure.value() }
    }
}

internal suspend fun recordChapterCompleted(
    library: MediaLibraryStore?,
    work: MediaLibraryWorkKey?,
    chapterId: String?,
    onFailure: () -> Unit = {},
) {
    val store = library ?: return
    val key = work ?: return
    val id = chapterId ?: return
    try {
        store.setChapterRead(key, id, true)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        onFailure()
    }
}

internal fun readerChapterEndReached(
    novel: Boolean,
    paged: Boolean,
    unitCount: Int,
    position: Int,
    displayGroups: ReaderDisplayGroups? = null,
    continuousListAtEnd: Boolean = false,
): Boolean {
    if (unitCount <= 0 || position < 0) return false
    return when {
        novel -> position >= unitCount - 1
        paged -> displayGroups?.getOrNull(displayGroups.displayIndex(position))
            ?.contains(unitCount - 1) == true
        else -> position >= unitCount - 1 || continuousListAtEnd
    }
}

@Composable
internal fun ChapterReadToggle(
    read: Boolean,
    pending: Boolean,
    enabled: Boolean,
    chapterTitle: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    episode: Boolean = false,
) {
    val readLabel = stringResource(if (episode) Res.string.episode_watched_state_watched
        else Res.string.chapter_read_state_read)
    val unreadLabel = stringResource(if (episode) Res.string.episode_watched_state_unwatched
        else Res.string.chapter_read_state_unread)
    val actionLabel = stringResource(
        when {
            episode && read -> Res.string.episode_watched_mark_unwatched
            episode -> Res.string.episode_watched_mark_watched
            read -> Res.string.chapter_read_mark_unread
            else -> Res.string.chapter_read_mark_read
        },
        chapterTitle.ifBlank { stringResource(Res.string.my_untitled_chapter) },
    )
    IconToggleButton(
        checked = read,
        onCheckedChange = { onToggle() },
        enabled = enabled && !pending,
        modifier = modifier
            .size(EviloLayout.MinimumTouchTarget)
            .semantics {
                contentDescription = actionLabel
                stateDescription = if (read) readLabel else unreadLabel
            },
    ) {
        EviloAnimatedIcon(
            if (read) EviloIcons.CheckCircle else EviloIcons.Circle,
            contentDescription = null,
            tint = if (read) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
