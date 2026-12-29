package crow.evilo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Reserve the check slot so selecting a label cannot move adjacent choices. */
@Composable
internal fun EviloSelectionMark(selected: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(if (selected) 1f else 0f, EviloMotion.iconSpec(), label = "selection-check")
    Icon(EviloIcons.Check, null, modifier.size(16.dp).graphicsLayer {
        alpha = progress
        scaleX = 0.8f + 0.2f * progress
        scaleY = scaleX
    }, tint = tint)
}
