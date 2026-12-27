package crow.evilo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role

/** One tinted surface with an interior highlight; no transparent shadow layer over its own fill. */
@Composable
internal fun EviloGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    softContent: Boolean = false,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val border = BorderStroke(EviloLayout.BorderWidth,
        if (softContent) colors.primary.copy(alpha = 0.12f) else colors.outlineVariant.copy(alpha = 0.45f))
    val background = if (containerColor != Color.Unspecified) containerColor
        else if (softContent) lerp(colors.surfaceContainerLowest, colors.background, 0.24f).copy(alpha = 0.86f)
        else colors.surfaceContainer.copy(alpha = 0.92f)
    val body: @Composable () -> Unit = {
        // Surface owns clipping/background. Paint inside it, after its background,
        // so neither the highlight nor a shadow can become a rectangular inner frame.
        val highlightModifier = if (softContent) Modifier.drawWithCache {
            val highlight = Brush.linearGradient(listOf(
                colors.primary.copy(alpha = 0.045f),
                colors.surfaceContainerLowest.copy(alpha = 0.02f),
                colors.tertiary.copy(alpha = 0.025f),
            ))
            onDrawBehind { drawRect(highlight) }
        } else Modifier.eviloGlassHighlight(colors.surfaceContainerLowest.copy(alpha = 0.12f),
            colors.surfaceContainerLowest.copy(alpha = 0.02f))
        Box(highlightModifier, propagateMinConstraints = true) { content() }
    }
    if (onClick != null) {
        Surface(
            modifier = modifier.clip(shape).clickable(
                enabled = LocalEviloPageActive.current,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            ),
            shape = shape, color = background,
            contentColor = contentColor, border = border, shadowElevation = EviloElevation.Flat,
            content = body)
    } else {
        Surface(modifier = modifier, shape = shape, color = background,
            contentColor = contentColor, border = border, shadowElevation = EviloElevation.Flat,
            content = body)
    }
}
