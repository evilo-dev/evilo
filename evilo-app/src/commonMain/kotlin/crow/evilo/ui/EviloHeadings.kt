package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Feather just the perimeter, without blurring the glyphs or depending on platform blur support. */
@Composable
internal fun EviloSoftHeading(icon: ImageVector, title: String, modifier: Modifier = Modifier,
    count: String? = null, maxLines: Int = Int.MAX_VALUE, headingOnLabel: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val gap = if (count == null) EviloSpacing.Small else EviloSpacing.ExtraSmall
    val heading = Modifier.semantics { heading() }
    Row(modifier.then(if (headingOnLabel) Modifier else heading).drawWithCache {
        val tints = listOf(colors.primary.copy(alpha = .18f), colors.primary.copy(alpha = .08f))
        val wash = Brush.horizontalGradient(if (layoutDirection == LayoutDirection.Rtl) tints.reversed() else tints)
        val feather = minOf(EviloSpacing.ExtraSmall.toPx(), size.minDimension / 2)
        onDrawBehind {
            // Concentric fills approximate a 4dp soft edge, with no offscreen layer or shadow.
            for (i in 0..5) {
                val inset = feather * (i + .5f) / 6
                val bounds = Size(size.width - 2 * inset, size.height - 2 * inset)
                drawRoundRect(wash, Offset(inset, inset), bounds, CornerRadius(bounds.minDimension / 2), alpha = .18f)
            }
        }
    }.heightIn(min = EviloLayout.CompactActionHeight)
        .padding(start = EviloSpacing.Medium, end = if (count == null) EviloSpacing.Large else EviloSpacing.Small,
            top = EviloSpacing.Small, bottom = EviloSpacing.Small),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Icon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
        Text(title, Modifier.weight(1f, fill = false).then(if (headingOnLabel) heading else Modifier),
            style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        if (count != null) EviloCountBadge(count, emphasized = true)
    }
}

@Composable
internal fun EviloSheetHeading(icon: ImageVector, title: String, closeLabel: String, onClose: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        Box(Modifier.size(36.dp).background(colors.primaryContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = colors.onPrimaryContainer)
        }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface)
        EviloIconButton(EviloIcons.Close, closeLabel, onClose, enabled = enabled, style = EviloIconButtonStyle.INSET)
    }
}
