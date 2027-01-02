package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import crow.evilo.app.AppFontLoader
import crow.evilo.app.currentFontLanguageTags
import crow.evilo.app.resources.*
import crow.evilo.font.FontCatalog
import crow.evilo.font.FontSettingsIntent
import crow.evilo.font.FontSettingsState
import crow.evilo.font.FontSettingsStore
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FontSettingsScreen() {
    val store = koinInject<FontSettingsStore>()
    val state by store.state.collectAsState()
    val active = LocalEviloPageActive.current
    val pullState = rememberPullToRefreshState()
    var pullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(state.refreshing, active) {
        if (!state.refreshing || !active) pullRefreshing = false
    }
    val showPullProgress = pullRefreshing && state.refreshing
    PullToRefreshBox(isRefreshing = showPullProgress, onRefresh = {
        if (active && state.initialized && !state.refreshing && !pullRefreshing) {
            pullRefreshing = true
            store.dispatch(FontSettingsIntent.Refresh)
        }
    }, state = pullState, modifier = Modifier.fillMaxSize(),
        enabled = active && state.initialized && !state.refreshing,
        indicator = {
            if (showPullProgress || pullState.distanceFraction > 0f) {
                PullToRefreshDefaults.LoadingIndicator(pullState, showPullProgress, Modifier.align(Alignment.TopCenter))
            }
        }) {
        SettingsDetailList(state = rememberSettingsListState(listOf("fonts"))) {
            item(key = "fonts") { FontSettingsSection() }
        }
    }
}

internal enum class FontRowAction { DOWNLOAD, DOWNLOAD_UPDATE, RETRY_DOWNLOAD, CANCEL, APPLY, APPLYING, APPLIED, NONE }

/** A failed update remains retryable without losing the saved revision's Apply action. */
internal fun fontRowAction(state: FontSettingsState, id: String): FontRowAction = when {
    state.downloadingId == id -> FontRowAction.CANCEL
    state.applyingId == id -> FontRowAction.APPLYING
    id !in state.unavailableIds && id in state.errors && (id !in state.readyIds || id in state.updateIds) -> FontRowAction.RETRY_DOWNLOAD
    id in state.updateIds && id !in state.unavailableIds -> FontRowAction.DOWNLOAD_UPDATE
    id in state.readyIds -> {
        val downloaded = state.readyFonts[id]
        if (state.selectedId == id && (downloaded == null || FontCatalog.sameRevision(state.selectedFont, downloaded)))
            FontRowAction.APPLIED else FontRowAction.APPLY
    }
    id !in state.unavailableIds -> FontRowAction.DOWNLOAD
    else -> FontRowAction.NONE
}

private const val DefaultFontPreviewSample = "永和九年，岁在癸丑。ABC 0123"

/** Downloads remain environment-owned; neither a refresh nor a download applies a font. */
@Composable
internal fun FontSettingsSection() {
    val store = koinInject<FontSettingsStore>()
    val loader = koinInject<AppFontLoader>()
    val state by store.state.collectAsState()
    val languageTags = currentFontLanguageTags()
    val active = LocalEviloPageActive.current
    var customPreview by rememberSaveable { mutableStateOf("") }
    val previewSample = customPreview.takeIf { it.isNotBlank() } ?: DefaultFontPreviewSample
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = EviloMotion.componentSpec(),
        label = "font-download-progress",
    )
    LaunchedEffect(store, active) { if (active) store.dispatch(FontSettingsIntent.Refresh) }
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        state.catalogError?.let { error ->
            val message = state.catalogDownloadFailure?.let { fontDownloadDiagnostic(it) }
                ?: stringResource(Res.string.fonts_update_refresh_failed, error)
            SettingsErrorBanner(
                message = message,
                onRetry = { store.dispatch(FontSettingsIntent.Refresh) },
                enabled = active && !state.refreshing,
            )
        }
        state.storageError?.let { error ->
            SettingsErrorBanner(
                message = error,
                onRetry = { store.dispatch(FontSettingsIntent.Refresh) },
                enabled = active && !state.refreshing,
            )
        }
        SettingsDetailGroup {
            OutlinedTextField(
                value = customPreview,
                onValueChange = { customPreview = it.take(120) },
                modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                enabled = active,
                singleLine = true,
                label = { Text(stringResource(Res.string.font_preview_label)) },
                placeholder = { Text(stringResource(Res.string.font_preview_placeholder)) },
                leadingIcon = { Icon(EviloIcons.Font, null) },
                trailingIcon = if (customPreview.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { customPreview = "" },
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Close, stringResource(Res.string.font_preview_reset))
                        }
                    }
                } else null,
                shape = MaterialTheme.shapes.medium,
            )
        }
        SettingsSearchAnchor("fonts.application") {
        EviloSettingsGroup(stringResource(Res.string.goal_settings_font_title)) {
            state.catalog.forEachIndexed { index, font ->
                val text = font.text(languageTags)
                val downloaded = state.readyFonts[font.id]
                val preview = downloaded ?: state.selectedFont.takeIf { it.id == font.id } ?: font
                val ready = font.id in state.readyIds
                val updating = font.id in state.updateIds
                val action = fontRowAction(state, font.id)
                if (index > 0) SettingsDivider()
                SettingsSearchAnchor("font.${font.id}") {
                    Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                Text(if (font.isSystem) stringResource(Res.string.font_system_default) else text.name,
                                    style = MaterialTheme.typography.titleMedium)
                                if (!font.isSystem) Text(stringResource(
                                    if (updating) Res.string.fonts_update_available
                                    else if (ready) Res.string.appearance_font_downloaded_size else Res.string.appearance_font_download_size,
                                    fontSizeLabel(if (updating || !ready) font.size else preview.size)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (updating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FontActionButton(action, state, font.id, store::dispatch)
                        }
                        if (text.author.isNotEmpty()) Text(text.author, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(previewSample, style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = if (ready || state.selectedId == font.id) loader.family(preview) else FontFamily.Default,
                            fontWeight = FontWeight(preview.weight), fontSynthesis = FontSynthesis.None))
                        if (font.id in state.unavailableIds) Text(stringResource(Res.string.fonts_update_removed),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AnimatedVisibility(
                            visible = action == FontRowAction.CANCEL,
                            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                LinearProgressIndicator(progress = { animatedDownloadProgress }, modifier = Modifier.fillMaxWidth())
                                // Only the digits that changed transition; the label never does.
                                crow.evilo.ui.EviloChangingText(
                                    stringResource(Res.string.font_progress, (state.progress * 100).toInt().coerceIn(0, 100)),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                            }
                        }
                        val rowError = state.errors[font.id]
                        AnimatedVisibility(
                            visible = rowError != null,
                            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                        ) {
                            rowError?.let { error ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Text(
                                        state.downloadFailures[font.id]?.let { fontDownloadDiagnostic(it) } ?: error,
                                        Modifier.fillMaxWidth().padding(EviloSpacing.Medium),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                        // Keep the verified saved revision usable while offering a separate update download.
                        if (updating && ready && action != FontRowAction.APPLIED && action != FontRowAction.APPLYING) {
                            val selected = state.selectedId == font.id && FontCatalog.sameRevision(state.selectedFont, preview)
                            FontUpdateApplyAction(
                                selected = selected,
                                enabled = state.initialized && !selected && state.applyingId == null,
                                onApply = { store.dispatch(FontSettingsIntent.Apply(font.id)) },
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
// Page activity never changes button colors; an outgoing page's input is blocked at its root.
internal fun FontActionButton(action: FontRowAction, state: FontSettingsState, id: String,
    dispatch: (FontSettingsIntent) -> Unit) {
    if (action == FontRowAction.NONE) return
    val label = stringResource(when (action) {
        FontRowAction.DOWNLOAD -> Res.string.font_download
        FontRowAction.DOWNLOAD_UPDATE -> Res.string.fonts_update_download
        FontRowAction.RETRY_DOWNLOAD -> Res.string.app_retry
        FontRowAction.CANCEL -> Res.string.home_cancel
        FontRowAction.APPLY -> Res.string.font_apply
        FontRowAction.APPLYING -> Res.string.font_applying
        FontRowAction.APPLIED -> Res.string.font_applied
        FontRowAction.NONE -> return
    })
    val canDownload = state.initialized && state.downloadingId == null
    when (action) {
        FontRowAction.DOWNLOAD, FontRowAction.DOWNLOAD_UPDATE, FontRowAction.RETRY_DOWNLOAD -> Button(
            onClick = { dispatch(FontSettingsIntent.Download(id)) }, enabled = canDownload,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            shape = MaterialTheme.shapes.medium) {
                Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                    Icon(EviloIcons.Download, contentDescription = null, modifier = Modifier.size(EviloLayout.InlineIconSize))
                    Text(label)
                }
            }
        FontRowAction.CANCEL -> OutlinedButton(
            onClick = { dispatch(FontSettingsIntent.CancelDownload(id)) },
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            shape = MaterialTheme.shapes.medium) {
            Icon(EviloIcons.Close, null, Modifier.size(EviloLayout.InlineIconSize))
            Text(label, Modifier.padding(start = EviloSpacing.Small))
        }
        FontRowAction.APPLY, FontRowAction.APPLYING, FontRowAction.APPLIED -> OutlinedButton(
            onClick = { dispatch(FontSettingsIntent.Apply(id)) },
            enabled = state.initialized && state.applyingId == null && action == FontRowAction.APPLY,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            shape = MaterialTheme.shapes.medium) {
            Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize))
            Text(label, Modifier.padding(start = EviloSpacing.Small))
        }
        FontRowAction.NONE -> Unit
    }
}

@Composable
internal fun FontUpdateApplyAction(selected: Boolean, enabled: Boolean, onApply: () -> Unit) {
    TextButton(
        onClick = onApply,
        enabled = enabled,
        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize))
        Text(
            stringResource(if (selected) Res.string.font_applied else Res.string.font_apply),
            Modifier.padding(start = EviloSpacing.Small),
        )
    }
}
