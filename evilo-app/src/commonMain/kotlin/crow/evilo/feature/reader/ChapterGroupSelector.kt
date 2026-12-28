package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_chapter_group_ungrouped
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import org.jetbrains.compose.resources.stringResource

/** Long plugin-provided group names truncate instead of creating an oversized chip. */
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
    LaunchedEffect(effectiveGroup, groups.size) {
        val index = groups.indexOfFirst { it.id == effectiveGroup }
        if (index >= 0) listState.scrollToItem(index)
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        // Length-prefix the namespace: different namespace/value pairs cannot alias a lazy key.
        items(groups, key = { "${it.id.namespace.length}:${it.id.namespace}${it.id.value}" }) { group ->
            val selected = group.id == effectiveGroup
            val containerColor by animateColorAsState(
                if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                EviloMotion.componentSpec(),
                label = "chapter-group-bg",
            )
            val borderColor by animateColorAsState(
                if (selected) colors.primary else colors.outlineVariant,
                EviloMotion.componentSpec(),
                label = "chapter-group-border",
            )
            val labelColor by animateColorAsState(
                when {
                    !enabled -> colors.onSurfaceVariant.copy(alpha = 0.38f)
                    selected -> colors.onPrimaryContainer
                    else -> colors.onSurfaceVariant
                },
                EviloMotion.componentSpec(),
                label = "chapter-group-fg",
            )
            Row(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = EviloMotion.componentSpec(),
                        placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec(),
                    )
                    .widthIn(max = ChapterGroupMaxWidth)
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .clip(MaterialTheme.shapes.small)
                    .background(containerColor)
                    .border(EviloLayout.BorderWidth, borderColor, MaterialTheme.shapes.small)
                    .selectable(selected, enabled = enabled, role = Role.Tab) { onSelect(group.id) }
                    .padding(horizontal = EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (selected) {
                    Icon(EviloIcons.Check, null, Modifier.size(16.dp), tint = labelColor)
                }
                Text(
                    "${group.name ?: stringResource(Res.string.reader_chapter_group_ungrouped)} · ${group.chapterCount}",
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = labelColor,
                )
            }
        }
    }
}
