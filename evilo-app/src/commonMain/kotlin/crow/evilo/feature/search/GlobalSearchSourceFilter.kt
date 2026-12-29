package crow.evilo.feature.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing

internal data class AggregatedSourceChoice(
    val installationKey: String?,
    val label: String,
)

/** Builds the local source filter options from the current search groups. */
internal fun aggregatedSourceChoices(
    groups: List<AggregatedPluginGroup>,
    allLabel: String,
): List<AggregatedSourceChoice> {
    val duplicateNames = groups.groupingBy { it.sourceBaseName() }.eachCount().filterValues { it > 1 }.keys
    val firstPass = groups.map { group ->
        val name = group.sourceBaseName()
        val source = group.sourceName.trim()
        val label = if (name in duplicateNames && source.isNotEmpty() && source != name) "$name · $source" else name
        group to label
    }
    val duplicateLabels = firstPass.groupingBy { it.second }.eachCount().filterValues { it > 1 }.keys
    val choices = firstPass.map { (group, label) ->
        val resolved = if (label in duplicateLabels) {
            "$label · ${group.sourceId.trim().ifBlank { group.installationKey }}"
        } else label
        AggregatedSourceChoice(group.installationKey, resolved)
    }
    return listOf(AggregatedSourceChoice(null, allLabel)) + choices
}

private fun AggregatedPluginGroup.sourceBaseName(): String =
    pluginName.trim().ifBlank { sourceName.trim().ifBlank { pluginId.trim().ifBlank { installationKey } } }

/** An unknown or removed source falls back to All without crashing or filtering everything out. */
internal fun effectiveSourceKey(selectedKey: String?, groups: List<AggregatedPluginGroup>): String? =
    selectedKey?.takeIf { key -> groups.any { it.installationKey == key } }

/** Local source and matches-only projection; never mutates groups or search sessions. */
internal fun visibleAggregatedGroups(
    groups: List<AggregatedPluginGroup>,
    selectedSourceKey: String?,
    onlyWithResults: Boolean,
): List<AggregatedPluginGroup> {
    val source = effectiveSourceKey(selectedSourceKey, groups)
    return groups.filter { group ->
        (source == null || group.installationKey == source) &&
            (!onlyWithResults || group.items.isNotEmpty() || group.status == AggregatedPluginSearchStatus.LOADING)
    }
}

/** Horizontally scrolling single-choice source chips with selected semantics and 48dp targets. */
@Composable
internal fun GlobalSearchSourceFilter(
    choices: List<AggregatedSourceChoice>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    if (choices.size <= 1) return
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    LaunchedEffect(selectedKey, choices) {
        val index = choices.indexOfFirst { it.installationKey == selectedKey }
        if (index >= 0) listState.scrollToItem(index)
    }
    val groupModifier = if (contentDescription != null) {
        modifier.fillMaxWidth().selectableGroup().semantics { this.contentDescription = contentDescription }
    } else modifier.fillMaxWidth().selectableGroup()
    LazyRow(
        state = listState,
        modifier = groupModifier,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        items(choices, key = { it.installationKey ?: "all" }) { choice ->
            val selected = choice.installationKey == selectedKey
            val containerColor by animateColorAsState(
                if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                EviloMotion.componentSpec(),
                label = "global-source-chip-bg",
            )
            val borderColor by animateColorAsState(
                if (selected) colors.primary else colors.outlineVariant,
                EviloMotion.componentSpec(),
                label = "global-source-chip-border",
            )
            val labelColor by animateColorAsState(
                when {
                    !enabled -> colors.onSurfaceVariant.copy(alpha = 0.38f)
                    selected -> colors.onPrimaryContainer
                    else -> colors.onSurfaceVariant
                },
                EviloMotion.componentSpec(),
                label = "global-source-chip-fg",
            )
            Row(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                    .clip(MaterialTheme.shapes.small)
                    .background(containerColor)
                    .border(EviloLayout.BorderWidth, borderColor, MaterialTheme.shapes.small)
                    .selectable(selected, enabled = enabled, role = Role.Tab) {
                        if (!selected) onSelect(choice.installationKey)
                    }
                    .padding(horizontal = EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (selected) {
                    Icon(EviloIcons.Check, null, Modifier.size(16.dp), tint = labelColor)
                }
                Text(
                    choice.label,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
