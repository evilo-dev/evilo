package crow.evilo.feature.browse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.home_hidden_nsfw
import crow.evilo.app.resources.home_hidden_nsfw_action
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

/** Reveals the notice with the shared expand/fade pattern and retains its last count while exiting. */
@Composable
internal fun AnimatedHiddenPluginsNotice(
    count: Int,
    enabled: Boolean,
    onAdjust: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var displayedCount by remember { mutableStateOf(count) }
    if (count > 0) displayedCount = count
    EviloBarTransition(visible = count > 0, modifier = modifier) {
        HiddenPluginsNotice(displayedCount, enabled, onAdjust)
    }
}

/** Compact inline notice for hidden NSFW entries; the whole row opens the preference. */
@Composable
internal fun HiddenPluginsNotice(
    count: Int,
    enabled: Boolean,
    onAdjust: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onAdjust,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                .padding(start = EviloSpacing.Large, end = EviloSpacing.Medium,
                    top = EviloSpacing.ExtraSmall, bottom = EviloSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            Icon(EviloIcons.Shield, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.onSurfaceVariant)
            Text(
                stringResource(Res.string.home_hidden_nsfw, count),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            Text(
                stringResource(Res.string.home_hidden_nsfw_action),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                maxLines = 1,
            )
            Icon(EviloIcons.ChevronRight, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.onSurfaceVariant)
        }
    }
}
