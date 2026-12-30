package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonSize
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloMotionSettings
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloImeVisible
import crow.evilo.ui.eviloPanelLayer
import crow.evilo.ui.eviloPanelTransform
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.eviloVerticalEdgeFade
import kotlinx.coroutines.flow.collect

/** The header, metadata and description each have exactly one composition and one scroll owner. */
@Composable
internal fun MediaDetailLayout(
    mode: DetailScrollMode,
    list: LazyListState,
    pagePadding: Dp,
    readLabel: String?,
    reserveReadAction: Boolean,
    headerMinimum: Dp,
    video: Boolean,
    enabled: Boolean,
    onRead: () -> Unit,
    header: @Composable (maxHeight: Dp) -> Unit,
    metadata: (@Composable () -> Unit)?,
    description: (@Composable () -> Unit)?,
    content: LazyListScope.() -> Unit,
) {
    val pinCover = mode != DetailScrollMode.PAGE
    val pinTags = mode == DetailScrollMode.PIN_TAGS || mode == DetailScrollMode.PIN_DESCRIPTION
    val pinDescription = mode == DetailScrollMode.PIN_DESCRIPTION
    // Releasing pinned content inserts rows before the first list key. At the top, show
    // those rows; farther down, let LazyColumn keep the visible chapter anchored by key.
    val keepTop = remember(list, mode) { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 }
    LaunchedEffect(list, mode) {
        // Clear the remembered first key even if the new items have not been measured yet.
        if (keepTop) list.scrollToItem(0)
    }
    val density = LocalDensity.current
    var readHeight by remember { mutableIntStateOf(0) }
    // Never change the scroll extent in response to hiding the action at the bottom.
    val inset = if (reserveReadAction) maxOf(52.dp, with(density) { readHeight.toDp() }) + pagePadding + EviloSpacing.Medium
        else pagePadding
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        // Reserve the action plus one row on short screens; normally the list gets at least a third.
        val listFloor = maxOf(inset + EviloLayout.MinimumTouchTarget, viewport * .34f).coerceAtMost(viewport * .5f)
        val fixedBudget = viewport - listFloor
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pinCover) {
                val hasFixedText = pinTags && (metadata != null || pinDescription && description != null)
                val textFloor = if (hasFixedText) minOf(EviloLayout.MinimumTouchTarget, fixedBudget * .33f) else 0.dp
                val share = when {
                    hasFixedText && pinDescription -> .54f
                    hasFixedText -> .64f
                    else -> .80f
                }
                val limit = minOf(360.dp, fixedBudget - textFloor, maxOf(headerMinimum, fixedBudget * share))
                PinnedRegion(limit) { header(limit) }
                if (hasFixedText) {
                    // Overlong tags and expanded summaries can scroll independently, without
                    // displacing the cover or pushing the first chapter off screen.
                    PinnedRegion(fixedBudget - limit) {
                        Column(Modifier.padding(top = EviloSpacing.Small),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            metadata?.invoke()
                            if (pinDescription) description?.invoke()
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize().eviloVerticalEdgeFade(
                    top = list.canScrollBackward, bottom = list.canScrollForward), state = list,
                    contentPadding = PaddingValues(top = if (pinCover) EviloSpacing.Small else 0.dp, bottom = inset),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    if (!pinCover) item(key = "work-header") { header(360.dp) }
                    if (!pinTags && metadata != null) item(key = "work-metadata") {
                        Box(Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                            placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) { metadata() }
                    }
                    if (!pinDescription && description != null) item(key = "description") {
                        Box(Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                            placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) { description() }
                    }
                    content()
                }
                FloatingReadAction(list, readLabel, video, enabled, onRead,
                    Modifier.align(Alignment.BottomCenter).padding(start = pagePadding, end = pagePadding, bottom = pagePadding),
                    onHeight = { readHeight = it })
            }
        }
    }
}

@Composable
private fun PinnedRegion(limit: Dp, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxWidth().heightIn(max = limit)
        .eviloVerticalEdgeFade(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
        .verticalScroll(scroll)) { content() }
}

private data class ScrollPosition(val index: Int, val offset: Int, val scrolling: Boolean)

/** Hysteresis belongs to the scroll gesture, not to recomposition or asynchronous item insertion. */
internal class DetailScrollDirection(private val threshold: Int) {
    private var accumulated = 0
    fun change(indexDelta: Int, offsetDelta: Int, scrolling: Boolean): Boolean? {
        if (!scrolling || indexDelta != 0) {
            accumulated = 0
            return if (scrolling && indexDelta != 0) indexDelta < 0 else null
        }
        if ((accumulated < 0 && offsetDelta > 0) || (accumulated > 0 && offsetDelta < 0)) accumulated = 0
        accumulated += offsetDelta
        if (kotlin.math.abs(accumulated) < threshold) return null
        accumulated = 0
        return offsetDelta < 0
    }
}

internal fun showDetailReadAction(canScrollBack: Boolean, canScrollForward: Boolean, movingUp: Boolean): Boolean =
    !canScrollBack || (canScrollForward && movingUp)

@Composable
private fun FloatingReadAction(list: LazyListState, label: String?, video: Boolean, enabled: Boolean, onRead: () -> Unit,
    modifier: Modifier, onHeight: (Int) -> Unit) {
    val active = LocalEviloPageActive.current
    val threshold = with(LocalDensity.current) { EviloSpacing.Small.roundToPx().coerceAtLeast(1) }
    var movingUp by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(list, active, threshold) {
        if (!active) return@LaunchedEffect
        val direction = DetailScrollDirection(threshold)
        var last = ScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, false)
        snapshotFlow { ScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, list.isScrollInProgress) }
            .collect { current ->
                direction.change(current.index - last.index, current.offset - last.offset, current.scrolling)?.let { movingUp = it }
                last = current
            }
    }
    val visible = label != null && !eviloImeVisible() && showDetailReadAction(list.canScrollBackward, list.canScrollForward, movingUp)
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = visible
    var retainedLabel by remember { mutableStateOf(label.orEmpty()) }
    SideEffect { if (label != null) retainedLabel = label }
    val style = LocalEviloMotionSettings.current.panel
    val motion = eviloPanelTransform(style)
    val slide = style == PanelTransitionStyle.SLIDE_FADE
    AnimatedVisibility(visibleState = visibility, modifier = modifier.eviloTransitionInput(visible && active),
        enter = if (slide) fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { it / 2 }
            else motion.targetContentEnter,
        exit = if (slide) fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { it / 2 }
            else motion.initialContentExit) {
        EviloButton(label ?: retainedLabel, onClick = { if (visible && enabled) onRead() },
            modifier = eviloPanelLayer(style).widthIn(max = EviloLayout.PageStateMaxWidth).onSizeChanged { onHeight(it.height) },
            icon = if (video) EviloIcons.Play else EviloIcons.Book, enabled = enabled,
            tone = EviloButtonTone.PRIMARY, size = EviloButtonSize.FLOATING, maxLines = 2)
    }
}
