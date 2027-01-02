package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.feature.reader.ChineseScript
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource

internal val LocalScriptSettings = staticCompositionLocalOf<AppearanceSettingsStore?> { null }

@Composable
internal fun ChineseScriptControl(store: AppearanceSettingsStore, modifier: Modifier = Modifier) {
    val state by store.state.collectAsState()
    val active = LocalEviloPageActive.current && !state.saving
    val title = stringResource(Res.string.script_title)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            Icon(EviloIcons.Language, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        EviloSingleChoice(title, state.settings.chineseScript, listOf(
            ChineseScript.ORIGINAL to stringResource(Res.string.script_original),
            ChineseScript.SIMPLIFIED to stringResource(Res.string.script_simplified),
            ChineseScript.TRADITIONAL to stringResource(Res.string.script_traditional),
        ), active && state.initialized, { store.dispatch(AppearanceSettingsIntent.SelectChineseScript(it)) })
        Text(stringResource(Res.string.script_description), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.error?.let { message ->
            SettingsErrorBanner(message, enabled = active, onRetry = { store.dispatch(AppearanceSettingsIntent.Refresh) })
        }
    }
}
