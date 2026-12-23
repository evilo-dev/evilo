package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloNavigationBackdrop
import crow.evilo.ui.eviloNavigationGlass
import crow.evilo.ui.eviloNavigationSelection
import kotlin.math.abs
import kotlinx.coroutines.flow.collect
import org.jetbrains.compose.resources.stringResource

private val CapsuleSlot = 52.dp
private val CapsuleGap = 4.dp
private val CapsuleDividerWidth = 0.5.dp
private val CapsuleDividerHeight = 24.dp
private val CapsulePadding = 8.dp
// One inset for the selection fill, the icon and its ripple, on every side.
private val CapsuleItemInset = 2.dp
private val CapsuleMenuGap = 10.dp
private val CapsuleMenuShadowPad = 24.dp
private val CapsuleMenuWidth = 224.dp
private val CapsuleMenuRowHeight = 52.dp
private val CapsulePanelShape = RoundedCornerShape(26.dp)
internal val HomeCapsuleHeight = CapsuleSlot + CapsulePadding * 2
internal val HomeCapsuleMargin = 12.dp
internal val HomeCapsuleClearance = HomeCapsuleHeight + HomeCapsuleMargin + 12.dp

@Composable
internal fun HomeNavigationCapsule(
    state: PluginHomeState,
    visibility: MutableTransitionState<Boolean>,
    dispatch: (PluginHomeIntent) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backdrop: EviloNavigationBackdrop? = null,
    onFocus: (Boolean) -> Unit = {},
    onBounds: (Rect) -> Unit = {},
) {
    val kind = state.displayedKind
    val tabs = kind.homeNavigation.destinations
    val interactive = visibility.targetState && enabled
    val tabsEnabled = interactive && state.overlay == null
    val typeOpen = interactive && state.overlay == HomeOverlay.ContentKinds
    val moreOpen = interactive && state.overlay == HomeOverlay.More
    val focusReturnAllowed = state.overlay == null
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val slotPx = with(density) { CapsuleSlot.roundToPx() }
    // Round each fixed distance as Row does, so fractional densities don't introduce overflow.
    val paddingPx = with(density) { CapsulePadding.roundToPx() }
    val gapPx = with(density) { CapsuleGap.roundToPx() }
    val dividerPx = with(density) { CapsuleDividerWidth.roundToPx() }
    // The strip has tabs.size - 1 inner gaps; the outer row has three gaps.
    val fixedPx = paddingPx * 2 + slotPx * 2 + dividerPx + gapPx * (tabs.size + 2)
    val capsuleWidth = with(density) { (fixedPx + slotPx * tabs.size).toDp() }
    AnimatedVisibility(visibleState = visibility, modifier = modifier,
        enter = fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.capsuleSlideSpec()) { it * 3 / 4 },
        exit = fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.capsuleSlideSpec()) { it * 3 / 4 }) {
        // Draw the backing without a pointer handler. The list can accept touches during the exit.
        BoxWithConstraints(Modifier.widthIn(max = capsuleWidth).fillMaxWidth().height(HomeCapsuleHeight)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .eviloNavigationGlass(CircleShape, backdrop)) {
            val tabWidth = with(density) {
                ((constraints.maxWidth - fixedPx) / tabs.size).coerceIn(EviloLayout.MinimumTouchTarget.roundToPx(), slotPx).toDp()
            }
            val focusGroup = if (interactive) Modifier.onFocusChanged { onFocus(it.hasFocus) }.focusGroup() else Modifier
            Row(Modifier.fillMaxSize().padding(horizontal = CapsulePadding).then(focusGroup),
                horizontalArrangement = Arrangement.spacedBy(CapsuleGap), verticalAlignment = Alignment.CenterVertically) {
                HomeCapsuleTabs(tabs, state.rootDestination, tabWidth, scroll, tabsEnabled, Modifier.weight(1f), dispatch)
                Box(Modifier.size(CapsuleDividerWidth, CapsuleDividerHeight)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape))
                val dismissMore = { dispatch(PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.More)) }
                // Both fixed controls stay clickable while the other menu is open, so a click swaps the panel.
                HomeCapsuleEdge(interactive, enabled = interactive, open = moreOpen,
                    label = stringResource(Res.string.home_more), restoreFocus = focusReturnAllowed,
                    onClick = { if (moreOpen) dismissMore() else dispatch(PluginHomeIntent.ShowMore) },
                    icon = { Icon(EviloIcons.More, null) })
                val dismissType = { dispatch(PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.ContentKinds)) }
                HomeCapsuleEdge(interactive, enabled = typeOpen || (interactive && state.canMutate), open = typeOpen,
                    label = stringResource(Res.string.home_select_kind), currentValue = mediaKindLabel(kind),
                    restoreFocus = focusReturnAllowed,
                    onClick = { if (typeOpen) dismissType() else dispatch(PluginHomeIntent.ShowContentKinds) },
                    icon = { EviloAnimatedIcon(EviloIcons.kind(kind), null, label = "capsule-type") })
            }
        }
    }
}

@Composable
private fun HomeCapsuleEdge(
    interactive: Boolean,
    enabled: Boolean,
    open: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    restoreFocus: Boolean,
    currentValue: String? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val triggerFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    var returnFocus by remember { mutableStateOf(false) }
    LaunchedEffect(open, interactive, enabled, restoreFocus) {
        when {
            open -> returnFocus = inputMode.inputMode == InputMode.Keyboard
            !interactive -> returnFocus = false
            // Another capsule menu is open: only the control that finally closes it restores focus.
            !restoreFocus -> returnFocus = false
            enabled && returnFocus -> {
                // A kind change can temporarily disable its trigger while the preference is saved.
                returnFocus = false
                if (inputMode.inputMode == InputMode.Keyboard) triggerFocus.requestFocus()
            }
        }
    }
    Box(Modifier.size(CapsuleSlot), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().padding(CapsuleItemInset), contentAlignment = Alignment.Center) {
            AnimatedVisibility(open,
                enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.78f),
                exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.78f)) {
                Box(Modifier.fillMaxSize().eviloNavigationSelection(CircleShape))
            }
            val action = if (interactive) Modifier.fillMaxSize().clip(CircleShape)
                .focusRequester(triggerFocus)
                .clickable(
                    interactionSource = interactions,
                    indication = capsuleIndication(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    contentDescription = label
                    if (currentValue != null) stateDescription = currentValue
                } else Modifier.fillMaxSize()
            Box(action, contentAlignment = Alignment.Center) {
                CapsuleIcon(open, interactions, icon)
            }
        }
    }
}

// Touch feedback comes from the icon. Keep the platform's focus indication for keyboard users.
@Composable
private fun capsuleIndication() =
    if (LocalInputModeManager.current.inputMode == InputMode.Keyboard) LocalIndication.current else null

/** Animate only the artwork. The action, semantics and focus bounds stay at their full size. */
@Composable
private fun CapsuleIcon(selected: Boolean, interactions: MutableInteractionSource, icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val pressed by interactions.collectIsPressedAsState()
    val restingScale = if (selected) 1.08f else 1f
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else restingScale,
        animationSpec = if (pressed) EviloMotion.CapsulePress else EviloMotion.CapsuleRelease,
        label = "capsule-icon-scale",
    )
    val tint by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurface,
        EviloMotion.componentSpec(), label = "capsule-icon-tint")
    // Rasterize the vector at its settled size. Only the transition needs fractional scaling.
    Box(Modifier.size(if (selected) 26.dp else 24.dp).graphicsLayer {
        scaleX = scale / restingScale
        scaleY = scaleX
        translationY = -(scale - 1f).coerceAtLeast(0f) / 0.08f * 1.dp.roundToPx()
    }, propagateMinConstraints = true) {
        CompositionLocalProvider(LocalContentColor provides tint, content = icon)
    }
}

/**
 * One panel serves both fixed controls. The capsule never moves: switching menus only swaps the
 * panel's content, and the panel scales away from whichever control is active.
 */
@Composable
internal fun HomeCapsuleMenu(
    state: PluginHomeState,
    overlay: HomeOverlay?,
    capsuleBounds: Rect?,
    containerBounds: Rect?,
    backdrop: EviloNavigationBackdrop?,
    dispatch: (PluginHomeIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = overlay != null
    // Keep the last menu composed while its panel animates out.
    val retained = remember { arrayOfNulls<HomeOverlay>(1) }
    if (overlay != null) retained[0] = overlay
    val menu = overlay ?: retained[0] ?: return
    val bounds = capsuleBounds ?: return
    val container = containerBounds ?: return
    if (!visibility.currentState && !visibility.targetState) return
    val rtl = layoutDirection == LayoutDirection.Rtl
    // The panel's end edge sits on the capsule's end edge; it grows from the active control's center.
    val triggerCenterFromEnd = when (menu) {
        HomeOverlay.More -> CapsulePadding + CapsuleSlot * 1.5f + CapsuleGap
        else -> CapsulePadding + CapsuleSlot / 2
    }
    val totalMenuWidth = CapsuleMenuWidth + CapsuleMenuShadowPad * 2
    val pivotX = (CapsuleMenuShadowPad.value +
        if (rtl) triggerCenterFromEnd.value else CapsuleMenuWidth.value - triggerCenterFromEnd.value) /
        totalMenuWidth.value
    val transformOrigin = TransformOrigin(pivotX.coerceIn(0f, 1f), 1f)
    val topInset = WindowInsets.safeDrawing.getTop(density)
    val maxHeight = with(density) {
        (bounds.top - CapsuleMenuGap.toPx() - topInset - container.top).coerceAtLeast(0f).toDp()
    }.coerceAtLeast(CapsuleMenuRowHeight + 20.dp)
    AnimatedVisibility(visibleState = visibility,
        modifier = modifier.graphicsLayer {
            val shadowPadPx = CapsuleMenuShadowPad.toPx()
            translationX = if (rtl) bounds.left - container.left - shadowPadPx
                else bounds.right - container.right + shadowPadPx
            translationY = bounds.top - CapsuleMenuGap.toPx() - container.bottom + shadowPadPx
        },
        enter = fadeIn(EviloMotion.componentSpec()) +
            scaleIn(EviloMotion.componentSpec(), initialScale = 0.94f, transformOrigin = transformOrigin),
        exit = fadeOut(EviloMotion.exitSpec()) +
            scaleOut(EviloMotion.exitSpec(), targetScale = 0.94f, transformOrigin = transformOrigin)) {
        Box(Modifier.padding(CapsuleMenuShadowPad)) {
            CapsuleMenuPanel(menu, state, maxHeight, backdrop, dispatch)
        }
    }
}

@Composable
private fun CapsuleMenuPanel(menu: HomeOverlay, state: PluginHomeState, maxHeight: Dp,
    backdrop: EviloNavigationBackdrop?, dispatch: (PluginHomeIntent) -> Unit) {
    val focus = LocalFocusManager.current
    val inputMode = LocalInputModeManager.current
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(menu) {
        if (inputMode.inputMode == InputMode.Keyboard) initialFocus.requestFocus()
    }
    Box(Modifier.width(CapsuleMenuWidth).eviloNavigationGlass(CapsulePanelShape, backdrop, panel = true)
        .onPreviewKeyEvent { event ->
            when {
                event.type != KeyEventType.KeyDown -> false
                event.key == Key.DirectionDown || event.key == Key.DirectionUp -> {
                    inputMode.requestInputMode(InputMode.Keyboard)
                    focus.moveFocus(if (event.key == Key.DirectionDown) FocusDirection.Next else FocusDirection.Previous)
                    true
                }
                else -> false
            }
        }) {
        AnimatedContent(targetState = menu,
            transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
            label = "capsule-menu") { shown ->
            val current = shown == menu
            Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (shown) {
                    HomeOverlay.More -> {
                        HomeCapsuleMenuItem(stringResource(Res.string.settings_title), EviloIcons.Settings,
                            modifier = if (current) Modifier.focusRequester(initialFocus) else Modifier,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SETTINGS)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.browse_manage_installed), EviloIcons.Link,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.PLUGINS)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.plugin_updates_title), EviloIcons.Refresh,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.UPDATES)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.downloads_title), EviloIcons.Download,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.DOWNLOADS)) })
                    }
                    HomeOverlay.ContentKinds -> MediaKind.entries.forEach { choice ->
                        HomeCapsuleMenuItem(mediaKindLabel(choice), EviloIcons.kind(choice),
                            selected = choice == state.displayedKind, count = state.kindCounts[choice] ?: 0,
                            enabled = state.canMutate,
                            modifier = if (current && choice == state.displayedKind) Modifier.focusRequester(initialFocus)
                                else Modifier,
                            onClick = { dispatch(PluginHomeIntent.SelectKind(choice)) })
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun HomeCapsuleMenuItem(label: String, icon: ImageVector, onClick: () -> Unit, selected: Boolean = false,
    count: Int? = null, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val foreground = if (selected) colors.onPrimaryContainer else colors.onSurface
    DropdownMenuItem(
        text = { Text(label) }, onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = CapsuleMenuRowHeight)
            .then(if (selected) Modifier.eviloNavigationSelection(shape, panel = true) else Modifier).clip(shape),
        colors = MenuDefaults.itemColors(textColor = foreground, leadingIconColor = foreground,
            trailingIconColor = if (selected) foreground else colors.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        leadingIcon = {
            Box(Modifier.size(32.dp).background(if (selected) colors.onPrimaryContainer.copy(alpha = 0.09f)
                else colors.surfaceContainerHigh, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp))
            }
        },
        trailingIcon = if (selected || count != null) {
            {
                if (selected) Icon(EviloIcons.Check, stringResource(Res.string.home_kind_selected), Modifier.size(20.dp))
                else if (count != null) Text(count.toString(), style = MaterialTheme.typography.labelMedium)
            }
        } else null,
    )
}

@Composable
private fun HomeCapsuleTabs(tabs: List<HomeDestination>, current: HomeDestination, tabWidth: Dp, scroll: ScrollState,
    enabled: Boolean, modifier: Modifier, dispatch: (PluginHomeIntent) -> Unit) {
    val density = LocalDensity.current
    val slotPixels = with(density) { tabWidth.roundToPx() }
    val gapPixels = with(density) { CapsuleGap.roundToPx() }
    val index = tabs.indexOf(current)
    val selectionOffset = index.coerceAtLeast(0) * (slotPixels + gapPixels)
    LaunchedEffect(enabled, index, selectionOffset, slotPixels, scroll.viewportSize, scroll.maxValue) {
        if (!enabled || index < 0) return@LaunchedEffect
        val viewport = scroll.viewportSize
        if (viewport <= 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val position = scroll.value
        val end = selectionOffset + slotPixels
        val target = when {
            selectionOffset < position -> selectionOffset
            end > position + viewport -> end - viewport
            else -> position
        }.coerceIn(0, scroll.maxValue)
        if (target != position) scroll.animateScrollTo(target, EviloMotion.capsuleSelectionSpec())
    }
    val viewport = if (enabled) Modifier.horizontalScroll(scroll) else Modifier.clipToBounds()
        .wrapContentWidth(Alignment.Start, unbounded = true).offset { IntOffset(-scroll.value, 0) }
    Box(modifier.height(CapsuleSlot).then(viewport), contentAlignment = Alignment.TopStart) {
        if (index >= 0) {
            CapsuleIndicator(index, tabWidth, slotPixels + gapPixels)
        }
        Row(if (enabled) Modifier.selectableGroup() else Modifier, horizontalArrangement = Arrangement.spacedBy(CapsuleGap)) {
            tabs.forEach { tab -> key(tab) {
                val selected = tab == current
                val interactions = remember { MutableInteractionSource() }
                val action = if (enabled) Modifier.clip(CircleShape).selectable(selected = selected, role = Role.Tab,
                    interactionSource = interactions, indication = capsuleIndication(),
                    onClick = { if (!selected) dispatch(PluginHomeIntent.Navigate(tab)) }) else Modifier
                Box(Modifier.size(tabWidth, CapsuleSlot).padding(CapsuleItemInset).then(action),
                    contentAlignment = Alignment.Center) {
                    CapsuleIcon(selected, interactions) {
                        Icon(homeDestinationIcon(tab), if (enabled) homeDestinationLabel(tab) else null)
                    }
                }
            } }
        }
    }
}

/** The two positions travel in tab units so density and width changes cannot create a false jump. */
@Composable
internal fun CapsuleIndicator(index: Int, tabWidth: Dp, stridePx: Int) {
    val lead by animateFloatAsState(index.toFloat(), EviloMotion.CapsuleLead, label = "capsule-lead")
    val follow by animateFloatAsState(index.toFloat(), EviloMotion.CapsuleFollow, label = "capsule-follow")
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(Modifier.size(tabWidth, CapsuleSlot).padding(CapsuleItemInset)
        .graphicsLayer {
            val separation = abs(lead - follow) * stridePx
            val stretch = (separation / size.width.coerceAtLeast(1f)).coerceAtMost(0.30f)
            translationX = direction * (lead + follow) * 0.5f * stridePx
            scaleX = 1f + stretch
            scaleY = 1f - stretch * 0.27f
        }
        .eviloNavigationSelection(CircleShape))
}

@Composable
internal fun homeDestinationLabel(destination: HomeDestination): String = stringResource(when (destination) {
    HomeDestination.BROWSE -> Res.string.home_browse
    HomeDestination.HISTORY -> Res.string.my_history
    HomeDestination.UPDATES -> Res.string.my_updates
    HomeDestination.FAVORITES -> Res.string.my_favorites
})

internal fun homeDestinationIcon(destination: HomeDestination) = when (destination) {
    HomeDestination.BROWSE -> EviloIcons.Browse
    HomeDestination.HISTORY -> EviloIcons.History
    HomeDestination.UPDATES -> EviloIcons.Updates
    HomeDestination.FAVORITES -> EviloIcons.Favorite
}

internal val LocalHomeCapsuleScroll = staticCompositionLocalOf<HomeCapsuleScroll?> { null }

internal class HomeCapsuleScroll {
    var hidden by mutableStateOf(false)
        private set
    private var travel = 0f

    fun onScroll(forward: Float, atStart: Boolean, hideAfter: Float, showAfter: Float) {
        if (atStart) {
            reveal()
        } else if (forward.isFinite() && forward != 0f) {
            if (travel * forward < 0f) travel = 0f
            travel = (travel + forward).coerceIn(-showAfter, hideAfter)
            if (travel >= hideAfter) hidden = true
            if (travel <= -showAfter) hidden = false
        }
    }

    fun reveal() {
        hidden = false
        travel = 0f
    }
}

/** Observe only the active root list and don't consume any of its scroll. */
@Composable
internal fun Modifier.observeHomeCapsuleScroll(enabled: Boolean, atStart: () -> Boolean): Modifier {
    val capsule = LocalHomeCapsuleScroll.current?.takeIf { enabled } ?: return this
    val latestAtStart by rememberUpdatedState(atStart)
    val hideAfter = with(LocalDensity.current) { 24.dp.toPx() }
    val showAfter = with(LocalDensity.current) { 16.dp.toPx() }
    LaunchedEffect(capsule) {
        snapshotFlow { latestAtStart() }.collect { if (it) capsule.reveal() }
    }
    val connection = remember(capsule, hideAfter, showAfter) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) capsule.onScroll(-consumed.y, latestAtStart(), hideAfter, showAfter)
                return Offset.Zero
            }
        }
    }
    return nestedScroll(connection)
}
