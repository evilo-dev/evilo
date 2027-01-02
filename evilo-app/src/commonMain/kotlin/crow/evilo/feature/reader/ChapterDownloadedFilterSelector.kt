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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_chapter_downloaded_filter
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

/** Compact single-choice toggle that limits the chapter list to chapters already downloaded on this device. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChapterDownloadedFilterSelector(
    selected: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    horizontalPadding: Dp = EviloSpacing.Large,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        if (selected) colors.primaryContainer.copy(alpha = 0.6f) else androidx.compose.ui.graphics.Color.Transparent,
        EviloMotion.componentSpec(),
        label = "chapter-downloaded-filter-bg",
    )
    val borderColor by animateColorAsState(
        if (selected) colors.primary else colors.outlineVariant,
        EviloMotion.componentSpec(),
        label = "chapter-downloaded-filter-border",
    )
    val labelColor by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        EviloMotion.componentSpec(),
        label = "chapter-downloaded-filter-fg",
    )
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .heightIn(min = EviloLayout.MinimumTouchTarget)
                .defaultMinSize(minWidth = EviloLayout.MinimumTouchTarget, minHeight = EviloLayout.MinimumTouchTarget)
                .clip(MaterialTheme.shapes.small)
                .background(containerColor)
                .border(EviloLayout.BorderWidth, borderColor, MaterialTheme.shapes.small)
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onClick = { onToggle(!selected) },
                )
                .padding(horizontal = EviloSpacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            EviloAnimatedIcon(
                if (selected) EviloIcons.Check else EviloIcons.Download,
                contentDescription = null,
                tint = labelColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                stringResource(Res.string.reader_chapter_downloaded_filter),
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
