package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.Job
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import crow.evilo.app.resources.*
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.math.abs

internal enum class ListJump { TOP, BOTTOM, RETURN }

/** Do not infer direction from header expansion, new results or a change in the window size. */
@Composable
internal fun rememberHistoryVisibility(
    scroll: ScrollableState,
    query: String,
    position: () -> Pair<Int, Int>,
): Boolean {
    val threshold = with(LocalDensity.current) { EviloSpacing.Small.roundToPx().coerceAtLeast(1) }
    var shown by rememberSaveable(query) { mutableStateOf(query.isBlank()) }
    val active = LocalEviloPageActive.current
    LaunchedEffect(scroll, query, threshold, active) {
        if (!active) return@LaunchedEffect
        var previous = position()
        var distance = 0
        snapshotFlow { position() to scroll.isScrollInProgress }.collect { (current, moving) ->
            val delta = if (current.first == previous.first) current.second - previous.second
                else current.first.compareTo(previous.first) * threshold
            previous = current
            if (delta != 0) {
                if (distance != 0 && (distance < 0) != (delta < 0)) distance = 0
                distance += delta
                if (current.first == 0 && current.second == 0 || abs(distance) >= threshold) {
                    shown = delta < 0
                    distance = 0
                }
            }
            if (!moving) distance = 0
        }
    }
    return shown
}

/** One slot in a crowded reading toolbar; full actions in the freed space at the end. */
@Composable
internal fun EviloJumpActions(
    scroll: ScrollableState,
    saved: Boolean,
    onJump: (ListJump) -> Unit,
    modifier: Modifier = Modifier,
    limited: Boolean = false,
    single: Boolean = false,
    enabled: Boolean = true,
) {
    val active = enabled && LocalEviloPageActive.current
    val up = scroll.canScrollBackward
    val down = scroll.canScrollForward
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        if (saved) EviloIconButton(EviloIcons.ReturnPosition, stringResource(Res.string.media_catalog_restore_position),
            { onJump(ListJump.RETURN) }, enabled = active, style = EviloIconButtonStyle.INSET, selected = true)
        if (up && (!single || !saved)) EviloIconButton(EviloIcons.JumpTop, stringResource(Res.string.media_catalog_top),
            { onJump(ListJump.TOP) }, enabled = active, style = EviloIconButtonStyle.PLAIN)
        if (down && (!single || !saved && !up)) EviloIconButton(EviloIcons.JumpBottom,
            stringResource(if (limited) Res.string.jump_loaded_end else Res.string.jump_bottom),
            { onJump(ListJump.BOTTOM) }, enabled = active, style = EviloIconButtonStyle.PLAIN)
    }
}

@Composable
internal fun rememberListJumps(list: LazyListState, identity: Any?): Pair<Boolean, (ListJump) -> Unit> {
    var index by rememberSaveable(identity) { mutableIntStateOf(-1) }
    var offset by rememberSaveable(identity) { mutableIntStateOf(0) }
    var job by remember(list, identity) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val active = LocalEviloPageActive.current
    DisposableEffect(list, identity, active) { onDispose { job?.cancel() } }
    val jump: (ListJump) -> Unit = { target ->
        val last = list.layoutInfo.totalItemsCount - 1
        if (active && job?.isActive != true && last >= 0 && (target != ListJump.RETURN || index >= 0)) {
            if (index < 0) {
                index = list.firstVisibleItemIndex
                offset = list.firstVisibleItemScrollOffset
            }
            val next = when (target) {
                ListJump.TOP -> 0
                ListJump.BOTTOM -> last
                ListJump.RETURN -> index.coerceAtMost(last)
            }
            val inset = if (target == ListJump.RETURN) offset else 0
            job = scope.launch {
                // Avoid composing and prefetching hundreds of intermediate rows.
                if (EviloMotion.durationScale <= 0f || abs(list.firstVisibleItemIndex - next) > 40) {
                    list.scrollToItem(next, inset)
                } else list.animateScrollToItem(next, inset)
                if (target == ListJump.RETURN) index = -1
            }
        }
    }
    return (index >= 0) to jump
}

@Composable
internal fun EviloFloatingListJumps(list: LazyListState, identity: Any?, modifier: Modifier = Modifier) {
    val (saved, jump) = rememberListJumps(list, identity)
    val show = !list.isScrollInProgress && (list.canScrollBackward || list.canScrollForward) && !eviloImeVisible()
    AnimatedVisibility(show, modifier.eviloTransitionInput(show), enter = fadeIn(EviloMotion.componentSpec()),
        exit = fadeOut(EviloMotion.exitSpec())) {
        EviloGlassSurface { EviloJumpActions(list, saved, jump, Modifier.padding(EviloSpacing.ExtraSmall), enabled = show) }
    }
}

/** Keep the editor reachable on reversal. Limit an expanded history to leave a scrollable results viewport. */
@Composable
internal fun EviloSearchResults(
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    results: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        val limit = maxHeight * .55f
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().heightIn(max = limit).verticalScroll(rememberScrollState())) { header() }
            results()
        }
    }
}
