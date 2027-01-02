package crow.evilo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt
import crow.evilo.app.resources.*
import crow.evilo.ui.eviloStringResource as stringResource

/** Keep removed labels mounted at their previous positions until their exit completes. */
internal fun historyWithExitingTerms(history: List<String>, previous: List<String>): List<String> {
    val live = history.distinct()
    val result = live.toMutableList()
    previous.distinct().forEachIndexed { index, term ->
        if (term !in live) result.add(index.coerceAtMost(result.size), term)
    }
    return result
}

/** Capsule accents stay colorful even when the surrounding theme is monochrome. */
internal data class HistoryCapsuleColors(val container: Color, val content: Color)

private val lightHistoryColors = listOf(
    HistoryCapsuleColors(Color(0xFFD8EDE6), Color(0xFF234D40)),
    HistoryCapsuleColors(Color(0xFFDCE9F8), Color(0xFF29496B)),
    HistoryCapsuleColors(Color(0xFFE8E0F4), Color(0xFF51416D)),
    HistoryCapsuleColors(Color(0xFFF4DFE6), Color(0xFF6A3D4D)),
    HistoryCapsuleColors(Color(0xFFF3E6CF), Color(0xFF635029)),
    HistoryCapsuleColors(Color(0xFFD8EDF0), Color(0xFF28545D)),
)
private val darkHistoryColors = listOf(
    HistoryCapsuleColors(Color(0xFF294A40), Color(0xFFC3EBDD)),
    HistoryCapsuleColors(Color(0xFF2C425D), Color(0xFFCCE1FC)),
    HistoryCapsuleColors(Color(0xFF483A60), Color(0xFFE3D4F9)),
    HistoryCapsuleColors(Color(0xFF573744), Color(0xFFF7D3E0)),
    HistoryCapsuleColors(Color(0xFF50452D), Color(0xFFF3E3BB)),
    HistoryCapsuleColors(Color(0xFF284950), Color(0xFFC7EDF3)),
)

/** A term keeps its palette slot when neighboring terms are removed or reordered. */
internal fun historyContainerRole(term: String): Int = (term.hashCode() and Int.MAX_VALUE) % lightHistoryColors.size

/** Clips painting to the 32dp pill without shrinking the 48dp pointer hit region. */
private fun Modifier.historyCapsuleClip(): Modifier = drawWithCache {
    val capsuleHeight = minOf(32.dp.toPx(), size.height)
    val top = (size.height - capsuleHeight) / 2f
    val radius = CornerRadius(capsuleHeight / 2f, capsuleHeight / 2f)
    val path = Path().apply {
        addRoundRect(RoundRect(Rect(0f, top, size.width, top + capsuleHeight), radius))
    }
    onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
}

internal fun historyCapsuleColors(term: String, dark: Boolean): HistoryCapsuleColors =
    (if (dark) darkHistoryColors else lightHistoryColors)[historyContainerRole(term)]

/** Independent pick/delete regions inside each chip retain the caller's persistent history scope. */
@Composable
fun EviloSearchHistoryChips(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    termModifier: @Composable (String) -> Modifier = { Modifier },
    enabled: Boolean = true,
) {
    val active = enabled && LocalEviloPageActive.current
    val transfer = LocalEviloSearchTransfer.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val requested = history.distinct()
    var displayed by remember { mutableStateOf(requested) }
    var overflow by remember { mutableStateOf(false) }
    val opacity = remember { Animatable(1f) }
    val expansion by animateFloatAsState(if (expanded) 1f else 0f,
        EviloMotion.spatialSpec(), label = "history-height")
    LaunchedEffect(requested) {
        if (displayed != requested) {
            transfer?.cancel()
            // History edits fade once; expanding the same terms changes only visible height.
            if (displayed.isNotEmpty()) opacity.animateTo(0f, EviloMotion.componentSpec())
            else opacity.snapTo(0f)
            displayed = requested
            if (requested.isEmpty()) expanded = false
        }
        if (opacity.value != 1f) {
            if (displayed.isNotEmpty()) opacity.animateTo(1f, EviloMotion.componentSpec())
            else opacity.snapTo(1f)
        }
    }
    if (displayed.isEmpty()) return
    val inputEnabled = active && displayed == requested && opacity.value == 1f
    val latestInputEnabled by rememberUpdatedState(inputEnabled)
    val expandLabel = stringResource(if (expanded) Res.string.search_history_collapse else Res.string.search_history_expand)
    val historyStateText = stringResource(if (expanded) Res.string.search_history_expanded else Res.string.search_history_collapsed)
    val titleStyle = MaterialTheme.typography.labelMedium
    val titleGlyph = with(LocalDensity.current) { titleStyle.fontSize.toDp() }
    Column(modifier.graphicsLayer { alpha = opacity.value }
        .then(if (inputEnabled) Modifier else Modifier.clearAndSetSemantics { }),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        // Title, capsules and the clear control share the caller's start/end edges.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(EviloIcons.History, null, Modifier.size(titleGlyph),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(Res.string.search_history_title), Modifier.weight(1f),
                style = titleStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(
                modifier = Modifier
                    .size(EviloLayout.MinimumTouchTarget)
                    .clip(CircleShape)
                    .clickable(enabled = inputEnabled, role = Role.Button,
                        onClickLabel = stringResource(Res.string.search_history_clear)) {
                        if (latestInputEnabled) { transfer?.cancel(); onClear() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                EviloGlassSurface(shape = CircleShape) {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        Icon(EviloIcons.Delete, stringResource(Res.string.search_history_clear), Modifier.size(16.dp))
                    }
                }
            }
        }
        HistoryTermsLayout(displayed, expansion, overflow, { overflow = it }) { term ->
            HistoryLabel(term, onPick, onRemove, termModifier(term), enabled = inputEnabled)
        }
        // Same control as the work description: an indicator-free chevron below the faded edge.
        if (overflow) Box(Modifier.fillMaxWidth().height(EviloLayout.MinimumTouchTarget)
            .clickable(enabled = inputEnabled, interactionSource = remember { MutableInteractionSource() },
                indication = null, onClickLabel = expandLabel, role = Role.Button) {
                if (latestInputEnabled) { transfer?.cancel(); expanded = !expanded }
            }
            .semantics { stateDescription = historyStateText }, contentAlignment = Alignment.Center) {
            Icon(EviloIcons.Down, expandLabel, Modifier.graphicsLayer { rotationZ = 180f * expansion })
        }
    }
}

/** Measure all capsules once; reveal two rows by height without replacing their text. */
@Composable
private fun HistoryTermsLayout(
    terms: List<String>,
    expansion: Float,
    overflow: Boolean,
    onOverflow: (Boolean) -> Unit,
    label: @Composable (String) -> Unit,
) {
    val fade = if (overflow) Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithCache {
        val edge = (24.dp.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val mask = Brush.verticalGradient(
            0f to Color.Black,
            (1f - edge) to Color.Black,
            1f to Color.Black.copy(alpha = expansion),
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    } else Modifier
    Layout(content = { terms.forEach { term -> key(term) { label(term) } } },
        modifier = Modifier.fillMaxWidth().clipToBounds().then(fade)) { measurables, constraints ->
        val horizontalGap = EviloSpacing.ExtraSmall.roundToPx()
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val children = measurables.map { it.measure(childConstraints) }
        val positions = mutableListOf<Pair<Int, Int>>()
        var x = 0
        var y = 0
        var rowHeight = 0
        var row = 0
        var collapsed = 0
        children.forEach { child ->
            if (x > 0 && x + child.width > constraints.maxWidth) {
                // Rows abut so each 48dp interaction band stays adjacent without overlapping.
                y += rowHeight
                x = 0
                rowHeight = 0
                row++
            }
            positions += x to y
            rowHeight = maxOf(rowHeight, child.height)
            if (row < 2) collapsed = y + rowHeight
            x += child.width + horizontalGap
        }
        val fullHeight = y + rowHeight
        onOverflow(fullHeight > collapsed)
        val visibleHeight = collapsed + ((fullHeight - collapsed) * expansion).roundToInt()
        layout(constraints.maxWidth, constraints.constrainHeight(visibleHeight)) {
            children.forEachIndexed { index, child ->
                val (left, top) = positions[index]
                // Unplaced rows are also absent from accessibility and pointer hit testing.
                if (top < visibleHeight) child.placeRelative(left, top)
            }
        }
    }
}

@Composable
private fun HistoryLabel(term: String, onPick: (String) -> Unit, onRemove: (String) -> Unit,
    termModifier: Modifier, enabled: Boolean) {
    val transfer = LocalEviloSearchTransfer.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestPick by rememberUpdatedState(onPick)
    val latestRemove by rememberUpdatedState(onRemove)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val colors = historyCapsuleColors(term, LocalEviloDarkTheme.current)
    val container = colors.container
    val content = colors.content
    val removeLabel = stringResource(Res.string.search_history_remove, term)
    val pickLabel = stringResource(Res.string.plan_visual_history_search, term)
    val remove: () -> Unit = {
        if (latestEnabled) { transfer?.cancel(); latestRemove(term) }
    }
    val style = MaterialTheme.typography.labelMedium
    val glyphSize = with(LocalDensity.current) { style.fontSize.toDp() }
    val closeTarget = glyphSize + EviloSpacing.ExtraSmall * 2
    // Input is temporarily disabled during the fade, not visually dimmed a second time.
    val ink = content
    val configuration = LocalViewConfiguration.current
    val compactConfiguration = remember(configuration) {
        object : ViewConfiguration by configuration {
            // Keep adjacent pick/delete bounds disjoint instead of automatically
            // expanding their deliberately compact widths into neighboring controls.
            override val minimumTouchTargetSize = DpSize(0.dp, EviloLayout.MinimumTouchTarget)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides compactConfiguration) {
    // The row spans 48dp for pointer input while the painted capsule and both ripples stay
    // clipped to a centered 32dp pill, so vertical taps outside the pill still land on the chip.
    Row(Modifier.width(IntrinsicSize.Max).height(EviloLayout.MinimumTouchTarget)
        .historyCapsuleClip().background(container),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = pickLabel) {
                if (latestEnabled) {
                    val complete = { if (latestEnabled) latestPick(term) }
                    if (transfer == null) complete()
                    else transfer.pick(term, coordinates, layout, content, complete)
                }
            }.semantics {
                customActions = listOf(CustomAccessibilityAction(removeLabel) { remove(); latestEnabled })
            }.padding(start = 12.dp, end = EviloSpacing.ExtraSmall, top = 8.dp, bottom = 8.dp),
            contentAlignment = Alignment.CenterEnd) {
            // Stable text has no replacement animation; the flying label is only a drawing copy.
            Text(term, modifier = termModifier.onGloballyPositioned { coordinates = it },
                onTextLayout = { layout = it }, style = style,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
        }
        Box(Modifier.width(maxOf(closeTarget + 6.dp, EviloLayout.MinimumTouchTarget)).fillMaxHeight()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = removeLabel, onClick = remove)
            .padding(horizontal = EviloSpacing.Small), contentAlignment = Alignment.Center) {
            Icon(EviloIcons.Close, removeLabel, Modifier.size(glyphSize), tint = ink)
        }
    }
    }
}
