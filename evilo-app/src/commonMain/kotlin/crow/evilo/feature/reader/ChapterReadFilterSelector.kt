package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import crow.evilo.ui.EviloSelectionMark
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.chapter_read_state_read
import crow.evilo.app.resources.chapter_read_state_unread
import crow.evilo.app.resources.reader_chapter_read_filter_all
import crow.evilo.app.resources.episode_watched_state_watched
import crow.evilo.app.resources.episode_watched_state_unwatched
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
    episode: Boolean = false,
    underline: Boolean = false,
) {
    val labels = listOf(
        ChapterReadFilter.ALL to stringResource(Res.string.reader_chapter_read_filter_all),
        ChapterReadFilter.UNREAD to stringResource(if (episode) Res.string.episode_watched_state_unwatched else Res.string.chapter_read_state_unread),
        ChapterReadFilter.READ to stringResource(if (episode) Res.string.episode_watched_state_watched else Res.string.chapter_read_state_read),
    )
    val colors = MaterialTheme.colorScheme
    if (underline) {
        FlowRow(modifier.fillMaxWidth().padding(horizontal = horizontalPadding).selectableGroup().drawBehind {
            drawRect(colors.outlineVariant.copy(alpha = .6f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            labels.forEach { (filter, label) ->
                val current = selected == filter
                val ink by animateColorAsState(if (current) colors.primary else colors.onSurfaceVariant,
                    EviloMotion.componentSpec(), label = "filter-ink")
                val mark by androidx.compose.animation.core.animateFloatAsState(if (current) 1f else 0f,
                    EviloMotion.componentSpec(), label = "filter-underline")
                Row(Modifier.defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                    .graphicsLayer { alpha = if (enabled) 1f else .55f }
                    .drawBehind {
                        val width = (size.width - 16.dp.toPx()).coerceAtLeast(0f) * mark
                        drawRoundRect(ink, Offset((size.width - width) / 2f, size.height - 3.dp.toPx()),
                            Size(width, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
                    }.clip(MaterialTheme.shapes.small)
                    .selectable(current, enabled, Role.RadioButton) { if (!current) onSelect(filter) }
                    .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        return
    }
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = horizontalPadding)
            .clip(MaterialTheme.shapes.small)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.4f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        labels.forEach { (filter, label) ->
            val isSelected = selected == filter
            val containerColor by animateColorAsState(
                if (isSelected) colors.surface else androidx.compose.ui.graphics.Color.Transparent,
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-bg",
            )
            val borderColor by animateColorAsState(
                if (isSelected) colors.primary.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent,
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-border",
            )
            val labelColor by animateColorAsState(
                if (isSelected) colors.primary else colors.onSurfaceVariant,
                EviloMotion.componentSpec(),
                label = "chapter-read-filter-fg",
            )
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                    .clip(MaterialTheme.shapes.small)
                    .background(containerColor)
                    .border(EviloLayout.BorderWidth, borderColor, MaterialTheme.shapes.small)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { if (!isSelected) onSelect(filter) },
                    )
                    .padding(horizontal = if (episode) EviloSpacing.ExtraSmall else EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (episode) EviloSpacing.ExtraSmall else EviloSpacing.Small),
            ) {
                EviloSelectionMark(isSelected, tint = labelColor)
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
