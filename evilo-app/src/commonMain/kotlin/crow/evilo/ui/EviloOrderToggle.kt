package crow.evilo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_chapter_order_asc
import crow.evilo.app.resources.reader_chapter_order_desc
import org.jetbrains.compose.resources.stringResource

/** Compact chapter-order toggle matching the outlined actions beside it. */
@Composable
internal fun EviloOrderToggle(
    reversed: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (reversed) 180f else 0f,
        animationSpec = EviloMotion.componentSpec(),
        label = "order-toggle-chevron",
    )
    OutlinedButton(
        onClick = onToggle,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = EviloSpacing.Medium),
        modifier = modifier.heightIn(min = EviloLayout.CompactActionHeight),
    ) {
        Icon(EviloIcons.Down, null,
            Modifier.size(EviloLayout.InlineIconSize).graphicsLayer { rotationZ = rotation })
        Text(
            stringResource(if (reversed) Res.string.reader_chapter_order_desc else Res.string.reader_chapter_order_asc),
            Modifier.padding(start = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}
