package crow.evilo.feature.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

internal fun sourceInitial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    val length = if (trimmed.length > 1 && trimmed[0] in '\uD800'..'\uDBFF' && trimmed[1] in '\uDC00'..'\uDFFF') 2 else 1
    return trimmed.take(length).uppercase()
}

@Composable
internal fun SourceAvatar(name: String, modifier: Modifier = Modifier) {
    val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    val avatarSize = maxOf(EviloLayout.AvatarSize, lineHeight + EviloSpacing.Small)
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Box(Modifier.size(avatarSize), contentAlignment = Alignment.Center) {
            Text(sourceInitial(crow.evilo.ui.displayText(name)), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
    }
}

@Composable
internal fun SourceGroupHeader(name: String, count: Int, expanded: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, EviloMotion.componentSpec(), label = "source-group-arrow")
    val description = stringResource(if (expanded) Res.string.source_group_expanded else Res.string.source_group_collapsed)
    val shape = MaterialTheme.shapes.large
    Surface(shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onToggle)
            .semantics { stateDescription = description }) {
        Row(Modifier.fillMaxWidth().padding(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            SourceAvatar(name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                Text(crow.evilo.ui.displayText(name), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(Res.string.source_installed_count, count), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(EviloIcons.Down, null, Modifier.rotate(rotation))
        }
    }
}
