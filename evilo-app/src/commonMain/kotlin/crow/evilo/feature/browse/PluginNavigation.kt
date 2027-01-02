package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.ui.LocalEviloMotionSettings
import crow.evilo.ui.eviloPanelTransform
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloNavigationBackdrop
import crow.evilo.ui.eviloHorizontalEdgeFade
import crow.evilo.ui.eviloNavigationGlass
import crow.evilo.ui.eviloNavigationSelection
import crow.evilo.ui.eviloTransitionInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

private val CapsuleSlot = 52.dp
private val CapsuleGap = 4.dp
private val CapsuleDividerWidth = 0.5.dp
private val CapsuleDividerHeight = 24.dp
private val CapsulePadding = 8.dp
private val CapsuleTabsEdgeFade = 16.dp
private val CapsuleOverflowFadeRange = 2.dp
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
    menuTransition: Transition<HomeOverlay?>? = null,
) {
    val kind = state.displayedKind
    val tabs = kind.homeNavigation.destinations
    val interactive = visibility.targetState && enabled
    var togglePending by remember { mutableStateOf(false) }
    LaunchedEffect(menuTransition?.currentState, menuTransition?.targetState, menuTransition?.isRunning, state.overlay) {
        if (menuTransition == null || menuTransition.currentState == state.overlay &&
            menuTransition.currentState == menuTransition.targetState && !menuTransition.isRunning) togglePending = false
    }
    fun menuSettled(): Boolean = !togglePending && (menuTransition == null ||
        menuTransition.currentState == menuTransition.targetState && !menuTransition.isRunning)
    val tabsEnabled = interactive && state.overlay == null && menuSettled()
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
                // Keep the triggers drawn normally while motion runs, but ignore repeat events.
                HomeCapsuleEdge(interactive, enabled = interactive, open = moreOpen,
                    label = stringResource(Res.string.home_more), restoreFocus = focusReturnAllowed,
                    onClick = { if (menuSettled()) { togglePending = true; if (moreOpen) dismissMore() else dispatch(PluginHomeIntent.ShowMore) } },
                    icon = { Icon(EviloIcons.More, null) })
                val dismissType = { dispatch(PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.ContentKinds)) }
                HomeCapsuleEdge(interactive, enabled = typeOpen || (interactive && state.canMutate), open = typeOpen,
                    label = stringResource(Res.string.home_select_kind), currentValue = mediaKindLabel(kind),
                    restoreFocus = focusReturnAllowed,
                    onClick = { if (menuSettled()) { togglePending = true; if (typeOpen) dismissType() else dispatch(PluginHomeIntent.ShowContentKinds) } },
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
            // Reserve outer shadow padding inside the animated container so the
            // scaled/faded selection is never clipped on Android HWUI.
            val selectionContainer = CapsuleSlot + CapsuleItemInset * 4
            val selectionShadowPad = CapsuleItemInset * 3
            AnimatedVisibility(open,
                modifier = Modifier.requiredSize(selectionContainer),
                enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.78f),
                exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.78f)) {
                Box(Modifier.fillMaxSize().padding(selectionShadowPad)) {
                    Box(Modifier.fillMaxSize().eviloNavigationSelection(CircleShape))
                }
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
    menuTransition: Transition<HomeOverlay?>? = null,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val transition = menuTransition ?: updateTransition(overlay, label = "capsule-overlay")
    val panelStyle = LocalEviloMotionSettings.current.panel
    // Keep the last menu composed while its panel animates out.
    val retained = remember { arrayOfNulls<HomeOverlay>(1) }
    if (overlay != null) retained[0] = overlay
    val menu = overlay ?: retained[0] ?: return
    val bounds = capsuleBounds ?: return
    val container = containerBounds ?: return
    if (transition.currentState == null && transition.targetState == null && !transition.isRunning) return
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
    transition.AnimatedVisibility(visible = { it != null },
        modifier = modifier.graphicsLayer {
            val shadowPadPx = CapsuleMenuShadowPad.toPx()
            translationX = if (rtl) bounds.left - container.left - shadowPadPx
                else bounds.right - container.right + shadowPadPx
            translationY = bounds.top - CapsuleMenuGap.toPx() - container.bottom + shadowPadPx
        },
        enter = fadeIn(EviloMotion.componentSpec()) + if (panelStyle == PanelTransitionStyle.FADE) androidx.compose.animation.EnterTransition.None else
            scaleIn(EviloMotion.componentSpec(), initialScale = 0.94f, transformOrigin = transformOrigin),
        exit = fadeOut(EviloMotion.exitSpec()) + if (panelStyle == PanelTransitionStyle.FADE) androidx.compose.animation.ExitTransition.None else
            scaleOut(EviloMotion.exitSpec(), targetScale = 0.94f, transformOrigin = transformOrigin)) {
        Box(Modifier.padding(CapsuleMenuShadowPad)) {
            CapsuleMenuPanel(menu, state, maxHeight, backdrop, dispatch, transition)
        }
    }
}

@Composable
private fun CapsuleMenuPanel(menu: HomeOverlay, state: PluginHomeState, maxHeight: Dp,
    backdrop: EviloNavigationBackdrop?, dispatch: (PluginHomeIntent) -> Unit,
    transition: Transition<HomeOverlay?>) {
    val focus = LocalFocusManager.current
    val inputMode = LocalInputModeManager.current
    val initialFocus = remember { FocusRequester() }
    val panelStyle = LocalEviloMotionSettings.current.panel
    LaunchedEffect(menu, transition.isRunning) {
        if (transition.currentState == transition.targetState && !transition.isRunning &&
            state.overlay == menu && inputMode.inputMode == InputMode.Keyboard) initialFocus.requestFocus()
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
        transition.AnimatedContent(
            transitionSpec = {
                eviloPanelTransform(panelStyle).using(SizeTransform(clip = false) { _, _ -> EviloMotion.componentSpec() })
            }) { shown ->
            val current = shown != null && shown == state.overlay
            val settled = transition.currentState == transition.targetState && !transition.isRunning
            if (shown != null) Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(10.dp)
                .eviloTransitionInput(current && settled),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (shown) {
                    HomeOverlay.More -> {
                        HomeCapsuleMenuItem(stringResource(Res.string.settings_title), EviloIcons.Settings,
                            modifier = if (current) Modifier.focusRequester(initialFocus) else Modifier,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SETTINGS)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.source_title), EviloIcons.Link,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SOURCES)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.more_installed), EviloIcons.Check,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.PLUGINS)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.plugin_updates_title), EviloIcons.Refresh,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.UPDATES)) })
                        HomeCapsuleMenuItem(stringResource(Res.string.downloads_title), EviloIcons.Download,
                            onClick = { dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.DOWNLOADS)) })
                    }
                    HomeOverlay.ContentKinds -> selectableMediaKinds.forEach { choice ->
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
internal fun HomeCapsuleMenuItem(label: String, icon: ImageVector, onClick: () -> Unit, selected: Boolean = false,
    count: Int? = null, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val foreground = if (selected) colors.onPrimaryContainer else colors.onSurface
    DropdownMenuItem(
        text = { Text(label) }, onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = CapsuleMenuRowHeight)
            .semantics { this.selected = selected }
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

private const val CapsuleHoldLiftMillis = 140L

internal data class CapsuleDragState(
    val dragging: Boolean = false,
    val position: Float = 0f,
    val overscroll: Float = 0f,
    val releaseId: Int = 0,
    val releaseVelocity: Float = 0f,
)

/**
 * Smoothly pulls drag positions toward tab centers while accelerating across midpoints,
 * and applies progressive rubber-band resistance past either end of the strip.
 */
internal fun capsuleMagneticPosition(rawPosition: Float, maxIndex: Int): Float {
    if (maxIndex <= 0) return 0f
    val max = maxIndex.toFloat()
    if (rawPosition < 0f || rawPosition > max) {
        val clamped = rawPosition.coerceIn(0f, max)
        val overflow = rawPosition - clamped
        return clamped + overflow / (1f + abs(overflow) * 2.8f) * 0.42f
    }
    val nearest = rawPosition.roundToInt().coerceIn(0, maxIndex)
    val delta = rawPosition - nearest
    val magneticDelta = delta - (0.28f / (2f * PI.toFloat())) * sin(2f * PI.toFloat() * delta)
    return nearest + magneticDelta
}

internal fun capsuleOverscroll(rawPosition: Float, maxIndex: Int): Float {
    if (maxIndex <= 0) return 0f
    val clamped = rawPosition.coerceIn(0f, maxIndex.toFloat())
    val overflow = rawPosition - clamped
    return if (overflow == 0f) 0f else overflow / (1f + abs(overflow) * 2.8f)
}

private const val CapsuleOverscrollFadeRange = 0.32f
private const val CapsuleLiftScale = 1.12f

/**
 * Overflow of the lifted pill past the visible tab viewport. The lift itself widens
 * the pill beyond the edge slot, so the fade must begin before any overscroll occurs.
 */
internal fun capsuleLiftedEdgeOverflow(
    position: Float,
    overscroll: Float,
    dragging: Boolean,
    stridePx: Int,
    slotPx: Int,
    insetPx: Float,
    scrollValue: Int,
    viewportWidthPx: Int,
): Pair<Float, Float> {
    if (!dragging) return 0f to 0f
    val edgeStretch = (abs(overscroll) * 0.28f).coerceAtMost(0.14f)
    val half = ((slotPx.toFloat() - 2f * insetPx).coerceAtLeast(0f) *
        CapsuleLiftScale * (1f + edgeStretch)) * 0.5f
    val center = slotPx * 0.5f + position * stridePx
    val start = (scrollValue + half - center).coerceAtLeast(0f)
    val end = (center + half - (scrollValue + viewportWidthPx)).coerceAtLeast(0f)
    return start to end
}

/**
 * Returns physical left/right fade widths. Scroll clipping fades by the hidden distance,
 * so a sub-pixel overflow does not dim a full edge; drag fade starts as soon as the
 * lifted pill extends past an edge.
 */
internal fun capsuleTabEdgeFades(
    scrollValue: Int,
    maxScroll: Int,
    overscroll: Float,
    dragging: Boolean,
    rtl: Boolean,
    fadePx: Float,
    dragOverflowStartPx: Float = 0f,
    dragOverflowEndPx: Float = 0f,
    overflowFadeRangePx: Float = 0f,
): Pair<Float, Float> {
    if (fadePx <= 0f) return 0f to 0f
    val dragFade = if (dragging) {
        (abs(overscroll) / CapsuleOverscrollFadeRange).coerceIn(0f, 1f) * fadePx
    } else 0f
    val overflowStartFade = if (dragging && dragOverflowStartPx > 0f && overflowFadeRangePx > 0f) {
        (dragOverflowStartPx / overflowFadeRangePx).coerceIn(0f, 1f) * fadePx
    } else 0f
    val overflowEndFade = if (dragging && dragOverflowEndPx > 0f && overflowFadeRangePx > 0f) {
        (dragOverflowEndPx / overflowFadeRangePx).coerceIn(0f, 1f) * fadePx
    } else 0f
    val logicalStart = maxOf(
        scrollValue.coerceAtLeast(0).toFloat(),
        if (dragging && overscroll < 0f) dragFade else 0f,
        overflowStartFade,
    ).coerceIn(0f, fadePx)
    val logicalEnd = maxOf(
        (maxScroll.coerceAtLeast(0) - scrollValue.coerceAtLeast(0)).toFloat(),
        if (dragging && overscroll > 0f) dragFade else 0f,
        overflowEndFade,
    ).coerceIn(0f, fadePx)
    return if (rtl) logicalEnd to logicalStart else logicalStart to logicalEnd
}

@Composable
private fun HomeCapsuleTabs(tabs: List<HomeDestination>, current: HomeDestination, tabWidth: Dp, scroll: ScrollState,
    enabled: Boolean, modifier: Modifier, dispatch: (PluginHomeIntent) -> Unit) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val haptic = LocalHapticFeedback.current
    val rtl = layoutDirection == LayoutDirection.Rtl
    val slotPixels = with(density) { tabWidth.roundToPx() }
    val gapPixels = with(density) { CapsuleGap.roundToPx() }
    val stridePx = (slotPixels + gapPixels).coerceAtLeast(1)
    val contentWidth = (tabs.size * slotPixels + (tabs.size - 1).coerceAtLeast(0) * gapPixels).toFloat()
    val index = tabs.indexOf(current)
    val selectionOffset = index.coerceAtLeast(0) * stridePx

    var dragState by remember { mutableStateOf(CapsuleDragState()) }
    var dragHoveredIndex by remember { mutableStateOf<Int?>(null) }
    val latestTabs by rememberUpdatedState(tabs)
    val latestIndex by rememberUpdatedState(index)
    val latestDispatch by rememberUpdatedState(dispatch)

    LaunchedEffect(enabled, tabs) {
        if (!enabled || dragHoveredIndex?.let { it !in tabs.indices } == true) {
            dragHoveredIndex = null
            if (dragState.dragging) {
                dragState = dragState.copy(
                    dragging = false,
                    overscroll = 0f,
                    releaseId = dragState.releaseId + 1,
                    releaseVelocity = 0f,
                )
            }
        }
    }

    LaunchedEffect(enabled, index, selectionOffset, slotPixels, scroll.viewportSize, scroll.maxValue, dragState.dragging) {
        if (!enabled || index < 0 || dragState.dragging) return@LaunchedEffect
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

    val dragGesture = if (enabled && tabs.size > 1) {
        Modifier.pointerInput(tabs.size, slotPixels, stridePx, rtl, scroll) {
            fun rawTabPosition(x: Float): Float {
                val localX = if (rtl) contentWidth - x else x
                return (localX - slotPixels * 0.5f) / stridePx.toFloat()
            }
            val touchSlop = viewConfiguration.touchSlop
            val dragStartSlop = (touchSlop * 0.45f).coerceAtLeast(4f)
            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val maxIndex = latestTabs.lastIndex
                    if (maxIndex <= 0) return@awaitEachGesture
                    val downRaw = rawTabPosition(down.position.x)
                    val touchedIndex = downRaw.roundToInt().coerceIn(0, maxIndex)
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var lastX = down.position.x
                    var dragging = false
                    var remainingHoldMs = CapsuleHoldLiftMillis

                    while (!dragging) {
                        val event = withTimeoutOrNull(remainingHoldMs) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        }
                        if (event == null) {
                            // Held briefly in place: lift the glass pill into drag mode.
                            dragging = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        if (!change.pressed) return@awaitEachGesture
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        lastX = change.position.x
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (abs(dy) > touchSlop && abs(dy) > abs(dx)) return@awaitEachGesture
                        val immediateDragAllowed = scroll.maxValue == 0 || touchedIndex == latestIndex
                        if (immediateDragAllowed && abs(dx) > dragStartSlop && abs(dx) >= abs(dy)) {
                            dragging = true
                            change.consume()
                            break
                        }
                        val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
                        remainingHoldMs = (CapsuleHoldLiftMillis - elapsed).coerceAtLeast(1L)
                    }

                    val initialRaw = rawTabPosition(lastX)
                    var hovered = initialRaw.roundToInt().coerceIn(0, maxIndex)
                    dragHoveredIndex = hovered
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dragState = dragState.copy(
                        dragging = true,
                        position = capsuleMagneticPosition(initialRaw, maxIndex),
                        overscroll = capsuleOverscroll(initialRaw, maxIndex),
                    )

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        lastX = change.position.x
                        val raw = rawTabPosition(lastX)
                        val nextHovered = raw.roundToInt().coerceIn(0, maxIndex)
                        if (nextHovered != hovered) {
                            hovered = nextHovered
                            dragHoveredIndex = nextHovered
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        dragState = dragState.copy(
                            dragging = true,
                            position = capsuleMagneticPosition(raw, maxIndex),
                            overscroll = capsuleOverscroll(raw, maxIndex),
                        )
                    }

                    val finalRaw = rawTabPosition(lastX)
                    val targetIndex = finalRaw.roundToInt().coerceIn(0, maxIndex)
                    val velocityPx = velocityTracker.calculateVelocity().x
                    val velocityTabs = (if (rtl) -velocityPx else velocityPx) / stridePx.toFloat()
                    dragHoveredIndex = null
                    dragState = CapsuleDragState(
                        dragging = false,
                        position = targetIndex.toFloat(),
                        overscroll = 0f,
                        releaseId = dragState.releaseId + 1,
                        releaseVelocity = velocityTabs,
                    )
                    val targetTab = latestTabs.getOrNull(targetIndex)
                    if (targetTab != null && targetIndex != latestIndex) {
                        latestDispatch(PluginHomeIntent.Navigate(targetTab))
                    }
                }
            } finally {
                if (dragState.dragging) {
                    dragHoveredIndex = null
                    dragState = dragState.copy(dragging = false, overscroll = 0f, releaseId = dragState.releaseId + 1, releaseVelocity = 0f)
                }
            }
        }
    } else Modifier

    val activeIndex = dragHoveredIndex ?: index
    val viewport = if (enabled) Modifier.horizontalScroll(scroll) else Modifier.clipToBounds()
        .wrapContentWidth(Alignment.Start, unbounded = true).offset { IntOffset(-scroll.value, 0) }
    val maxScroll = scroll.maxValue.takeIf { it != Int.MAX_VALUE }?.coerceAtLeast(0) ?: 0
    val edgeFadePx = with(density) { CapsuleTabsEdgeFade.toPx() }
    val insetPx = with(density) { CapsuleItemInset.toPx() }
    val viewportWidthPx = scroll.viewportSize.takeIf { it > 0 } ?: contentWidth.toInt()
    val (dragOverflowStartPx, dragOverflowEndPx) = capsuleLiftedEdgeOverflow(
        position = dragState.position,
        overscroll = dragState.overscroll,
        dragging = dragState.dragging,
        stridePx = stridePx,
        slotPx = slotPixels,
        insetPx = insetPx,
        scrollValue = scroll.value,
        viewportWidthPx = viewportWidthPx,
    )
    val (leftFadePx, rightFadePx) = capsuleTabEdgeFades(
        scrollValue = scroll.value,
        maxScroll = maxScroll,
        overscroll = dragState.overscroll,
        dragging = dragState.dragging,
        rtl = rtl,
        fadePx = edgeFadePx,
        dragOverflowStartPx = dragOverflowStartPx,
        dragOverflowEndPx = dragOverflowEndPx,
        overflowFadeRangePx = with(density) { CapsuleOverflowFadeRange.toPx() },
    )
    // Fade in as soon as the lifted pill overflows; settle on the button transition.
    val leftFade by animateDpAsState(
        targetValue = with(density) { leftFadePx.toDp() },
        animationSpec = EviloMotion.componentSpec(),
        label = "capsule-left-fade",
    )
    val rightFade by animateDpAsState(
        targetValue = with(density) { rightFadePx.toDp() },
        animationSpec = EviloMotion.componentSpec(),
        label = "capsule-right-fade",
    )
    // The rounded mask cap starts at the tab viewport edge, so the fade reaches full
    // transparency inside the visible strip instead of hiding under the capsule padding.
    val edgeFade = Modifier.eviloHorizontalEdgeFade(
        left = leftFade,
        right = rightFade,
        roundedLeft = !rtl,
        roundedRight = rtl,
    )
    // Keep mask-layer bounds taller than the slot so the lifted pill and its shadow never clip.
    Box(modifier.height(HomeCapsuleHeight).then(edgeFade).then(viewport).then(dragGesture),
        contentAlignment = Alignment.CenterStart) {
        if (index >= 0) {
            CapsuleIndicator(index, tabWidth, stridePx, dragState)
        }
        Row(if (enabled) Modifier.selectableGroup() else Modifier, horizontalArrangement = Arrangement.spacedBy(CapsuleGap)) {
            tabs.forEachIndexed { tabIndex, tab -> key(tab) {
                val selected = tab == current
                val highlighted = tabIndex == activeIndex
                val interactions = remember { MutableInteractionSource() }
                val action = if (enabled) Modifier.clip(CircleShape).selectable(selected = selected, role = Role.Tab,
                    interactionSource = interactions, indication = capsuleIndication(),
                    onClick = { if (!selected) dispatch(PluginHomeIntent.Navigate(tab)) }) else Modifier
                Box(Modifier.size(tabWidth, CapsuleSlot).padding(CapsuleItemInset).then(action),
                    contentAlignment = Alignment.Center) {
                    CapsuleIcon(highlighted, interactions) {
                        Icon(homeDestinationIcon(tab), if (enabled) homeDestinationLabel(tab) else null)
                    }
                }
            } }
        }
    }
}

/** The two positions travel in tab units so density and width changes cannot create a false jump. */
@Composable
internal fun CapsuleIndicator(
    index: Int,
    tabWidth: Dp,
    stridePx: Int,
    drag: CapsuleDragState = CapsuleDragState(),
) {
    val lead = remember { Animatable(index.toFloat()) }
    val follow = remember { Animatable(index.toFloat()) }
    val lift = remember { Animatable(0f) }
    val squish = remember { Animatable(0f) }
    var settledIndex by remember { mutableIntStateOf(index) }
    var lastReleaseId by remember { mutableIntStateOf(drag.releaseId) }
    val latestDrag by rememberUpdatedState(drag)

    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(drag.dragging) {
        val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val target = if (drag.dragging) 1f else 0f
        if (motionScale == 0f) {
            lift.snapTo(target)
        } else {
            lift.animateTo(target, EviloMotion.CapsuleLift)
        }
    }

    LaunchedEffect(index, drag.dragging, drag.releaseId) {
        val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (drag.dragging) {
            if (motionScale == 0f) {
                snapshotFlow { latestDrag.position }.collect { target ->
                    lead.snapTo(target)
                    follow.snapTo(target)
                    squish.snapTo(0f)
                }
            } else {
                var followVel = 0f
                var lastNanos = 0L
                while (true) {
                    val (nextLead, nextFollow) = withFrameNanos { frameNanos ->
                        val target = latestDrag.position
                        val dt = if (lastNanos == 0L) 1f / 60f
                        else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
                        lastNanos = frameNanos
                        // Lead tracks the magnetic target directly; follow trails on a spring for liquid stretch.
                        val leadAlpha = 1f - exp(-45f * dt)
                        val updatedLead = lead.value + (target - lead.value) * leadAlpha
                        val acc = (updatedLead - follow.value) * 620f - followVel * 32f
                        followVel += acc * dt
                        updatedLead to (follow.value + followVel * dt)
                    }
                    lead.snapTo(nextLead)
                    follow.snapTo(nextFollow)
                }
            }
            return@LaunchedEffect
        }

        val target = index.toFloat()
        val fromRelease = drag.releaseId != lastReleaseId
        val fromIndexChange = index != settledIndex
        lastReleaseId = drag.releaseId
        settledIndex = index

        if (motionScale == 0f) {
            lead.snapTo(target)
            follow.snapTo(target)
            squish.snapTo(0f)
            return@LaunchedEffect
        }

        if (!fromRelease && !fromIndexChange && abs(lead.value - target) < 0.001f && abs(follow.value - target) < 0.001f) {
            return@LaunchedEffect
        }

        val initialVelocity = if (fromRelease) drag.releaseVelocity.coerceIn(-18f, 18f) else 0f
        val distance = abs(target - lead.value)
        val squishImpulse = when {
            fromRelease -> -(1.5f + (abs(initialVelocity) * 0.14f + distance * 0.55f).coerceAtMost(1.8f))
            fromIndexChange -> -(1.3f + (distance * 0.50f).coerceAtMost(1.6f))
            else -> 0f
        }

        launch { lead.animateTo(target, EviloMotion.CapsuleLead, initialVelocity = initialVelocity) }
        launch { follow.animateTo(target, EviloMotion.CapsuleFollow, initialVelocity = initialVelocity * 0.65f) }
        if (squishImpulse != 0f) {
            launch {
                if (!fromRelease && distance > 0.75f) {
                    delay(80)
                }
                squish.animateTo(0f, EviloMotion.CapsuleSquish, initialVelocity = squishImpulse)
            }
        }
    }

    Box(Modifier.size(tabWidth, CapsuleSlot).padding(CapsuleItemInset)
        .graphicsLayer {
            val separation = abs(lead.value - follow.value) * stridePx
            val travelStretch = (separation / size.width.coerceAtLeast(1f)).coerceAtMost(0.30f)
            val edgeStretch = if (latestDrag.dragging) (abs(latestDrag.overscroll) * 0.28f).coerceAtMost(0.14f) else 0f
            val stretch = (travelStretch + edgeStretch).coerceAtMost(0.32f)
            val liftScale = 1f + lift.value * 0.12f
            val jelly = squish.value.coerceIn(-0.14f, 0.16f)
            translationX = direction * (lead.value + follow.value) * 0.5f * stridePx
            scaleX = (1f + stretch + jelly) * liftScale
            scaleY = (1f - stretch * 0.27f - jelly * 0.72f) * liftScale
        }
        .eviloNavigationSelection(CircleShape)
        .drawWithContent {
            drawContent()
            val highlight = lift.value.coerceIn(0f, 1f)
            if (highlight > 0.01f) {
                val radius = size.minDimension * 0.5f
                val specular = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = (if (dark) 0.34f else 0.72f) * highlight),
                        Color.Transparent,
                        Color.White.copy(alpha = (if (dark) 0.14f else 0.28f) * highlight),
                    )
                )
                drawRoundRect(
                    brush = specular,
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = 1.25.dp.toPx()),
                )
            }
        })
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
