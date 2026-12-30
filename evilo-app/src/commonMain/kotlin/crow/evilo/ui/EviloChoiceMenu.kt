package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import crow.evilo.appearance.PanelTransitionStyle

internal data class EviloMenuEntry(val label: String, val selected: Boolean? = null,
    val enabled: Boolean = true, val preview: (@Composable () -> Unit)? = null, val onClick: () -> Unit)

internal fun <T> choiceEntries(current: T, choices: List<Pair<T, String>>, onSelect: (T) -> Unit,
    preview: (@Composable (T) -> Unit)? = null) = choices.map { (value, label) ->
    val swatch: (@Composable () -> Unit)? = if (preview == null) null else ({ preview(value) })
    EviloMenuEntry(label, selected = value == current, preview = swatch) {
        if (value != current) onSelect(value)
    }
}

@Composable
internal fun <T> EviloChoiceMenu(title: String, current: T, choices: List<Pair<T, String>>, enabled: Boolean,
    showTitle: Boolean = false, preview: (@Composable (T) -> Unit)? = null, onSelect: (T) -> Unit) {
    val label = choices.first { it.first == current }.second
    val active = enabled && LocalEviloPageActive.current
    var expanded by remember(active) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        Surface(onClick = { expanded = true }, enabled = active, shape = MaterialTheme.shapes.small,
            color = colors.surfaceContainerLow,
            border = BorderStroke(EviloLayout.BorderWidth, if (expanded) colors.primary else colors.outlineVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
                contentDescription = title
                stateDescription = label
                role = Role.Button
            }) {
            Row(Modifier.padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                verticalAlignment = Alignment.CenterVertically) {
                if (showTitle) Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (preview != null) Box(Modifier.padding(end = EviloSpacing.Medium)) { preview(current) }
                EviloAnimatedText(label, Modifier.weight(1f).padding(end = EviloSpacing.Small),
                    textAlign = if (showTitle) TextAlign.End else TextAlign.Start, style = MaterialTheme.typography.bodyMedium)
                EviloAnimatedIcon(if (expanded) EviloIcons.Up else EviloIcons.Down, null,
                    modifier = Modifier.size(EviloLayout.InlineIconSize), tint = colors.onSurfaceVariant)
            }
        }
        EviloMenuPopup(expanded, choiceEntries(current, choices, onSelect, preview), onDismiss = { expanded = false })
    }
}

internal class EviloMenuPosition(private val margin: Int, private val alignEnd: Boolean) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val alignRight = alignEnd == (layoutDirection == LayoutDirection.Ltr)
        val left = if (alignRight) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + margin
        val above = anchorBounds.top - margin - popupContentSize.height
        val top = if (below + popupContentSize.height <= windowSize.height - margin ||
            (above < margin && windowSize.height - anchorBounds.bottom >= anchorBounds.top)) below else above
        val rightLimit = (windowSize.width - margin - popupContentSize.width).coerceAtLeast(margin)
        val bottomLimit = (windowSize.height - margin - popupContentSize.height).coerceAtLeast(margin)
        return IntOffset(left.coerceIn(margin, rightLimit), top.coerceIn(margin, bottomLimit))
    }
}

/** Only the window and positioning are platform primitives. The content and motion are app-owned. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EviloMenuPopup(expanded: Boolean, entries: List<EviloMenuEntry>, alignEnd: Boolean = false, onDismiss: () -> Unit) {
    val visible = expanded && LocalEviloPageActive.current && entries.isNotEmpty()
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = visible
    if (!visible && !visibility.currentState && visibility.isIdle) return
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val gap = with(density) { EviloSpacing.Small.roundToPx() }
    val width = with(density) { if (window.width > 0) (window.width - 2 * gap).coerceAtLeast(1).toDp() else 248.dp }
    // Even a trigger in the middle of the window leaves this much room on one side.
    val height = with(density) {
        if (window.height > 0) maxOf(120.dp, (window.height.toDp() - EviloLayout.MinimumTouchTarget) / 2 - EviloSpacing.Large)
            .coerceAtMost((window.height - 2 * gap).coerceAtLeast(1).toDp()) else 360.dp
    }
    val provider = remember(gap, alignEnd) { EviloMenuPosition(gap, alignEnd) }
    val style = LocalEviloMotionSettings.current.panel
    val transform = eviloPanelTransform(style)
    val travel = style == PanelTransitionStyle.SLIDE_FADE
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = visible, dismissOnBackPress = visible, dismissOnClickOutside = visible)) {
        AnimatedVisibility(visibility, modifier = Modifier.eviloTransitionInput(visible),
            enter = if (travel) fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = .97f) +
                slideInVertically(EviloMotion.componentSpec()) { -gap } else transform.targetContentEnter,
            exit = if (travel) fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = .97f) +
                slideOutVertically(EviloMotion.exitSpec()) { -gap } else transform.initialContentExit) {
            val scroll = rememberScrollState()
            val requesters = remember(entries.size) { List(entries.size) { FocusRequester() } }
            val initial = entries.indexOfFirst { it.selected == true && it.enabled }.takeIf { it >= 0 }
                ?: entries.indexOfFirst { it.enabled }
            var focused by remember(entries.size) { mutableIntStateOf(-1) }
            val heights = remember(entries.size) { IntArray(entries.size) }
            LaunchedEffect(visible, initial, requesters) {
                if (visible && initial >= 0) requesters[initial].requestFocus()
            }
            // Focus alone does not scroll a popup opened in touch mode. Use the actual,
            // possibly wrapped row heights, and don't fight a user's manual scrolling.
            val focusIndex = focused.takeIf { it in entries.indices } ?: initial
            LaunchedEffect(visible, focusIndex, scroll.viewportSize, scroll.maxValue) {
                if (!visible || focusIndex < 0 || scroll.viewportSize <= 0) return@LaunchedEffect
                val top = (0 until focusIndex).sumOf { heights[it] }
                val bottom = top + heights[focusIndex] + gap
                when {
                    top < scroll.value -> scroll.scrollTo(top)
                    bottom > scroll.value + scroll.viewportSize -> scroll.scrollTo((bottom - scroll.viewportSize).coerceAtMost(top))
                }
            }
            EviloGlassSurface(eviloPanelLayer(style).width(minOf(248.dp, width)).heightIn(max = minOf(360.dp, height))
                .onPreviewKeyEvent { event ->
                    if (!visible) return@onPreviewKeyEvent true
                    when (event.key) {
                        Key.Escape -> {
                            if (event.type == KeyEventType.KeyUp) onDismiss()
                            true
                        }
                        Key.DirectionDown, Key.DirectionUp -> {
                            if (event.type == KeyEventType.KeyDown && entries.isNotEmpty()) {
                                val step = if (event.key == Key.DirectionDown) 1 else -1
                                val next = (1..entries.size).map { (focused + it * step + entries.size * 2) % entries.size }
                                    .firstOrNull { entries[it].enabled }
                                if (next != null) requesters[next].requestFocus()
                            }
                            true
                        }
                        else -> false
                    }
                }.semantics { dismiss { onDismiss(); true } },
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .97f), raised = true) {
                Column(Modifier.fillMaxWidth().eviloVerticalEdgeFade(scroll.canScrollBackward, scroll.canScrollForward, 12.dp)
                    .verticalScroll(scroll).padding(EviloSpacing.ExtraSmall)
                    .then(if (entries.any { it.selected != null }) Modifier.selectableGroup() else Modifier)) {
                    entries.forEachIndexed { index, entry ->
                        val activate = {
                            if (visible && entry.enabled) {
                                onDismiss()
                                entry.onClick()
                            }
                        }
                        val input = if (entry.selected == null) Modifier.clickable(enabled = entry.enabled,
                            role = Role.Button, onClick = activate) else Modifier.selectable(entry.selected,
                            enabled = entry.enabled, role = Role.RadioButton, onClick = activate)
                        val colors = MaterialTheme.colorScheme
                        val shape = MaterialTheme.shapes.small
                        val ink = when {
                            !entry.enabled -> colors.onSurface.copy(alpha = .45f)
                            entry.selected == true -> colors.onPrimaryContainer
                            else -> colors.onSurface
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                            .onSizeChanged { heights[index] = it.height }.clip(shape)
                            .background(if (entry.selected == true) colors.primaryContainer else Color.Transparent)
                            .then(if (focused == index) Modifier.border(1.dp, colors.primary, shape) else Modifier)
                            .focusRequester(requesters[index]).onFocusChanged {
                                if (it.isFocused) focused = index else if (focused == index) focused = -1
                            }.then(input).padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (entry.preview != null) Box(Modifier.padding(end = EviloSpacing.Medium)) { entry.preview.invoke() }
                            Text(entry.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = ink)
                            if (entry.selected == true) Icon(EviloIcons.Check, null,
                                Modifier.padding(start = EviloSpacing.Small).size(EviloLayout.InlineIconSize), tint = ink)
                        }
                    }
                }
            }
        }
    }
}
