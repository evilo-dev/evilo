package crow.evilo.feature.browse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSettingContent
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun PluginMoreScreen(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val verticalPadding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val centered = (maxWidth - EviloLayout.ReaderMaxWidth) / 2
        val horizontalPadding = if (centered > verticalPadding) centered else verticalPadding
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        ) {
            item { MoreEntry(onClick = { dispatch(PluginHomeIntent.ShowSettings()) }, onClickLabel = stringResource(Res.string.settings_title)) {
                EviloSettingContent(EviloIcons.Settings, stringResource(Res.string.settings_title), stringResource(Res.string.settings_description), descriptionMaxLines = 1) {
                    Icon(EviloIcons.ChevronRight, null)
                }
            } }
            item { MoreEntry(onClick = { dispatch(PluginHomeIntent.ShowSources) }, onClickLabel = stringResource(Res.string.home_manage_sources)) {
                EviloSettingContent(EviloIcons.Link, stringResource(Res.string.home_manage_sources),
                    stringResource(Res.string.settings_experience_sources_count, state.catalog.subscriptions.count { it.enabled }), descriptionMaxLines = 1) { Icon(EviloIcons.ChevronRight, null) }
            } }
            item { MoreEntry(onClick = { dispatch(PluginHomeIntent.ShowAbout) }, onClickLabel = stringResource(Res.string.settings_experience_about)) {
                EviloSettingContent(EviloIcons.Info, stringResource(Res.string.settings_experience_about), stringResource(Res.string.settings_experience_about_summary), descriptionMaxLines = 1) {
                    Icon(EviloIcons.ChevronRight, null)
                }
            } }
        }
    }
}

@Composable
private fun MoreEntry(onClick: () -> Unit, onClickLabel: String, content: @Composable () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape)
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick),
        shape = shape, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant), content = content)
}
