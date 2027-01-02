package crow.evilo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_chapter_order_asc
import crow.evilo.app.resources.reader_chapter_order_desc
import crow.evilo.ui.eviloStringResource as stringResource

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
    EviloButton(
        label = stringResource(if (reversed) Res.string.reader_chapter_order_desc else Res.string.reader_chapter_order_asc),
        onClick = onToggle,
        enabled = enabled,
        modifier = modifier,
        icon = EviloIcons.Down,
        tone = EviloButtonTone.OUTLINED,
        size = EviloButtonSize.COMPACT,
        iconRotationDegrees = rotation,
    )
}
