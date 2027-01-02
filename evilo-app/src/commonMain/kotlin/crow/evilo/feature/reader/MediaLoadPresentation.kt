package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import crow.evilo.ui.eviloStringResource as stringResource

internal enum class MediaLoadPhase { LOADING, ERROR, EMPTY, CONTENT }
internal fun mediaLoadPhase(busy: Boolean, error: String?, hasContent: Boolean): MediaLoadPhase = when {
    hasContent -> MediaLoadPhase.CONTENT
    busy -> MediaLoadPhase.LOADING
    error != null -> MediaLoadPhase.ERROR
    else -> MediaLoadPhase.EMPTY
}

@Composable
internal fun MediaLoadStateTransition(state: MediaBrowserState, hasContent: Boolean, label: String,
    modifier: Modifier = Modifier, content: @Composable (MediaBrowserState) -> Unit) {
    EviloContentTransition(state, contentKey = { mediaLoadPhase(it.busy, it.error, hasContent) },
        label = label, modifier = modifier.fillMaxWidth()) { displayed ->
        if (displayed.busy) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }
            AnimatedVisibility(visible, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
                EviloLoadingState(stringResource(Res.string.source_loading_content))
            }
        } else content(displayed)
    }
}

internal enum class CatalogLoadingPlacement { NONE, CENTER, FOOTER, PULL }

internal fun catalogLoadingPlacement(busy: Boolean, hasItems: Boolean, refreshing: Boolean,
    error: String? = null): CatalogLoadingPlacement = when {
    !busy || error != null -> CatalogLoadingPlacement.NONE
    refreshing -> CatalogLoadingPlacement.PULL
    hasItems -> CatalogLoadingPlacement.FOOTER
    else -> CatalogLoadingPlacement.CENTER
}

/** Package preparation and the first API request share the same catalog destination. */
internal fun mediaRouteState(observed: MediaBrowserState, kind: MediaKind, sessionReady: Boolean,
    connecting: Boolean, connectionError: String?): MediaBrowserState =
    if (!sessionReady) MediaBrowserState(kind, busy = connecting, error = connectionError)
    else if (observed.page == MediaBrowserPage.CATALOG && observed.searchPage == 0 && observed.error == null && !observed.busy &&
        !observed.listNeedsReload)
        observed.copy(busy = true)
    else observed

internal fun mediaPageKey(state: MediaBrowserState): String = when (state.page) {
    MediaBrowserPage.CATALOG -> "catalog"
    MediaBrowserPage.SEARCH -> "search"
    MediaBrowserPage.DETAILS -> "details:${state.listOrigin}:${state.selectedItem?.id}"
    MediaBrowserPage.READER -> "reader:${state.listOrigin}:${state.selectedItem?.id}:${state.chapters.getOrNull(state.chapterIndex ?: -1)?.id}"
}

@Composable
internal fun mediaFailureTitle(page: MediaBrowserPage): String = stringResource(when (page) {
    MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> Res.string.source_catalog_failed
    MediaBrowserPage.DETAILS -> Res.string.source_details_failed
    MediaBrowserPage.READER -> Res.string.source_content_failed
})

internal const val MediaMinimumLoadingMillis = 400L

internal fun mediaMinimumLoadingRemaining(elapsedMillis: Long): Long =
    (MediaMinimumLoadingMillis - elapsedMillis).coerceIn(0L, MediaMinimumLoadingMillis)

/** Delay presentation only, never the controller operation or its cancellation. */
@Composable
internal fun rememberMediaLoadingPresentation(observed: MediaBrowserState, owner: Any,
    timeSource: TimeSource = TimeSource.Monotonic): MediaBrowserState {
    val destination = mediaPageKey(observed)
    var presented by remember(owner) { mutableStateOf(observed) }
    var started by remember(owner) { mutableStateOf<kotlin.time.TimeMark?>(null) }
    LaunchedEffect(owner, destination, observed.busy) {
        if (observed.busy) {
            started = timeSource.markNow()
            presented = observed
        } else {
            if (mediaPageKey(presented) == destination && presented.busy) {
                delay(mediaMinimumLoadingRemaining(started?.elapsedNow()?.inWholeMilliseconds ?: MediaMinimumLoadingMillis))
            }
            started = null
            presented = observed.copy(busy = false)
        }
    }
    // While loading, freeze only the content response. Header/page identity may
    // update, but a short success/failure cannot replace the indicator mid-cycle.
    return if (presented.busy && mediaPageKey(presented) == destination) {
        observed.copy(busy = true, error = null, items = presented.items, chapters = presented.chapters, content = presented.content,
            readerTextBlocks = presented.readerTextBlocks)
    } else observed
}

/** Fade a newly populated region once; restoration and scrolling do not replay it. */
@Composable
internal fun mediaContentEntrance(hasContent: Boolean): Modifier {
    val alpha = remember { Animatable(if (hasContent) 1f else 0f) }
    LaunchedEffect(hasContent) {
        if (hasContent) alpha.animateTo(1f, EviloMotion.componentSpec()) else alpha.snapTo(0f)
    }
    return Modifier.graphicsLayer { this.alpha = alpha.value }
}

@Composable
internal fun MediaLoadFailure(state: MediaBrowserState, onRetry: () -> Unit, modifier: Modifier = Modifier,
    title: String = mediaFailureTitle(state.page), secondaryAction: (@Composable () -> Unit)? = null) {
    EviloRetryState(title, state.error.orEmpty(), onRetry, modifier,
        retryLabel = stringResource(Res.string.source_retry), secondaryAction = secondaryAction)
}
