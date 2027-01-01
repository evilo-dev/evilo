package crow.evilo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** Complete labels take priority over squeezing a segmented control into a narrow column. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> EviloSingleChoice(
    title: String,
    current: T,
    choices: List<Pair<T, String>>,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    labelStyle: TextStyle? = null,
    choiceModifier: (T) -> Modifier = { Modifier },
) {
    if (choices.isEmpty()) return
    val density = LocalDensity.current
    val style = labelStyle ?: MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val horizontalPadding = EviloSpacing.Medium
    val verticalPadding = EviloSpacing.Small
    val scheme = MaterialTheme.colorScheme
    val selectedFill = if (enabled) scheme.primary else scheme.primaryContainer
    val selectedInk = if (enabled) scheme.onPrimary else scheme.onPrimaryContainer.copy(alpha = .55f)
    val idleInk = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = .38f)
    BoxWithConstraints(modifier.fillMaxWidth().semantics { contentDescription = title }) {
        val widestLabel = choices.maxOf { (_, label) ->
            measurer.measure(label, style = style, maxLines = 1, softWrap = false).size.width
        }
        val requiredWidth = with(density) { widestLabel.toDp() } + horizontalPadding * 2 + EviloLayout.BorderWidth * 2
        if (requiredWidth <= maxWidth / choices.size) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                choices.forEachIndexed { index, (value, label) ->
                    val selected = current == value
                    // SegmentedButton reads one static color for its state; feed every slot the
                    // same animated value so the selected fill, label and outline ease instead of snapping.
                    val containerColor by animateColorAsState(
                        if (selected) selectedFill else scheme.surface,
                        EviloMotion.componentSpec(), label = "single-choice-segment-container",
                    )
                    val contentColor by animateColorAsState(
                        if (selected) selectedInk else idleInk,
                        EviloMotion.componentSpec(), label = "single-choice-segment-content",
                    )
                    val borderColor by animateColorAsState(
                        when {
                            !enabled -> scheme.outline.copy(alpha = 0.12f)
                            selected -> scheme.primary
                            else -> scheme.outlineVariant
                        },
                        EviloMotion.componentSpec(), label = "single-choice-segment-border",
                    )
                    SegmentedButton(
                        selected = selected,
                        onClick = { if (enabled && current != value) onSelect(value) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = containerColor,
                            activeContentColor = contentColor,
                            activeBorderColor = borderColor,
                            inactiveContainerColor = containerColor,
                            inactiveContentColor = contentColor,
                            inactiveBorderColor = borderColor,
                            disabledActiveContainerColor = containerColor,
                            disabledActiveContentColor = contentColor,
                            disabledActiveBorderColor = borderColor,
                            disabledInactiveContainerColor = containerColor,
                            disabledInactiveContentColor = contentColor,
                            disabledInactiveBorderColor = borderColor,
                        ),
                        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
                        // A check appearing beside a long label changes its available width and alignment.
                        icon = {},
                        modifier = choiceModifier(value).fillMaxHeight().heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Text(label, style = style, maxLines = 1, softWrap = false)
                    }
                }
            }
        } else {
            val labelWidth = with(density) {
                (maxWidth - horizontalPadding * 2 - EviloLayout.IconSize - EviloSpacing.Small - EviloLayout.BorderWidth * 2)
                    .coerceAtLeast(1.dp).roundToPx()
            }
            val tallestLabel = choices.maxOf { (_, label) ->
                measurer.measure(label, style = style, constraints = Constraints(maxWidth = labelWidth)).size.height
            }
            val rowHeight = maxOf(EviloLayout.MinimumTouchTarget,
                with(density) { tallestLabel.toDp() } + verticalPadding * 2 + EviloLayout.BorderWidth * 2)
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                choices.forEach { (value, label) ->
                    val selected = current == value
                    val color by animateColorAsState(
                        if (selected) selectedFill else scheme.surface, EviloMotion.componentSpec(), label = "single-choice-container",
                    )
                    val contentColor by animateColorAsState(
                        if (selected) selectedInk else idleInk, EviloMotion.componentSpec(), label = "single-choice-content",
                    )
                    val borderColor by animateColorAsState(
                        (if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                            .let { if (enabled) it else it.copy(alpha = 0.38f) },
                        EviloMotion.componentSpec(), label = "single-choice-border",
                    )
                    Surface(
                        modifier = choiceModifier(value).fillMaxWidth().heightIn(min = rowHeight)
                            .selectable(selected, enabled = enabled, role = Role.RadioButton,
                                onClick = { if (enabled && current != value) onSelect(value) }),
                        shape = MaterialTheme.shapes.medium,
                        color = color,
                        contentColor = contentColor,
                        border = BorderStroke(EviloLayout.BorderWidth, borderColor),
                    ) {
                        Row(Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            Text(label, Modifier.weight(1f), style = style)
                            RadioButton(selected, onClick = null, enabled = enabled, modifier = Modifier.size(EviloLayout.IconSize),
                                colors = RadioButtonDefaults.colors(selectedColor = contentColor))
                        }
                    }
                }
            }
        }
    }
}
