package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

@Composable
internal fun <T> EviloSortMenu(
    description: String,
    current: T,
    choices: List<Pair<T, String>>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val active = enabled && LocalEviloPageActive.current
    LaunchedEffect(active) { if (!active) expanded = false }
    val currentLabel = choices.first { it.first == current }.second

    // Changing the label must not move adjacent actions such as Clear all downloads.
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val widest = choices.maxOf { (_, label) ->
        measurer.measure(label, style = style, maxLines = 1, softWrap = false).size.width
    }
    val width = with(LocalDensity.current) {
        (widest + EviloLayout.InlineIconSize.roundToPx() + EviloSpacing.Small.roundToPx() +
            2 * StandardButtonHorizontalPadding.roundToPx()).toDp()
    }
    Box(modifier.widthIn(max = 320.dp)) {
        EviloButton(
            label = currentLabel,
            icon = EviloIcons.Tune,
            onClick = { expanded = true },
            enabled = active,
            maxLines = 2,
            contentDescription = description,
            modifier = Modifier.width(width).semantics { stateDescription = currentLabel },
        )
        DropdownMenu(expanded = expanded && active, onDismissRequest = { expanded = false }) {
            choices.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    enabled = active,
                    onClick = {
                        expanded = false
                        if (value != current) onSelect(value)
                    },
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
                        selected = value == current
                        role = Role.RadioButton
                    },
                    trailingIcon = if (value == current) ({ EviloAnimatedIcon(EviloIcons.Check, null) }) else null,
                )
            }
        }
    }
}
