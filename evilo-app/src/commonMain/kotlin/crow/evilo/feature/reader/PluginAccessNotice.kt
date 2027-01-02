package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import crow.evilo.app.resources.*
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource

/** Shows only actions declared for the reported requirement. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PluginAccessNotice(state: MediaBrowserState, configuration: PluginConfiguration,
    onAccess: () -> Unit, modifier: Modifier = Modifier, onInteraction: (String, String) -> Unit = { _, _ -> }) {
    val blocked = state.access.filter { it.status != PluginAccessStatus.READY }
    var lastBlocked by remember { mutableStateOf(blocked) }
    if (blocked.isNotEmpty()) lastBlocked = blocked
    val enabled = LocalEviloPageActive.current && !state.busy && blocked.isNotEmpty()
    AnimatedVisibility(
        visible = blocked.isNotEmpty(),
        modifier = modifier,
        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
    ) {
        Surface(
            Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Column(Modifier.padding(EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                lastBlocked.forEachIndexed { index, access ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    val requirement = configuration.access.firstOrNull { it.id == access.requirementId }
                    val entry = configuration.entries.firstOrNull {
                        it.id == requirement?.interactionEntryId && PluginInteractionLocation.ACCESS in it.locations
                    }
                    val legacy = configuration.actions.firstOrNull {
                        it.id == requirement?.actionId && it.kind == PluginAccessActionKind.SESSION_TOKEN
                    }
                    Text(requirement?.label?.text() ?: stringResource(Res.string.plan_filter_access), style = MaterialTheme.typography.titleSmall)
                    Text(access.message?.text() ?: stringResource(when (access.status) {
                        PluginAccessStatus.MISSING -> Res.string.plan_access_missing
                        PluginAccessStatus.EXPIRED -> Res.string.plan_access_expired
                        PluginAccessStatus.CHALLENGE -> Res.string.plan_access_challenge
                        PluginAccessStatus.UNSUPPORTED -> Res.string.plan_access_unsupported
                        PluginAccessStatus.READY -> Res.string.plan_access_ready
                    }), style = MaterialTheme.typography.bodySmall)
                    if (access.status != PluginAccessStatus.UNSUPPORTED) FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                    ) {
                        entry?.let { action ->
                            TextButton(
                                onClick = { onInteraction(action.id, access.requirementId) },
                                enabled = enabled,
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Text(action.label.text())
                            }
                        }
                        if (legacy != null) TextButton(
                            onClick = onAccess,
                            enabled = enabled,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) { Text(legacy.label.text()) }
                    }
                }
            }
        }
    }
}
