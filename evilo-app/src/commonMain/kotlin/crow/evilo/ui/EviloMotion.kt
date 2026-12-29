package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import crow.evilo.appearance.LayoutTransitionStyle
import crow.evilo.appearance.MotionSettings
import crow.evilo.appearance.PanelTransitionStyle
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.PageTransitionStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object EviloMotion {
    /** Applies the user's motion pace to every shared spec; zero makes transitions instant. */
    var durationScale: Float = 1f
    var settings: MotionSettings = MotionSettings()

    fun scaledDuration(baseMillis: Int): Int =
        if (durationScale <= 0f) 0 else (baseMillis * durationScale).roundToInt().coerceAtLeast(1)

    private fun capsuleSpring(dampingRatio: Float, stiffness: Float): FiniteAnimationSpec<Float> =
        if (durationScale <= 0f || settings.layout == LayoutTransitionStyle.NONE) snap()
        else spring(dampingRatio = dampingRatio, stiffness = stiffness / (durationScale * durationScale), visibilityThreshold = 0.001f)

    const val PageDurationMillis = 460
    val PageSlideDistance = 40.dp
    val NavigationSlideDistance = 56.dp
    const val NavigationSlideMillis = 380
    // Page stacks use a full-width slide with a slight overshoot, an early fade,
    // and a scale settle.
    const val PageSlideMillis = 400
    const val PageFadeMillis = 300
    const val PageScaleMillis = 500
    val PageEasing = CubicBezierEasing(0.48f, 0.19f, 0.05f, 1.03f)
    val PageFadeEasing = CubicBezierEasing(0.4f, 0.4f, 0.17f, 0.9f)
    val PageScaleEasing = CubicBezierEasing(0.55f, 0.55f, 0f, 1f)
    val NavigationEasing = CubicBezierEasing(0.48f, 0.19f, 0.10f, 1f)
    const val CapsuleSlideMillis = 260
    const val CapsuleSelectionMillis = 300
    // Underdamped springs give the glass capsule elastic overshoot, trailing stretch, and a jelly settle.
    val CapsuleLead: FiniteAnimationSpec<Float> get() = capsuleSpring(0.56f, 460f)
    val CapsuleFollow: FiniteAnimationSpec<Float> get() = capsuleSpring(0.64f, 290f)
    val CapsuleLift: FiniteAnimationSpec<Float> get() = capsuleSpring(0.50f, 520f)
    val CapsuleSquish: FiniteAnimationSpec<Float> get() = capsuleSpring(0.36f, 520f)
    const val ComponentDurationMillis = 220
    const val ExitDurationMillis = 180
    const val SlowDurationMillis = 560
    const val ReplacementDurationMillis = 320
    const val SheetDurationMillis = 400
    const val ListInsertSettleDelayMillis = 300
    const val ToastDurationMillis = 5_000L
    val Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val SettleEasing = CubicBezierEasing(0.16f, 0f, 0.12f, 1f)
    val CapsulePress: FiniteAnimationSpec<Float>
        get() = if (durationScale <= 0f) snap() else tween(scaledDuration(80), easing = SettleEasing)
    val CapsuleRelease: FiniteAnimationSpec<Float> get() = capsuleSpring(0.5f, 550f)

    fun <T> spatialSpec(): TweenSpec<T> = tween(
        if (settings.layout == LayoutTransitionStyle.NONE) 0 else scaledDuration(PageDurationMillis),
        easing = when (settings.layout) {
            LayoutTransitionStyle.SMOOTH -> Easing
            LayoutTransitionStyle.SNAPPY -> CubicBezierEasing(0.2f, 0f, 0f, 1f)
            LayoutTransitionStyle.SPRING -> CubicBezierEasing(0.24f, 1.28f, 0.54f, 1f)
            LayoutTransitionStyle.LINEAR, LayoutTransitionStyle.NONE -> LinearEasing
        })
    fun <T> pageSlideSpec(): TweenSpec<T> = tween(scaledDuration(PageSlideMillis), easing = PageEasing)
    fun <T> pageFadeSpec(): TweenSpec<T> = tween(scaledDuration(PageFadeMillis), easing = PageFadeEasing)
    fun <T> pageScaleSpec(): TweenSpec<T> = tween(scaledDuration(PageScaleMillis), easing = PageScaleEasing)
    fun <T> navigationSpec(): TweenSpec<T> = tween(scaledDuration(NavigationSlideMillis), easing = NavigationEasing)
    fun <T> capsuleSlideSpec(): TweenSpec<T> = tween(scaledDuration(CapsuleSlideMillis), easing = NavigationEasing)
    fun <T> capsuleSelectionSpec(): TweenSpec<T> = tween(scaledDuration(CapsuleSelectionMillis), easing = NavigationEasing)
    fun <T> componentSpec(): TweenSpec<T> = tween(if (settings.panel == PanelTransitionStyle.NONE) 0 else scaledDuration(ComponentDurationMillis), easing = Easing)
    fun <T> exitSpec(): TweenSpec<T> = tween(if (settings.panel == PanelTransitionStyle.NONE) 0 else scaledDuration(ExitDurationMillis), easing = Easing)
    fun <T> replacementSpec(): TweenSpec<T> = tween(if (settings.text == crow.evilo.appearance.TextTransitionStyle.NONE) 0 else scaledDuration(ReplacementDurationMillis), easing = Easing)
    fun <T> textExitSpec(): TweenSpec<T> = tween(scaledDuration(ExitDurationMillis), easing = Easing)
    fun <T> iconSpec(): TweenSpec<T> = tween(if (settings.icon == crow.evilo.appearance.IconTransitionStyle.NONE) 0 else scaledDuration(240), easing = Easing)
    fun <T> iconExitSpec(): TweenSpec<T> = tween(scaledDuration(160), easing = Easing)
    fun <T> sheetSpec(): TweenSpec<T> = tween(if (settings.panel == PanelTransitionStyle.NONE) 0 else scaledDuration(SheetDurationMillis), easing = Easing)

    // Existing rows settle into place before newly inserted rows fade in, so bordered cards never overlap mid-move.
    fun <T> listItemFadeInSpec(): TweenSpec<T> = tween(scaledDuration(ComponentDurationMillis),
        delayMillis = scaledDuration(ListInsertSettleDelayMillis), easing = Easing)

    val Scheme: MotionScheme = object : MotionScheme {
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = spatialSpec()
        override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = componentSpec()
        override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = tween(scaledDuration(SlowDurationMillis), easing = Easing)
        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = componentSpec()
        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = exitSpec()
        override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = spatialSpec()
    }

    // Material's sheet uses DefaultSpatial for show/drag, FastEffects for hide,
    // and DefaultEffects for its scrim. Override those together, only around sheets.
    val SheetScheme: MotionScheme = object : MotionScheme by Scheme {
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = sheetSpec()
        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = sheetSpec()
        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = sheetSpec()
    }
}

internal val LocalEviloPageActive = compositionLocalOf { true }
internal val LocalEviloAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Page order must survive a destination becoming the outgoing page on the next Back. */
internal fun eviloPageZIndex(depth: Int): Float = depth.toFloat()

/** The caller supplies the hold transition from AnimatedContent's public scope API. */
internal fun eviloOrdinaryPageTransform(change: Int, targetDepth: Int, layoutDirection: Int,
    holdExit: ExitTransition = ExitTransition.None,
    style: PageTransitionStyle = PageTransitionStyle.SLIDE_FADE): ContentTransform {
    val direction = change.coerceIn(-1, 1) * layoutDirection
    val zIndex = eviloPageZIndex(targetDepth)
    // Push raises the incoming page above the outgoing stack; Back keeps the
    // outgoing page above so its slide-away is visible over the destination.
    val targetZIndex = if (change > 0) zIndex else zIndex - 1f
    if (style == PageTransitionStyle.NONE) {
        return ContentTransform(EnterTransition.None, ExitTransition.None,
            targetContentZIndex = targetZIndex, sizeTransform = null)
    }
    if (style == PageTransitionStyle.FADE) {
        return ContentTransform(fadeIn(EviloMotion.pageFadeSpec()), fadeOut(EviloMotion.pageFadeSpec()) + holdExit,
            targetContentZIndex = targetZIndex, sizeTransform = null)
    }
    if (style == PageTransitionStyle.RISE) {
        val enter = fadeIn(EviloMotion.pageFadeSpec()) + slideInVertically(EviloMotion.pageSlideSpec()) { direction * it / 8 }
        val exit = fadeOut(EviloMotion.pageFadeSpec()) + slideOutVertically(EviloMotion.pageSlideSpec()) { -direction * it / 8 }
        return ContentTransform(enter, exit + holdExit, targetContentZIndex = targetZIndex, sizeTransform = null)
    }
    if (style == PageTransitionStyle.ZOOM) {
        val enter = fadeIn(EviloMotion.pageFadeSpec()) + scaleIn(EviloMotion.pageSlideSpec(), initialScale = 0.96f)
        val exit = fadeOut(EviloMotion.pageFadeSpec()) + scaleOut(EviloMotion.pageSlideSpec(), targetScale = 0.96f)
        return ContentTransform(enter, exit + holdExit, targetContentZIndex = targetZIndex, sizeTransform = null)
    }
    if (style == PageTransitionStyle.SLIDE) {
        val enter = if (direction == 0) EnterTransition.None else
            slideInHorizontally(EviloMotion.pageSlideSpec()) { direction * it }
        val exit = if (direction == 0) ExitTransition.None else
            slideOutHorizontally(EviloMotion.pageSlideSpec()) { -direction * it }
        return ContentTransform(enter, exit + holdExit, targetContentZIndex = targetZIndex, sizeTransform = null)
    }
    // The new page travels a full width with a slight overshoot and settles from 1.15;
    // the page underneath fades early and recedes to 0.95.
    val enter = fadeIn(EviloMotion.pageFadeSpec()) +
        (if (direction == 0) EnterTransition.None else
            slideInHorizontally(EviloMotion.pageSlideSpec()) { direction * it }) +
        scaleIn(EviloMotion.pageScaleSpec(), initialScale = 1.15f)
    val exit = fadeOut(EviloMotion.pageFadeSpec()) +
        (if (direction == 0) ExitTransition.None else
            slideOutHorizontally(EviloMotion.pageSlideSpec()) { -direction * it }) +
        scaleOut(EviloMotion.pageScaleSpec(), targetScale = 0.95f)
    return ContentTransform(enter, exit + holdExit,
        targetContentZIndex = targetZIndex, sizeTransform = null)
}

/** In-screen swaps (bottom destinations, filters, load states) keep their local slide. */
internal fun eviloContentSwapTransform(change: Int, distance: Int, layoutDirection: Int,
    holdExit: ExitTransition = ExitTransition.None): ContentTransform {
    // The displaced content travels farther than the content underneath it, on both push and Back.
    // Fade the text before the spatial animation settles; the AppBar is not part of this scene.
    val direction = change.coerceIn(-1, 1) * layoutDirection
    val enterDistance = if (change < 0) distance / 2 else distance
    val exitDistance = if (change < 0) distance else distance / 2
    val enter = fadeIn(tween(EviloMotion.scaledDuration(200), delayMillis = EviloMotion.scaledDuration(32),
        easing = EviloMotion.Easing)) +
        if (direction == 0) EnterTransition.None else slideInHorizontally(EviloMotion.navigationSpec()) { direction * enterDistance }
    val exit = fadeOut(tween(EviloMotion.scaledDuration(150), delayMillis = EviloMotion.scaledDuration(48),
        easing = EviloMotion.Easing)) +
        if (direction == 0) ExitTransition.None else slideOutHorizontally(EviloMotion.navigationSpec()) { -direction * exitDistance }
    return ContentTransform(enter, exit + holdExit,
        targetContentZIndex = eviloPageZIndex(0), sizeTransform = null)
}

@Composable
internal fun <T> EviloPageTransition(
    targetState: T,
    contentKey: (T) -> Any?,
    depth: (T) -> Int,
    modifier: Modifier = Modifier,
    label: String = "page",
    backState: EviloBackTransitionState<T>? = null,
    content: @Composable (T) -> Unit,
) {
    val parentActive = LocalEviloPageActive.current
    val layoutDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val pageTransitionStyle = LocalEviloPageTransitionStyle.current
    val payloads = remember { EviloTransitionPayloadCache(targetState, contentKey) }
    val target = backState?.target(targetState) ?: payloads.target(targetState)
    // A recreated transition slot must not reuse a SeekableTransitionState that is
    // still bound to the previous Transition instance.
    val transitionState: SeekableTransitionState<EviloTransitionPayload<T>> = remember(backState) {
        backState?.claimTransition(target) ?: SeekableTransitionState(target)
    }
    val latestTargetState = rememberUpdatedState(targetState)
    val transition = rememberTransition(transitionState, label)
    // Observe both ends in composition. Seekable transitions can be moving even
    // when the frame-driven Transition.isRunning flag is false.
    val moving = transitionState.currentState !== transitionState.targetState || transition.isRunning
    val ordinary = moving && backState?.previewing != true
    SideEffect { backState?.mounted(ordinary) }
    DisposableEffect(backState, transitionState) { onDispose { backState?.unmounted(transitionState) } }
    LaunchedEffect(target) {
        // Published routes finish from the held fraction when Back already previewed this target.
        val ordinaryTarget = backState?.target(latestTargetState.value) ?: payloads.target(latestTargetState.value)
        backState?.discardUnrelatedPreview(ordinaryTarget)
        if (transitionState.currentState !== ordinaryTarget || transitionState.targetState !== ordinaryTarget)
            transitionState.animateTo(ordinaryTarget)
    }
    transition.AnimatedContent(
        modifier = modifier.fillMaxSize().clipToBounds(),
        contentKey = { it.key },
        transitionSpec = {
            val targetDepth = depth(this.targetState.value)
            val change = targetDepth.compareTo(depth(initialState.value)).takeIf { it != 0 } ?: 1
            val zIndex = eviloPageZIndex(targetDepth)
            val transform = when {
                initialState.key == this.targetState.key -> ContentTransform(EnterTransition.None, ExitTransition.None,
                    targetContentZIndex = zIndex, sizeTransform = null)
                else -> eviloOrdinaryPageTransform(change, targetDepth, layoutDirection,
                    holdExit = ExitTransition.KeepUntilTransitionsFinished, style = pageTransitionStyle)
            }
            transform.using(null)
        },
    ) { payload ->
        val displayed = payload.value
        val active = parentActive && contentKey(displayed) == contentKey(targetState)
        CompositionLocalProvider(LocalEviloPageActive provides active, LocalEviloAnimatedVisibilityScope provides this) {
            // Only the body participates. Only the published scene can accept input;
            // the shared layout still owns cover matching.
            Box(Modifier.fillMaxSize().eviloCanvas().eviloTransitionInput(active),
                contentAlignment = Alignment.TopCenter) { content(displayed) }
        }
    }
}

@Composable
internal fun <T> EviloContentTransition(
    targetState: T,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any? = { it },
    label: String = "content",
    direction: (T, T) -> Int = { _, _ -> 0 },
    content: @Composable (T) -> Unit,
) {
    val parentActive = LocalEviloPageActive.current
    val panelStyle = LocalEviloMotionSettings.current.panel
    val distance = with(LocalDensity.current) { EviloMotion.NavigationSlideDistance.roundToPx() }
    val layoutDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val payloads = remember { EviloTransitionPayloadCache(targetState, contentKey) }
    AnimatedContent(
        targetState = payloads.target(targetState),
        modifier = modifier.clipToBounds(),
        contentKey = { it.key },
        label = label,
        transitionSpec = {
            val change = direction(initialState.value, this.targetState.value).coerceIn(-1, 1)
            val transform = when {
                initialState.key == this.targetState.key -> EnterTransition.None togetherWith ExitTransition.None
                panelStyle != PanelTransitionStyle.SLIDE_FADE -> eviloPanelTransform(panelStyle)
                change == 0 -> fadeIn(EviloMotion.componentSpec()) togetherWith
                    (fadeOut(EviloMotion.componentSpec()) + ExitTransition.KeepUntilTransitionsFinished)
                else -> eviloContentSwapTransform(change, distance, layoutDirection,
                    holdExit = ExitTransition.KeepUntilTransitionsFinished)
            }
            transform.using(null)
        },
    ) { payload ->
        val displayed = payload.value
        val active = parentActive && contentKey(displayed) == contentKey(targetState)
        CompositionLocalProvider(LocalEviloPageActive provides active) {
            // Fade the surface with its content instead of drawing two sets of text together.
            Box(Modifier.background(MaterialTheme.colorScheme.background).eviloTransitionInput(active)) { content(displayed) }
        }
    }
}

@Composable
internal fun EviloBarTransition(
    visible: Boolean,
    modifier: Modifier = Modifier,
    alignment: Alignment.Vertical = Alignment.Top,
    content: @Composable () -> Unit,
) {
    val style = LocalEviloMotionSettings.current.panel
    if (style == PanelTransitionStyle.NONE) {
        if (visible) Box(modifier) { content() }
        return
    }
    // Keep bar animations outside callers' RowScope/ColumnScope receivers.
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.eviloTransitionInput(visible),
        enter = fadeIn(EviloMotion.componentSpec()) + when (style) {
            PanelTransitionStyle.SLIDE_FADE -> expandVertically(EviloMotion.spatialSpec(), expandFrom = alignment)
            PanelTransitionStyle.ZOOM -> scaleIn(EviloMotion.componentSpec(), initialScale = 0.96f)
            else -> EnterTransition.None
        },
        exit = fadeOut(EviloMotion.exitSpec()) + when (style) {
            PanelTransitionStyle.SLIDE_FADE -> shrinkVertically(EviloMotion.spatialSpec(), shrinkTowards = alignment)
            PanelTransitionStyle.ZOOM -> scaleOut(EviloMotion.exitSpec(), targetScale = 0.96f)
            else -> ExitTransition.None
        },
    ) {
        content()
    }
}

@Composable
internal fun EviloProgressIndicator(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

internal fun Modifier.eviloTransitionInput(active: Boolean): Modifier = if (active) this else {
    // Outgoing pages remain drawn, but cannot receive another navigation action.
    clearAndSetSemantics {}.focusProperties { canFocus = false }.onPreviewKeyEvent { true }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
