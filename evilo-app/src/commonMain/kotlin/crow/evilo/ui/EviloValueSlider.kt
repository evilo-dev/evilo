package crow.evilo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** The label follows the pointer, not the replacement animation or the last saved value. */
@Composable
internal fun EviloValueSlider(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    format: @Composable (Int) -> String,
    preview: (@Composable (Int) -> Unit)? = null,
    onCommit: (Int) -> Unit,
) {
    var pending by remember(value, enabled) { mutableFloatStateOf(value.toFloat()) }
    val interaction = remember(value, enabled) { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is DragInteraction.Cancel) pending = value.toFloat() }
    }
    val number = pending.roundToInt().coerceIn(range.start.toInt(), range.endInclusive.toInt())
    val valueText = format(number)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            preview?.invoke(number)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(valueText, Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface)
            }
        }
        EviloScrubber(
            value = pending.coerceIn(range),
            range = range,
            enabled = enabled,
            interaction = interaction,
            description = title,
            valueText = valueText,
            onChange = { pending = it },
            onFinish = {
                val next = pending.roundToInt().coerceIn(range.start.toInt(), range.endInclusive.toInt())
                pending = next.toFloat()
                if (enabled && next != value) onCommit(next)
            },
        )
    }
}

/** Material owns touch, keyboard, accessibility and RTL. Feedback never moves the anchor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EviloScrubber(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    interaction: MutableInteractionSource,
    description: String,
    valueText: String,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    thumbOverlay: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val pressed by interaction.collectIsPressedAsState()
    val dragging by interaction.collectIsDraggedAsState()
    val highlight by animateFloatAsState(if (enabled && (pressed || dragging)) 1f else 0f,
        EviloMotion.componentSpec(), label = "scrub-feedback")
    val ink = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Slider(
        value = value,
        onValueChange = onChange,
        onValueChangeFinished = onFinish,
        valueRange = range,
        enabled = enabled,
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
            contentDescription = description
            stateDescription = valueText
        },
        thumb = {
            Box(Modifier.size(20.dp).drawBehind {
                drawCircle(ink.copy(alpha = 0.17f * highlight), radius = (10 + 8 * highlight).dp.toPx())
            }.background(ink, CircleShape).border(2.dp, colors.surface, CircleShape)) {
                thumbOverlay?.invoke()
            }
        },
        track = {
            Box(Modifier.fillMaxWidth().height(if (thumbOverlay != null) 8.dp else 6.dp)
                .clip(CircleShape).background(colors.outline.copy(alpha = if (enabled) 0.58f else 0.25f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ink))
            }
        },
    )
}
