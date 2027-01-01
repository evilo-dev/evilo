package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import crow.evilo.feature.reader.CatalogCoverPlaceholder

/** Local paper cutouts, tinted by the selected palette. The caller owns the cover clip. */
@Composable
internal fun EviloCoverPlaceholder(style: CatalogCoverPlaceholder, modifier: Modifier, loading: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val art = when (style) {
        CatalogCoverPlaceholder.PLAIN -> Modifier.background(colors.surfaceContainerHigh)
        CatalogCoverPlaceholder.SHIMMER -> Modifier.background(colors.surfaceContainerHighest)
            .eviloShimmer(if (loading) rememberEviloShimmer() else null, colors.primary.copy(alpha = .13f))
        CatalogCoverPlaceholder.PEAKS -> Modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val sky = Brush.verticalGradient(listOf(colors.primaryContainer, colors.secondaryContainer))
            val ridge = Path().apply {
                moveTo(0f, .5f * h); lineTo(.21f * w, .30f * h); lineTo(.54f * w, .57f * h)
                lineTo(.79f * w, .36f * h); lineTo(w, .5f * h); lineTo(w, h); lineTo(0f, h); close()
            }
            val slopes = Brush.linearGradient(listOf(colors.secondary, colors.primary))
            onDrawBehind {
                drawRect(sky)
                drawCircle(colors.tertiary, size.minDimension * .11f, Offset(.68f * w, .23f * h))
                drawPath(ridge, slopes, alpha = .66f)
            }
        }
        CatalogCoverPlaceholder.ORBIT -> Modifier.drawWithCache {
            val space = Brush.linearGradient(listOf(colors.secondaryContainer, colors.primaryContainer))
            val center = Offset(size.width * .5f, size.height * .38f)
            val radius = size.minDimension
            val stroke = Stroke((radius * .008f).coerceAtLeast(1f))
            onDrawBehind {
                drawRect(space)
                drawCircle(colors.primary, radius * .18f, center, alpha = .7f)
                rotate(-23f, center) {
                    drawCircle(colors.secondary, radius * .31f, center, alpha = .48f, style = stroke)
                    drawCircle(colors.secondary, radius * .46f, center, alpha = .48f, style = stroke)
                    drawCircle(colors.tertiary, radius * .056f, center + Offset(radius * .31f, 0f))
                    drawCircle(colors.secondary, radius * .03f, center - Offset(radius * .46f, 0f))
                }
            }
        }
    }
    Box(modifier.then(art))
}
