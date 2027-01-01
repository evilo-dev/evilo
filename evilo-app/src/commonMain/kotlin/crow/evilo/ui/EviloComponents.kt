package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import crow.evilo.app.resources.text_tooltip_show_full
import crow.evilo.app.resources.media_catalog_copied
import crow.evilo.app.resources.media_catalog_copy_in
import crow.evilo.app.resources.media_catalog_copying
import crow.evilo.app.resources.media_catalog_copy_failed
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import crow.evilo.search.SearchHistoryScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.home_clear_search
import crow.evilo.app.resources.plan_visual_search_close
import crow.evilo.app.resources.plan_visual_search_submit
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EviloSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSearch: ((String) -> Unit)? = null,
    historyScope: SearchHistoryScope? = null,
    showHistory: Boolean = true,
    textFieldModifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    searchIconActionable: Boolean = false,
    searchContentDescription: String? = null,
    closeContentDescription: String? = null,
    focusRequester: FocusRequester? = null,
    transparentContainer: Boolean = false,
    clearFocusOnClose: Boolean = false,
    filled: Boolean = false,
) {
    val existingTransfer = LocalEviloSearchTransfer.current
    if (existingTransfer == null) {
        EviloSearchTransferHost(modifier, enabled) {
            EviloSearchField(value, onValueChange, hint, enabled = enabled, onSearch = onSearch,
                historyScope = historyScope, showHistory = showHistory, textFieldModifier = textFieldModifier,
                onClose = onClose, searchIconActionable = searchIconActionable,
                searchContentDescription = searchContentDescription, closeContentDescription = closeContentDescription,
                focusRequester = focusRequester, transparentContainer = transparentContainer,
                clearFocusOnClose = clearFocusOnClose, filled = filled)
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val inputEnabled = enabled && LocalEviloPageActive.current
    val latestInputEnabled by rememberUpdatedState(inputEnabled)
    val histories = LocalEviloSearchHistory.current
    val editor = remember(historyScope) { EviloSearchEditor(value) }
    if (editor.synchronize(value)) existingTransfer.cancel()
    val interactions = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    var skipBlurHistory by remember { mutableStateOf(false) }
    val latestValue by rememberUpdatedState(value)
    val latestSearch by rememberUpdatedState(onSearch)
    val latestClose by rememberUpdatedState(onClose)
    // The IME, search icon and completed history transfer share one history write and dismissal.
    fun submitTerm(term: String) {
        if (historyScope != null) histories?.record(historyScope, term)
        latestSearch?.invoke(term)
        skipBlurHistory = focused
        focus.clearFocus()
        keyboard?.hide()
    }
    val submit: () -> Unit = {
        if (latestInputEnabled) {
            existingTransfer.cancel()
            submitTerm(editor.value.text)
        }
    }
    val close: () -> Unit = {
        if (latestInputEnabled) {
            existingTransfer.cancel()
            val override = latestClose
            if (override != null) {
                skipBlurHistory = focused
                focus.clearFocus()
                keyboard?.hide()
                override()
            } else {
                if (clearFocusOnClose) {
                    skipBlurHistory = focused
                    focus.clearFocus()
                    keyboard?.hide()
                }
                onValueChange("")
            }
        }
    }
    val textStyle = MaterialTheme.typography.bodyMedium
    val fieldShape = MaterialTheme.shapes.small
    val controlSurface = if (LocalEviloDarkTheme.current) colors.surfaceContainerLow else colors.surface
    val container = when {
        transparentContainer -> Color.Transparent
        filled && inputEnabled -> eviloControlFill()
        inputEnabled -> controlSurface
        else -> colors.surfaceContainerLow
    }
    val outline = when {
        !inputEnabled -> colors.outlineVariant.copy(alpha = 0.55f)
        focused -> colors.primary
        else -> colors.outlineVariant
    }
    val animatedOutline by animateColorAsState(outline, EviloMotion.componentSpec(), label = "search-outline")
    val animatedContainer by animateColorAsState(container, EviloMotion.componentSpec(), label = "search-container")
    SideEffect {
        existingTransfer.fieldStyle = textStyle
        existingTransfer.fieldColor = colors.onSurface
        existingTransfer.acceptTerm = { term -> if (latestInputEnabled) editor.pickHistory(term) }
    }
    // Apply after the pointer focus event, which may otherwise replace our selection with its hit position.
    LaunchedEffect(focused, inputEnabled) { if (focused && inputEnabled) editor.enterFocus() }
    LaunchedEffect(inputEnabled) { if (!inputEnabled) existingTransfer.cancel() }
    DisposableEffect(existingTransfer, editor) { onDispose { existingTransfer.cancel() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Surface(Modifier.fillMaxWidth(), shape = fieldShape,
            color = animatedContainer,
            border = if (filled && !focused) null else BorderStroke(EviloLayout.BorderWidth, animatedOutline),
            shadowElevation = EviloElevation.Flat) {
            CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(
                handleColor = colors.primary, backgroundColor = colors.primary.copy(alpha = 0.2f))) {
                BasicTextField(
                    value = editor.value,
                    onValueChange = { next ->
                        if (latestInputEnabled) {
                            if (next.text != editor.value.text) existingTransfer.cancel()
                            if (editor.edit(next)) onValueChange(next.text)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                        .then(textFieldModifier)
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged { state ->
                            if (focused && !state.isFocused) {
                                // Persist the query accepted while focused even when navigation deactivates this page.
                                if (!skipBlurHistory && historyScope != null && onSearch == null) {
                                    histories?.record(historyScope, latestValue)
                                }
                                skipBlurHistory = false
                            }
                            if (state.isFocused && !focused && latestInputEnabled) {
                                editor.enterFocus()
                                skipBlurHistory = false
                            }
                            focused = state.isFocused
                        },
                    enabled = inputEnabled, singleLine = true, interactionSource = interactions,
                    textStyle = textStyle.copy(color = if (inputEnabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (searchIconActionable) {
                                IconButton(onClick = submit, enabled = inputEnabled,
                                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                                    Icon(EviloIcons.Search,
                                        searchContentDescription ?: stringResource(Res.string.plan_visual_search_submit),
                                        tint = colors.onSurfaceVariant)
                                }
                            } else {
                                Box(Modifier.size(EviloLayout.MinimumTouchTarget),
                                    contentAlignment = Alignment.Center) {
                                    Icon(EviloIcons.Search, null, tint = colors.onSurfaceVariant)
                                }
                            }
                            Box(
                                Modifier.weight(1f)
                                    .onGloballyPositioned { existingTransfer.positionField(it) }
                                    .drawWithContent { if (existingTransfer.flight == null) drawContent() },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (editor.value.text.isEmpty()) {
                                    EviloAnimatedText(hint, Modifier.drawWithContent {
                                        if (existingTransfer.flight == null) drawContent()
                                    }, style = textStyle.copy(color = colors.onSurfaceVariant), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                                innerTextField()
                            }
                            AnimatedVisibility(editor.value.text.isNotEmpty() || onClose != null,
                                enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.92f),
                                exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.92f)) {
                                IconButton(onClick = close,
                                    enabled = inputEnabled && (editor.value.text.isNotEmpty() || onClose != null),
                                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                                    Icon(EviloIcons.Close, closeContentDescription ?: stringResource(
                                        if (onClose != null) Res.string.plan_visual_search_close else Res.string.home_clear_search),
                                        tint = colors.onSurfaceVariant)
                                }
                            }
                        }
                    })
            }
        }
        if (showHistory && historyScope != null && histories != null) {
            val terms = histories.entries.collectAsState().value[historyScope].orEmpty()
            val visible = value.isBlank() && terms.isNotEmpty()
            EviloBarTransition(visible = visible) {
                EviloSearchHistoryChips(terms, enabled = inputEnabled && visible,
                    onPick = { term ->
                        if (latestInputEnabled && visible) {
                            onValueChange(term)
                            submitTerm(term)
                        }
                    },
                    onRemove = { term -> if (latestInputEnabled && visible) histories.remove(historyScope, term) },
                    onClear = { if (latestInputEnabled && visible) histories.clear(historyScope) })
            }
        }
    }
}

/** Ellipsized UI text; pointer holds show full text until release, accessibility gets a timeout. */
@Composable
internal fun EviloEllipsisText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    label: String = "ellipsis-text",
    identity: Any? = Unit,
    enabled: Boolean = true,
    parentTap: (() -> Unit)? = null,
    copyOnHold: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val active = enabled && LocalEviloPageActive.current
    val latestActive by rememberUpdatedState(active)
    val latestClick by rememberUpdatedState(parentTap ?: onClick)
    var showing by remember(identity, text) { mutableStateOf(false) }
    var held by remember(identity, text) { mutableStateOf(false) }
    var copy by remember(identity, text) { mutableStateOf<EviloHeldCopy?>(null) }
    val platform = LocalEviloPlatformBackDelegate.current
    val window = LocalWindowInfo.current
    val hold = copy
    if (hold != null && active && showing && held) {
        val focused = window.isWindowFocused && platform.foreground && platform.foregroundGeneration == hold.generation
        val write = rememberEviloCopyText()
        LaunchedEffect(hold, focused) {
            if (!focused) { showing = false; return@LaunchedEffect }
            while (hold.remaining > 0) {
                kotlinx.coroutines.delay(1_000)
                // A release or moving anchor can precede the recomposition cancelling this effect.
                if (!showing || !held || !latestActive || copy !== hold || !window.isWindowFocused ||
                    !platform.foreground || platform.foregroundGeneration != hold.generation) return@LaunchedEffect
                hold.remaining--
            }
            hold.success = write(text)
        }
    }
    var bounds by remember(identity) { mutableStateOf<Rect?>(null) }
    val fullTextLabel = stringResource(Res.string.text_tooltip_show_full)
    LaunchedEffect(active) { if (!active) showing = false }
    Box(modifier.onGloballyPositioned {
        val positioned = it.boundsInWindow()
        // Scrolling/resizing the anchor dismisses the old popup rather than detaching it from its text.
        if (showing && bounds != positioned) showing = false
        bounds = positioned
    }.pointerInput(identity, text, active, onClick != null, parentTap != null, copyOnHold) {
        if (active) awaitEachGesture {
            // The caption owns the down before its card's long-click recognizer starts. Forward a
            // short tap to that same card, without registering a second semantics click target.
            val ownsTap = parentTap != null && text.isNotBlank()
            val down = awaitFirstDown(requireUnconsumed = ownsTap)
            if (ownsTap) down.consume()
            val longPress = if (text.isNotBlank()) awaitLongPressOrCancellation(down.id)
                else { waitForUpOrCancellation(); null }
            if (longPress != null && latestActive) {
                if (ownsTap && (longPress.id != down.id || currentEvent.changes.size != 1 ||
                    (longPress.position - down.position).getDistance() > viewConfiguration.touchSlop)) {
                    return@awaitEachGesture
                }
                longPress.consume()
                copy = if (copyOnHold) EviloHeldCopy(platform.foregroundGeneration) else null
                held = true
                showing = true
                try {
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val pointer = event.changes.singleOrNull { it.id == down.id }
                        if (ownsTap && (event.changes.size != 1 || pointer == null || pointer.isConsumed ||
                            (pointer.position - down.position).getDistance() > viewConfiguration.touchSlop)) {
                            showing = false
                            break
                        }
                        event.changes.forEach { it.consume() }
                    } while (pointer?.pressed == true)
                } finally {
                    showing = false
                    held = false
                }
            } else if (latestClick != null && latestActive) {
                val up = currentEvent.changes.firstOrNull { it.id == down.id && !it.pressed && !it.isConsumed }
                if (up != null && (!ownsTap || (up.position - down.position).getDistance() <= viewConfiguration.touchSlop)) {
                    up.consume()
                    latestClick?.invoke()
                }
            }
        }
    }.semantics(mergeDescendants = true) {
        if (active && onClick != null) this.onClick { latestClick?.invoke(); true }
        if (active && text.isNotBlank()) customActions = listOf(CustomAccessibilityAction(fullTextLabel) {
            if (latestActive) { copy = null; held = false; showing = true }
            latestActive
        })
    }, propagateMinConstraints = true) {
        EviloAnimatedText(text, color = color, style = style, textAlign = textAlign,
            maxLines = maxLines, minLines = minLines, overflow = TextOverflow.Ellipsis,
            onTextLayout = onTextLayout, label = label, identity = identity)
        EviloFullTextTooltip(text, onDismiss = { showing = false }, anchorBounds = bounds,
            visible = showing && active, timeoutMillis = if (held) null else 10_000L,
            held = held, heldCopy = hold)
    }
}

/**
 * Held full-text popups cannot steal the source pointer; accessible/one-way popups accept focus.
 * Keep this composable mounted and update [visible] to retain its exit animation. Hold owners
 * pass [held] and a null timeout, then dismiss on release. No Close button or modal scrim.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun EviloFullTextTooltip(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    anchorBounds: Rect? = null,
    visible: Boolean = true,
    timeoutMillis: Long? = 10_000L,
    held: Boolean = false,
    heldCopy: EviloHeldCopy? = null,
    copyLabel: String? = null,
    onCopy: (suspend () -> Unit)? = null,
) {
    val active = LocalEviloPageActive.current
    val showCopy = !held && copyLabel != null && onCopy != null
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestCopy by rememberUpdatedState(onCopy)
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val gap = with(density) { EviloSpacing.Small.roundToPx() }
    val maxWidth = with(density) {
        if (windowSize.width > 0) (windowSize.width.toDp() - EviloSpacing.Small * 2).coerceAtLeast(1.dp)
        else EviloLayout.ToastMaxWidth
    }
    val maxHeight = with(density) {
        if (windowSize.height > 0) (windowSize.height.toDp() - EviloSpacing.Small * 2).coerceAtLeast(1.dp)
        else EviloLayout.PermissionContentMaxHeight
    }
    val position = remember(anchorBounds, gap) { EviloTextTooltipPosition(anchorBounds, gap) }
    val visibility = remember(text) { androidx.compose.animation.core.MutableTransitionState(false) }
    visibility.targetState = visible && active
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(visible, active, text, timeoutMillis, accessibility, showCopy) {
        if (visible && active && timeoutMillis != null) {
            val requested = timeoutMillis.coerceIn(1_000L, 30_000L)
            // Do not cap the accessibility service's recommended reading time.
            val recommended = accessibility?.calculateRecommendedTimeoutMillis(requested,
                containsIcons = false, containsText = true, containsControls = showCopy) ?: requested
            kotlinx.coroutines.delay(recommended)
            latestDismiss()
        }
    }
    if (!LocalInspectionMode.current) BackHandler(enabled = visible && active) { latestDismiss() }
    LaunchedEffect(active) { if (!active && visible) latestDismiss() }
    var previousWindow by remember { mutableStateOf(windowSize) }
    LaunchedEffect(windowSize) {
        if (windowSize != previousWindow) { previousWindow = windowSize; latestDismiss() }
    }
    if (!visibility.currentState && !visibility.targetState && visibility.isIdle) return
    Popup(popupPositionProvider = position, onDismissRequest = { latestDismiss() },
        // Accessibility-opened popups can receive keyboard focus; a held pointer must keep its source owner.
        properties = PopupProperties(focusable = visible && !held, dismissOnBackPress = visible && !held, dismissOnClickOutside = true)) {
        AnimatedVisibility(visibility,
            enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.96f),
            exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.96f)) {
            EviloGlassSurface(modifier.widthIn(max = minOf(EviloLayout.ToastMaxWidth, maxWidth))
                .heightIn(max = minOf(EviloLayout.PermissionContentMaxHeight, maxHeight))
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape) {
                        if (event.type == KeyEventType.KeyUp) latestDismiss()
                        true
                    } else false
                }
                .semantics {
                    dismiss { latestDismiss(); true }
                    liveRegion = LiveRegionMode.Polite
                }, softContent = true) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(EviloSpacing.Large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    if (title != null) Text(title, Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                    if (heldCopy != null) {
                        val feedback = when {
                            heldCopy.remaining > 0 -> stringResource(Res.string.media_catalog_copy_in, heldCopy.remaining)
                            heldCopy.success == true -> stringResource(Res.string.media_catalog_copied)
                            heldCopy.success == false -> stringResource(Res.string.media_catalog_copy_failed)
                            else -> stringResource(Res.string.media_catalog_copying)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            val colors = MaterialTheme.colorScheme
                            val error = heldCopy.success == false
                            Surface(shape = MaterialTheme.shapes.small,
                                color = if (error) colors.errorContainer else colors.primaryContainer,
                                contentColor = if (error) colors.onErrorContainer else colors.onPrimaryContainer) {
                                Text(feedback, Modifier.widthIn(max = minOf(EviloLayout.ToastMaxWidth, maxWidth) * .4f)
                                    .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                            }
                        }
                    } else if (held) Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center)
                    else SelectionContainer {
                        Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center)
                    }
                    if (showCopy) {
                        val scope = rememberCoroutineScope()
                        var copying by remember(text) { mutableStateOf(false) }
                        TextButton(
                            enabled = !copying,
                            onClick = {
                                if (!copying) scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    copying = true
                                    try { latestCopy?.invoke(); latestDismiss() } finally { copying = false }
                                }
                            },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Text(copyLabel)
                        }
                    }
                }
            }
        }
    }
}

private class EviloTextTooltipPosition(private val requestedAnchor: Rect?, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val anchor = requestedAnchor ?: Rect(anchorBounds.left.toFloat(), anchorBounds.top.toFloat(),
            anchorBounds.right.toFloat(), anchorBounds.bottom.toFloat())
        val maxX = (windowSize.width - popupContentSize.width - gap).coerceAtLeast(gap)
        val maxY = (windowSize.height - popupContentSize.height - gap).coerceAtLeast(gap)
        val x = (anchor.center.x - popupContentSize.width / 2f).roundToInt().coerceIn(gap, maxX)
        val above = anchor.top.roundToInt() - popupContentSize.height - gap
        val below = anchor.bottom.roundToInt() + gap
        val y = when {
            above >= gap -> above
            below <= maxY -> below
            else -> (anchor.center.y - popupContentSize.height / 2f).roundToInt()
        }.coerceIn(gap, maxY)
        return IntOffset(x, y)
    }
}

@Composable
internal fun EviloSectionHeading(title: String, description: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        EviloAnimatedText(title, style = MaterialTheme.typography.titleMedium)
        description?.let {
            EviloAnimatedText(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Pair the count's ink with its container, including dynamic and dark schemes. */
@Composable
internal fun EviloCountBadge(text: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = CircleShape, color = if (emphasized) colors.primary else colors.primaryContainer,
        contentColor = if (emphasized) colors.onPrimary else colors.onPrimaryContainer) {
        Box(Modifier.heightIn(min = 24.dp).padding(horizontal = EviloSpacing.Small, vertical = 2.dp),
            contentAlignment = Alignment.Center) {
            EviloAnimatedText(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
        }
    }
}

/** A title and count travel as one unit when an adjacent action group wraps. */
@Composable
internal fun EviloSectionLabel(title: String, count: String?, maxLines: Int = Int.MAX_VALUE) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        EviloAnimatedText(title, Modifier.weight(1f, fill = false).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        if (count != null) EviloCountBadge(count)
    }
}

/** Section head with a title, optional count pill, subtitle, and a trailing action. */
@Composable
internal fun EviloSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    count: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleMaxLines: Int = Int.MAX_VALUE,
    subtitleMaxLines: Int = Int.MAX_VALUE,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            EviloSectionLabel(title, count, titleMaxLines)
            subtitle?.let {
                EviloAnimatedText(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = subtitleMaxLines, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun EviloEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    action: @Composable () -> Unit = {},
) {
    val outerPadding = if (compact) EviloSpacing.Medium else EviloSpacing.ExtraLarge
    val contentGap = if (compact) EviloSpacing.Medium else EviloSpacing.Large
    val iconShape = if (compact) MaterialTheme.shapes.medium else MaterialTheme.shapes.extraLarge
    val iconPadding = if (compact) EviloSpacing.Small else EviloSpacing.Large
    val titleStyle = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge
    val descriptionStyle = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    Box(modifier.fillMaxWidth().padding(outerPadding), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = EviloLayout.PageStateMaxWidth).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(contentGap)) {
            Surface(shape = iconShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, null, Modifier.padding(iconPadding).size(EviloLayout.IconSize),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloAnimatedText(title, style = titleStyle, textAlign = TextAlign.Center)
                EviloAnimatedText(description, style = descriptionStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            action()
        }
    }
}

@Composable
internal fun EviloSettingContent(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    descriptionMaxLines: Int = Int.MAX_VALUE,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(EviloSpacing.Large),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalAlignment = Alignment.CenterVertically) {
        EviloAnimatedIcon(icon, null, Modifier.size(EviloLayout.IconSize), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            EviloAnimatedText(title, style = MaterialTheme.typography.titleSmall)
            EviloEllipsisText(description.trimEnd().trimEnd('.', '。'),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = descriptionMaxLines)
        }
        trailingContent?.invoke()
    }
}

/** Labels are descriptive only; the Material Switch owns the sole toggle/ripple target. */
@Composable
internal fun EviloSettingSwitch(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, description: String? = null) {
    // Outgoing pages block input at their root; do not repaint the switch as disabled.
    val inputEnabled = enabled
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            EviloAnimatedText(title, style = MaterialTheme.typography.titleSmall)
            description?.let {
                EviloEllipsisText(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        androidx.compose.material3.Switch(checked, onCheckedChange = onChange, enabled = inputEnabled,
            modifier = Modifier.sizeIn(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget).semantics {
                contentDescription = title
            })
    }
}

@Composable
internal fun EviloSettingsGroup(title: String, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit) {
    EviloGlassSurface(modifier, shape = MaterialTheme.shapes.large, containerColor = color) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = EviloSpacing.Large, end = EviloSpacing.Large, top = EviloSpacing.Large),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                if (icon != null) Icon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = MaterialTheme.colorScheme.primary)
                EviloAnimatedText(title, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            content()
        }
    }
}
