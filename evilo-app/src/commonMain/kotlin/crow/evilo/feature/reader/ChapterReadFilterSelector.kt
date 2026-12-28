package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.chapter_read_state_read
import crow.evilo.app.resources.chapter_read_state_unread
import crow.evilo.app.resources.reader_chapter_read_filter_all
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import org.jetbrains.compose.resources.stringResource

/** Compact single-choice read-status filter shared by details and the reader picker. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChapterReadFilterSelector(
    selected: ChapterReadFilter,
    onSelect: (ChapterReadFilter) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    horizontalPadding: Dp = EviloSpacing.Large,
) {
    val labels = listOf(
        ChapterReadFilter.ALL to stringResource(Res.string.reader_chapter_read_filter_all),
        ChapterReadFilter.UNREAD to stringResource(Res.string.chapter_read_state_unread),
        ChapterReadFilter.READ to stringResource(Res.string.chapter_read_state_read),
    )
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        labels.forEach { (filter, label) ->
            val isSelected = selected == filter
            val containerColor by animateColorAsState(
                if (isSelected) colors.primaryContainer else colors.surfaceContainerHigh,
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-bg",
            )
            val borderColor by animateColorAsState(
                if (isSelected) colors.primary else colors.outlineVariant,
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-border",
            )
            val labelColor by animateColorAsState(
                when {
                    !enabled -> colors.onSurfaceVariant.copy(alpha = 0.38f)
                    isSelected -> colors.onPrimaryContainer
                    else -> colors.onSurfaceVariant
                },
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-fg",
            )
            Row(
                modifier = Modifier
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                    .clip(CircleShape)
                    .background(containerColor)
                    .border(EviloLayout.BorderWidth, borderColor, CircleShape)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { if (!isSelected) onSelect(filter) },
                    )
                    .padding(horizontal = EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (isSelected) {
                    Icon(
                        EviloIcons.Check,
                        contentDescription = null,
                        tint = labelColor,
                        modifier = Modifier.size(EviloLayout.InlineIconSize),
                    )
                } else {
                    Spacer(Modifier.size(EviloLayout.InlineIconSize))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
