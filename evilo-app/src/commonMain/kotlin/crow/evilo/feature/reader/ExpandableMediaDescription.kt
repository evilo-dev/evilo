package crow.evilo.feature.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Text stays measured at full length while only the visible height changes. */
@Composable
internal fun ExpandableMediaDescription(description: String, workKey: String,
    expansion: androidx.compose.runtime.MutableState<Boolean> = rememberSaveable(workKey) { mutableStateOf(false) }) {
    var expanded by expansion
    var overflow by rememberSaveable(workKey, description) { mutableStateOf(false) }
    var collapsedHeight by androidx.compose.runtime.remember(description, workKey) {
        androidx.compose.runtime.mutableIntStateOf(0)
    }
    val progress by animateFloatAsState(if (expanded) 1f else 0f, EviloMotion.spatialSpec(), label = "description-height")
    val active = LocalEviloPageActive.current
    val label = stringResource(if (expanded) Res.string.plan_description_collapse else Res.string.plan_description_expand)
    val stateText = stringResource(if (expanded) Res.string.plan_description_expanded else Res.string.plan_description_collapsed)
    val textStyle = MaterialTheme.typography.bodyMedium
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
        Layout(content = {
            SelectionContainer {
                Text(description, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
                    onTextLayout = { result ->
                        overflow = result.lineCount > 3
                        collapsedHeight = if (result.lineCount > 3) kotlin.math.ceil(result.getLineBottom(2)).toInt() else result.size.height
                    })
            }
        }, modifier = Modifier.fillMaxWidth().clipToBounds()) { measurables, constraints ->
            val placeable = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val collapsed = minOf(placeable.height,
                collapsedHeight.takeIf { it > 0 } ?: textStyle.lineHeight.toPx().roundToInt() * 3)
            val visible = collapsed + ((placeable.height - collapsed) * progress).roundToInt()
            layout(placeable.width, visible) { placeable.placeRelative(0, 0) }
        }
        if (overflow) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
            .graphicsLayer { alpha = 1f - progress }
            .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))))
        }
        if (overflow) Box(Modifier.fillMaxWidth().height(48.dp)
            .clickable(enabled = active, interactionSource = remember { MutableInteractionSource() },
                indication = null, onClickLabel = label, role = Role.Button) { expanded = !expanded }
            .semantics { stateDescription = stateText }, contentAlignment = Alignment.Center) {
            Icon(EviloIcons.Down, label, Modifier.padding(EviloSpacing.Small).graphicsLayer { rotationZ = 180f * progress })
        }
    }
}
