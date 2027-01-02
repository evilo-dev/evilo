package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_chapter_group_ungrouped
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloControlFill
import crow.evilo.ui.eviloHorizontalEdgeFade
import crow.evilo.ui.eviloStringResource as stringResource

/** Keep a neighboring tab visible even when a provider supplies a long group name. */
private val ChapterGroupMaxWidth = 280.dp

/**
 * The group a list shows: the caller's choice while it still exists, otherwise the plugin's
 * first group. A single group is not a choice; null keeps that list flat.
 */
internal fun effectiveChapterGroup(groups: List<ChapterGroup>, selected: ChapterGroupId?): ChapterGroupId? =
    if (groups.size < 2) null else selected?.takeIf { id -> groups.any { it.id == id } } ?: groups.first().id

/**
 * Shared by work details and the reader picker. Choices and their labels come from the plugin
 * in its order; the host adds no "All" entry, and one group or none shows no selector.
 */
@Composable
internal fun ChapterGroupSelector(
    groups: List<ChapterGroup>,
    selectedGroup: ChapterGroupId?,
    onSelect: (ChapterGroupId) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    horizontalPadding: Dp = EviloSpacing.Large,
) {
    val effectiveGroup = effectiveChapterGroup(groups, selectedGroup) ?: return
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val ungrouped = stringResource(Res.string.reader_chapter_group_ungrouped)
    val script = crow.evilo.ui.LocalChineseScript.current
    val labels = remember(groups, ungrouped, script) { groups.map { "${script.display(it.name ?: ungrouped)} · ${it.chapterCount}" } }
    val widths = remember(labels, measurer, style, density) {
        labels.map { label ->
            val text = measurer.measure(label, style, softWrap = false).size.width
            with(density) { maxOf(EviloLayout.MinimumTouchTarget.roundToPx(), text + EviloSpacing.Medium.roundToPx() * 2) }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
        val viewport = constraints.maxWidth
        val even = widths.max() <= viewport / labels.size
        // Use integer boundaries so rounding cannot introduce a one-pixel scroll range.
        val slots = remember(viewport, widths, density) {
            val cap = with(density) { minOf(ChapterGroupMaxWidth.roundToPx(), (viewport * .9f).toInt()) }
            val minimums = widths.map { if (even) 0 else minOf(it, cap) }
            // A longer name and a short one may still fit together without equal widths.
            val spare = (viewport - minimums.sum()).coerceAtLeast(0)
            minimums.mapIndexed { index, minimum ->
                val extra = spare * (index + 1) / widths.size - spare * index / widths.size
                with(density) { (minimum + extra).toDp() }
            }
        }
        LaunchedEffect(effectiveGroup, groups, slots) {
            val index = groups.indexOfFirst { it.id == effectiveGroup }
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (even) listState.scrollToItem(0)
            else if (index >= 0 && (visible == null || visible.offset < layout.viewportStartOffset ||
                    visible.offset + visible.size > layout.viewportEndOffset)) {
                if (layout.totalItemsCount == 0 || EviloMotion.spatialSpec<Float>().durationMillis == 0) listState.scrollToItem(index)
                else listState.animateScrollToItem(index)
            }
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val start = if (listState.canScrollBackward) EviloSpacing.Medium else 0.dp
        val end = if (listState.canScrollForward) EviloSpacing.Medium else 0.dp
        LazyRow(state = listState, modifier = Modifier.fillMaxWidth().selectableGroup()
            .graphicsLayer { alpha = if (enabled) 1f else .55f }
            .clip(MaterialTheme.shapes.medium).background(eviloControlFill())
            .eviloHorizontalEdgeFade(if (rtl) end else start, if (rtl) start else end)) {
            items(groups.size, key = { i -> groups[i].id.run { "${namespace.length}:$namespace$value" } }) { i ->
                val group = groups[i]
                val selected = group.id == effectiveGroup
                val fill by animateColorAsState(if (selected) colors.primary else colors.primary.copy(alpha = 0f),
                    EviloMotion.componentSpec(), label = "chapter-group-fill")
                val ink by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    EviloMotion.componentSpec(), label = "chapter-group-ink")
                val interaction = remember { MutableInteractionSource() }
                Row(Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                    fadeOutSpec = EviloMotion.exitSpec()).width(slots[i]).heightIn(min = EviloLayout.MinimumTouchTarget)
                    .selectable(selected, interactionSource = interaction, indication = null, enabled = enabled,
                        role = Role.Tab) { onSelect(group.id) }
                    .padding(EviloSpacing.ExtraSmall).clip(MaterialTheme.shapes.small).background(fill)
                    .indication(interaction, LocalIndication.current)
                    .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(labels[i], style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
                }
            }
        }
    }
}
