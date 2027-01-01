package crow.evilo.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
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

/** Read the clipped distances at draw time. A one-pixel overflow gets a one-pixel fade,
 * not a sudden full mask or a recomposition of the scrolling sheet. */
internal fun Modifier.eviloVerticalEdgeFade(scroll: ScrollState, length: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val limit = minOf(length.toPx(), size.height / 2f).coerceAtLeast(0f)
        val top = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = limit.coerceAtLeast(1f))
        val bottom = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = limit.coerceAtLeast(1f))
        onDrawWithContent {
            drawContent()
            val before = scroll.value.coerceAtLeast(0).toFloat().coerceAtMost(limit)
            val after = (scroll.maxValue - scroll.value).coerceAtLeast(0).toFloat().coerceAtMost(limit)
            if (before > 0f) {
                withTransform({
                    scale(1f, before / limit, Offset.Zero)
                }) { drawRect(top, size = Size(size.width, limit), blendMode = BlendMode.DstIn) }
            }
            if (after > 0f) {
                val offset = size.height - after
                withTransform({
                    translate(top = offset)
                    scale(1f, after / limit, Offset.Zero)
                }) { drawRect(bottom, size = Size(size.width, limit), blendMode = BlendMode.DstIn) }
            }
        }
    }

private const val RoundedFadeSteps = 16

/** Mask the outgoing edges by exact clip distance so short overflows stay visually neutral. */
internal fun Modifier.eviloHorizontalEdgeFade(
    left: Dp = 0.dp,
    right: Dp = 0.dp,
    roundedLeft: Boolean = false,
    roundedRight: Boolean = false,
    roundedInset: Dp = 0.dp,
): Modifier {
    if (left.value <= 0f && right.value <= 0f) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val width = size.width
        val height = size.height
        val maxEdge = width * 0.5f
        val leftPx = left.toPx().coerceIn(0f, maxEdge)
        val rightPx = right.toPx().coerceIn(0f, maxEdge)
        val leftMask = leftPx.takeIf { it > 0f && !roundedLeft }?.let {
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, it)
        }
        val rightMask = rightPx.takeIf { it > 0f && !roundedRight }?.let {
            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), width - it, width)
        }
        val roundedLeftShapes = if (roundedLeft) {
            roundedCapsuleFadeShapes(leftPx, width, height, roundedInset.toPx(), leftSide = true)
        } else emptyList()
        val roundedRightShapes = if (roundedRight) {
            roundedCapsuleFadeShapes(rightPx, width, height, roundedInset.toPx(), leftSide = false)
        } else emptyList()
        onDrawWithContent {
            drawContent()
            leftMask?.let {
                drawRect(it, Offset.Zero, Size(leftPx, height), blendMode = BlendMode.DstIn)
            }
            rightMask?.let {
                drawRect(it, Offset(width - rightPx, 0f), Size(rightPx, height), blendMode = BlendMode.DstIn)
            }
            listOf(roundedLeftShapes, roundedRightShapes).forEach { shapes ->
                if (shapes.isNotEmpty()) drawCapsuleFadeMask(shapes, width, height)
            }
        }
    }
}

/**
 * Approximates a horizontal fade measured from the capsule's semicircular end without
 * altering the glass behind it. Each shifted shape adds one alpha step; saveLayer
 * composites the accumulated mask into the content with DstIn.
 */
private fun roundedCapsuleFadeShapes(
    fadePx: Float,
    width: Float,
    height: Float,
    insetPx: Float,
    leftSide: Boolean,
): List<Pair<Path, Float>> {
    if (fadePx <= 0f || height <= 0f) return emptyList()
    val radius = height * 0.5f
    val inset = insetPx.coerceIn(0f, radius)
    val fade = fadePx.coerceAtMost(radius)
    val far = width + radius + fade + inset
    return (1..RoundedFadeSteps).map { index ->
        val shift = fade * index / RoundedFadeSteps
        val alpha = 1f / (RoundedFadeSteps - index + 1)
        val path = Path()
        if (leftSide) {
            val left = -inset + shift
            path.addRoundRect(RoundRect(
                left = left, top = 0f, right = far + shift, bottom = height,
                topLeftCornerRadius = CornerRadius(radius, radius),
                bottomLeftCornerRadius = CornerRadius(radius, radius),
                topRightCornerRadius = CornerRadius(0f, 0f),
                bottomRightCornerRadius = CornerRadius(0f, 0f),
            ))
        } else {
            val right = width + inset - shift
            path.addRoundRect(RoundRect(
                left = -far - shift, top = 0f, right = right, bottom = height,
                topLeftCornerRadius = CornerRadius(0f, 0f),
                bottomLeftCornerRadius = CornerRadius(0f, 0f),
                topRightCornerRadius = CornerRadius(radius, radius),
                bottomRightCornerRadius = CornerRadius(radius, radius),
            ))
        }
        path to alpha
    }
}

private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawCapsuleFadeMask(
    shapes: List<Pair<Path, Float>>,
    width: Float,
    height: Float,
) {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, 0f, width, height), Paint().apply { blendMode = BlendMode.DstIn })
        shapes.forEach { (path, alpha) ->
            drawPath(path, Color.Black.copy(alpha = alpha))
        }
        canvas.restore()
    }
}
