package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloGlassSurface
import crow.evilo.ui.EviloJumpActions
import crow.evilo.ui.rememberListJumps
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
import crow.evilo.ui.eviloStringResource as stringResource

internal class DetailFavoriteAction(
    val selected: Boolean,
    val enabled: Boolean,
    val onToggle: () -> Unit,
    val onCategories: () -> Unit,
)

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
    favorite: DetailFavoriteAction? = null,
    suppressActions: Boolean = false,
    jumpIdentity: Any? = null,
    longList: Boolean = false,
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
    val movingUp = rememberDetailScrollDirection(list)
    val (saved, jump) = rememberListJumps(list, jumpIdentity)
    val offerJumps = longList && (list.canScrollForward || list.canScrollBackward)
    val suppressed = suppressActions || eviloImeVisible()
    val hasActions = readLabel != null || favorite != null
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = !suppressed && hasActions &&
        showDetailReadAction(list.canScrollBackward, list.canScrollForward, movingUp)
    val mounted = visibility.targetState || visibility.currentState || !visibility.isIdle
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        val rowWidth = (maxWidth - pagePadding * 2).coerceIn(0.dp, EviloLayout.PageStateMaxWidth)
        var rowHeight by remember(rowWidth, density) { mutableIntStateOf(0) }
        // The visible row is a measured sibling, never an overlay on the chapter hit targets.
        // Transfer its footprint to end padding when hidden so reaching the end cannot re-show it.
        val inset = if (mounted || !suppressed && (reserveReadAction || hasActions || offerJumps)) {
            maxOf(EviloLayout.FloatingActionHeight, with(density) { rowHeight.toDp() }) + pagePadding + EviloSpacing.Medium
        } else pagePadding
        val listFloor = maxOf(inset + EviloLayout.MinimumTouchTarget + EviloSpacing.Large, viewport * .34f)
            .coerceAtMost(viewport * .65f)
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
            LazyColumn(Modifier.weight(1f).fillMaxWidth().eviloVerticalEdgeFade(
                top = list.canScrollBackward, bottom = list.canScrollForward), state = list,
                contentPadding = PaddingValues(top = if (pinCover) EviloSpacing.Small else 0.dp,
                    bottom = if (mounted) 0.dp else inset),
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
            FloatingDetailActions(visibility, favorite, readLabel, video, enabled, onRead, rowWidth, pagePadding,
                onHeight = { rowHeight = it },
                jumpTool = if (!offerJumps) null else ({ EviloJumpActions(list, saved, jump, single = true, enabled = enabled) }))
        }
        // The list already reserves the toolbar footprint when it slides away. Reuse it for
        // navigation, rather than forcing a reverse scroll before the user can go back up.
        val showJumps = offerJumps && !suppressed && !mounted && !list.isScrollInProgress
        AnimatedVisibility(showJumps, Modifier.align(Alignment.BottomEnd).padding(pagePadding).eviloTransitionInput(showJumps),
            enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
            EviloGlassSurface {
                EviloJumpActions(list, saved, jump, Modifier.padding(EviloSpacing.ExtraSmall), enabled = showJumps)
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
private fun rememberDetailScrollDirection(list: LazyListState): Boolean {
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
    return movingUp
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingDetailActions(
    visibility: MutableTransitionState<Boolean>, favorite: DetailFavoriteAction?, label: String?, video: Boolean,
    enabled: Boolean, onRead: () -> Unit, width: Dp, pagePadding: Dp, onHeight: (Int) -> Unit,
    jumpTool: (@Composable () -> Unit)?,
) {
    val active = visibility.targetState && LocalEviloPageActive.current
    val interactive = active && enabled
    var retainedLabel by remember { mutableStateOf(label.orEmpty()) }
    SideEffect { if (label != null) retainedLabel = label }
    val style = LocalEviloMotionSettings.current.panel
    val motion = eviloPanelTransform(style)
    val slide = style == PanelTransitionStyle.SLIDE_FADE
    AnimatedVisibility(visibleState = visibility, modifier = Modifier.eviloTransitionInput(active),
        enter = if (slide) fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { it / 2 }
            else motion.targetContentEnter,
        exit = if (slide) fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { it / 2 }
            else motion.initialContentExit) {
        val largeText = LocalDensity.current.fontScale > 1.25f
        // The folder needs its own full target even when a chapter is not yet available.
        val compact = width < 318.dp || largeText || favorite?.selected == true || jumpTool != null
        val readIcon = when {
            favorite != null && (width < 253.dp || largeText) -> null
            video -> EviloIcons.Play
            else -> EviloIcons.Book
        }
        val secondaryWidth = when {
            favorite == null -> 0.dp
            compact -> (EviloLayout.FloatingActionHeight + EviloSpacing.Small) * if (favorite.selected) 2 else 1
            else -> 144.dp
        }
        // Give the text the remaining line before wrapping the group on very small windows.
        val jumpWidth = if (jumpTool == null) 0.dp else EviloLayout.MinimumTouchTarget + EviloSpacing.Small
        val readWidth = (width - secondaryWidth - EviloSpacing.Small - jumpWidth).coerceAtLeast(128.dp)
        val inset = EviloSpacing.ExtraSmall
        val shape = RoundedCornerShape(EviloLayout.FloatingActionHeight / 2 + inset)
        val colors = MaterialTheme.colorScheme
        // A single quiet, rounded rim instead of three shadows clipped by expanding slots.
        FlowRow(eviloPanelLayer(style).widthIn(max = width)
            .padding(top = EviloSpacing.Medium - inset, bottom = (pagePadding - inset).coerceAtLeast(0.dp))
            .background(colors.surfaceContainerLow.copy(alpha = .94f), shape)
            .border(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = .65f), shape)
            .padding(inset).onSizeChanged { onHeight(it.height) },
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small), itemVerticalAlignment = Alignment.CenterVertically) {
            if (favorite != null) FloatingFavorite(favorite, compact, interactive)
            jumpTool?.invoke()
            // A late reading action must stay inside its animated width, clear of the folder.
            AnimatedVisibility(label != null, modifier = Modifier.eviloTransitionInput(active && label != null),
                enter = fadeIn(EviloMotion.componentSpec()) + expandHorizontally(EviloMotion.componentSpec()),
                exit = fadeOut(EviloMotion.exitSpec()) + shrinkHorizontally(EviloMotion.exitSpec())) {
                EviloButton(label ?: retainedLabel, onClick = { if (interactive && label != null) onRead() },
                    modifier = Modifier.widthIn(max = readWidth), icon = readIcon, enabled = interactive && label != null,
                    tone = EviloButtonTone.PRIMARY, size = EviloButtonSize.FLOATING, maxLines = 2)
            }
        }
    }
}

@Composable
private fun FloatingFavorite(favorite: DetailFavoriteAction, compact: Boolean, interactive: Boolean) {
    val enabled = interactive && favorite.enabled
    Row(verticalAlignment = Alignment.CenterVertically) {
        EviloButton(
            label = stringResource(if (favorite.selected) Res.string.library_favorited_label else Res.string.library_favorite_label),
            contentDescription = stringResource(if (favorite.selected) Res.string.library_favorite_remove else Res.string.library_favorite_add),
            modifier = Modifier.semantics { selected = favorite.selected },
            icon = if (favorite.selected) EviloIcons.FavoriteFilled else EviloIcons.Favorite, iconOnly = compact,
            enabled = enabled, tone = if (favorite.selected) EviloButtonTone.ACCENT else EviloButtonTone.TEXT,
            size = EviloButtonSize.FLOATING, maxLines = 2, onClick = favorite.onToggle,
        )
        AnimatedVisibility(favorite.selected, modifier = Modifier.eviloTransitionInput(favorite.selected),
            enter = fadeIn(EviloMotion.componentSpec()) + expandHorizontally(EviloMotion.componentSpec()),
            exit = fadeOut(EviloMotion.exitSpec()) + shrinkHorizontally(EviloMotion.exitSpec())) {
            EviloButton(stringResource(Res.string.category_assign_action), favorite.onCategories,
                modifier = Modifier.padding(start = EviloSpacing.Small), icon = EviloIcons.Folder, iconOnly = true,
                enabled = enabled && favorite.selected, tone = EviloButtonTone.TEXT, size = EviloButtonSize.FLOATING)
        }
    }
}
