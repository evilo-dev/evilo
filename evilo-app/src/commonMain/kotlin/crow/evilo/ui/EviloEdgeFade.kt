package crow.evilo.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Fade the rendered content, not an opaque overlay that changes the theme behind it. */
internal fun Modifier.eviloVerticalEdgeFade(
    top: Boolean = true,
    bottom: Boolean = true,
    length: Dp = EviloSpacing.ExtraLarge,
): Modifier {
    if ((!top && !bottom) || length.value <= 0f) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val edge = (length.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0f, 0.49f)
        val mask = Brush.verticalGradient(
            0f to if (top) Color.Transparent else Color.Black,
            edge to Color.Black,
            (1f - edge) to Color.Black,
            1f to if (bottom) Color.Transparent else Color.Black,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }
}

/** Mask the outgoing edges by exact clip distance so short overflows stay visually neutral. */
internal fun Modifier.eviloHorizontalEdgeFade(
    left: Dp = 0.dp,
    right: Dp = 0.dp,
): Modifier {
    if (left.value <= 0f && right.value <= 0f) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val maxEdge = size.width * 0.5f
        val leftPx = left.toPx().coerceIn(0f, maxEdge)
        val rightPx = right.toPx().coerceIn(0f, maxEdge)
        val leftMask = leftPx.takeIf { it > 0f }?.let {
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, it)
        }
        val rightMask = rightPx.takeIf { it > 0f }?.let {
            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - it, size.width)
        }
        onDrawWithContent {
            drawContent()
            leftMask?.let {
                drawRect(it, Offset.Zero, Size(leftPx, size.height), blendMode = BlendMode.DstIn)
            }
            rightMask?.let {
                drawRect(it, Offset(size.width - rightPx, 0f), Size(rightPx, size.height), blendMode = BlendMode.DstIn)
            }
        }
    }
}
