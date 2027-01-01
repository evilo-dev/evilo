package crow.evilo.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.chapter_read_state_read
import crow.evilo.app.resources.chapter_read_state_unread
import crow.evilo.app.resources.episode_watched_state_unwatched
import crow.evilo.app.resources.episode_watched_state_watched
import crow.evilo.app.resources.reader_chapter_read_filter_all
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRadius
import crow.evilo.ui.EviloSpacing
import org.jetbrains.compose.resources.stringResource

/** A single traveling fill, with the same hit areas for short and wrapped translations. */
@Composable
internal fun ChapterReadFilterSelector(
    selected: ChapterReadFilter,
    onSelect: (ChapterReadFilter) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    horizontalPadding: Dp = EviloSpacing.Large,
    episode: Boolean = false,
) {
    val labels = listOf(
        ChapterReadFilter.ALL to stringResource(Res.string.reader_chapter_read_filter_all),
        ChapterReadFilter.UNREAD to stringResource(if (episode) Res.string.episode_watched_state_unwatched else Res.string.chapter_read_state_unread),
        ChapterReadFilter.READ to stringResource(if (episode) Res.string.episode_watched_state_watched else Res.string.chapter_read_state_read),
    )
    val colors = MaterialTheme.colorScheme
    val indicator by animateFloatAsState(labels.indexOfFirst { it.first == selected }.toFloat(),
        EviloMotion.componentSpec(), label = "read-status-segment")
    Row(modifier.fillMaxWidth().padding(horizontal = horizontalPadding).height(IntrinsicSize.Min)
        .selectableGroup().graphicsLayer { alpha = if (enabled) 1f else .55f }
        .clip(MaterialTheme.shapes.medium).background(colors.surface)
        .border(EviloLayout.BorderWidth, colors.outline, MaterialTheme.shapes.medium).drawBehind {
            val segment = size.width / labels.size
            val center = segment * (indicator + .5f)
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - center else center
            val inset = EviloSpacing.ExtraSmall.toPx()
            val radius = EviloRadius.Small.toPx()
            val topLeft = Offset(x - segment / 2 + inset, inset)
            val bounds = Size(segment - 2 * inset, size.height - 2 * inset)
            drawRoundRect(colors.primaryContainer, topLeft, bounds, CornerRadius(radius))
            drawRoundRect(colors.primary, topLeft, bounds, CornerRadius(radius),
                style = Stroke(EviloLayout.BorderWidth.toPx()))
        }) {
        labels.forEach { (filter, label) ->
            val current = selected == filter
            val ink by animateColorAsState(if (current) colors.onPrimaryContainer else colors.onSurfaceVariant,
                EviloMotion.componentSpec(), label = "filter-ink")
            val interaction = remember { MutableInteractionSource() }
            // The whole segment responds, but press feedback stays inside the sliding fill.
            Row(Modifier.weight(1f).heightIn(min = EviloLayout.MinimumTouchTarget).fillMaxHeight()
                .selectable(current, interactionSource = interaction, indication = null, enabled = enabled,
                    role = Role.RadioButton) { if (!current) onSelect(filter) }
                .padding(EviloSpacing.ExtraSmall).clip(MaterialTheme.shapes.small)
                .indication(interaction, LocalIndication.current).padding(vertical = EviloSpacing.ExtraSmall),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(label, color = ink, style = if (episode) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center)
            }
        }
    }
}
