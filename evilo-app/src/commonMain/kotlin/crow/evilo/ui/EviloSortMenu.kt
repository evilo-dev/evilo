package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
    iconOnly: Boolean = false,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val active = enabled && LocalEviloPageActive.current
    LaunchedEffect(active) { if (!active) expanded = false }
    val currentLabel = choices.first { it.first == current }.second

    // Changing the label must not move adjacent actions such as Clear all downloads.
    val width = if (iconOnly) EviloLayout.MinimumTouchTarget else {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val widest = choices.maxOf { (_, label) ->
            measurer.measure(label, style = style, maxLines = 1, softWrap = false).size.width
        }
        with(LocalDensity.current) {
            (widest + EviloLayout.InlineIconSize.roundToPx() + EviloSpacing.Small.roundToPx() +
                2 * StandardButtonHorizontalPadding.roundToPx()).toDp()
        }
    }
    Box(modifier.widthIn(max = 320.dp)) {
        if (iconOnly) EviloIconButton(
            icon = EviloIcons.Tune, contentDescription = description,
            modifier = Modifier.semantics { stateDescription = currentLabel },
            onClick = { expanded = true }, enabled = active, selected = expanded,
        ) else EviloButton(
            label = currentLabel,
            icon = EviloIcons.Tune,
            onClick = { expanded = true },
            enabled = active,
            maxLines = 2,
            contentDescription = description,
            modifier = Modifier.width(width).semantics { stateDescription = currentLabel },
        )
        EviloMenuPopup(expanded && active, choiceEntries(current, choices, onSelect),
            alignEnd = true, onDismiss = { expanded = false })
    }
}
