package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.plugin.catalog.SourceAddressStatus
import crow.evilo.plugin.catalog.SourceAddressValidator
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSettingContent
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloStringResource as stringResource

internal fun sourceName(state: PluginHomeState, id: String): String =
    state.catalog.sourceDisplayName(id)

private fun sourceDomain(url: String) = url.substringAfter("://").substringBefore('/').substringBefore('?')

@Composable
internal fun PluginSourcesScreen(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    AnimatedContent(
        targetState = state.catalog.subscriptions.isEmpty(),
        modifier = Modifier.fillMaxSize(),
        label = "plugin-sources-phase",
        transitionSpec = { fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec()) },
    ) { empty ->
        if (empty) {
            Box(Modifier.fillMaxSize().padding(EviloLayout.PagePadding), contentAlignment = Alignment.Center) {
                EviloEmptyState(
                    icon = EviloIcons.Link,
                    title = stringResource(Res.string.source_empty_title),
                    description = stringResource(Res.string.source_description),
                ) {
                    Button(
                        onClick = { dispatch(PluginHomeIntent.ShowAddSource) },
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Add, null, Modifier.size(EviloLayout.InlineIconSize))
                        Text(stringResource(Res.string.source_add_title), Modifier.padding(start = EviloSpacing.Small))
                    }
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
                LazyColumn(
                    Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize(),
                    contentPadding = PaddingValues(padding),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                ) {
                    item(key = "sources-description") {
                        Text(
                            stringResource(Res.string.source_description),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(state.catalog.subscriptions, key = { it.id }) { source ->
                        val displayName = sourceName(state, source.id)
                        val toggleDescription = stringResource(Res.string.source_toggle_for, displayName)
                        val openLabel = stringResource(Res.string.source_open_catalog)
                        Surface(
                            modifier = Modifier.animateItem(
                                fadeInSpec = EviloMotion.componentSpec(),
                                placementSpec = EviloMotion.spatialSpec(),
                                fadeOutSpec = EviloMotion.exitSpec(),
                            ),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()).padding(EviloSpacing.Large),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                ) {
                                    Column(
                                        Modifier.weight(1f)
                                            .clip(MaterialTheme.shapes.medium)
                                            .clickable(
                                                onClickLabel = openLabel,
                                                role = Role.Button,
                                                onClick = { dispatch(PluginHomeIntent.ShowSourceCatalog(source.id)) },
                                            )
                                            .padding(vertical = EviloSpacing.ExtraSmall),
                                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                        ) {
                                            SourceAvatar(displayName)
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    crow.evilo.ui.displayText(displayName),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    sourceDomain(source.url),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        val installedCount = state.catalog.installed.count { it.sourceId == source.id }
                                        val catalogCount = state.catalog.snapshots.firstOrNull { it.subscription.id == source.id }?.catalog?.plugins?.size
                                        Text(
                                            if (catalogCount == null) stringResource(Res.string.source_installed_count, installedCount)
                                            else stringResource(Res.string.source_install_counts, installedCount, catalogCount),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Switch(
                                            source.enabled,
                                            onCheckedChange = { dispatch(PluginHomeIntent.EnableSource(source.id, it)) },
                                            enabled = state.canMutate,
                                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)
                                                .semantics { contentDescription = toggleDescription },
                                        )
                                        IconButton(
                                            onClick = { dispatch(PluginHomeIntent.ShowSourceSettings(source.id)) },
                                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                                        ) {
                                            Icon(EviloIcons.Settings, stringResource(Res.string.source_settings))
                                        }
                                    }
                                }
                                SourceCheckStatus(state, source.id)
                                if (!source.enabled) Text(
                                    stringResource(Res.string.source_disabled),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item(key = "sources-add") {
                        OutlinedButton(
                            onClick = { dispatch(PluginHomeIntent.ShowAddSource) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Add, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.source_add_title), Modifier.padding(start = EviloSpacing.Small))
                        }
                    }
                }
            }
        }
    }
}

internal fun sourceAllowsHttp(url: String): Boolean = url.trim().startsWith("http://")

@Composable
internal fun AddPluginSourceScreen(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    // Keep an unsuccessful draft editable, but never restore the previous subscription into a new form.
    var url by remember { mutableStateOf("") }
    val subscriptions = state.catalog.subscriptions
    val validator = remember(subscriptions) { SourceAddressValidator(subscriptions.map { it.url }) }
    val allowsHttp = sourceAllowsHttp(url)
    val status = remember(url, validator) { validator.status(url, allowHttp = sourceAllowsHttp(url)) }
    val canSubmit = state.canMutate && status == SourceAddressStatus.READY
    val submit: () -> Unit = {
        if (canSubmit) dispatch(PluginHomeIntent.AddSource(url.trim(), allowsHttp))
    }
    val hint = when (status) {
        SourceAddressStatus.EMPTY -> Res.string.source_input_hint
        SourceAddressStatus.INVALID, SourceAddressStatus.NEEDS_HTTP_CONSENT -> Res.string.source_input_invalid
        SourceAddressStatus.CREDENTIALS -> Res.string.source_input_credentials
        SourceAddressStatus.DUPLICATE -> Res.string.source_input_duplicate
        SourceAddressStatus.READY -> Res.string.source_input_ready
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        LazyColumn(
            Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(padding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
        ) {
            item { Text(stringResource(Res.string.source_description), style = MaterialTheme.typography.bodyMedium) }
            item {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.canMutate,
                    singleLine = true,
                    supportingText = { Text(stringResource(hint)) },
                    isError = status != SourceAddressStatus.EMPTY && status != SourceAddressStatus.READY,
                    label = { Text(stringResource(Res.string.source_url)) },
                    leadingIcon = { Icon(EviloIcons.Link, null) },
                    trailingIcon = if (url.isNotEmpty() && state.canMutate) {
                        {
                            IconButton(
                                onClick = { url = "" },
                                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Close, stringResource(Res.string.source_clear_url))
                            }
                        }
                    } else null,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
            }
            if (allowsHttp) item {
                Text(
                    stringResource(Res.string.plugin_http_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                Button(
                    onClick = submit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                    enabled = canSubmit,
                ) {
                    Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize))
                    Text(stringResource(Res.string.source_add), Modifier.padding(start = EviloSpacing.Small))
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun PluginSourceSettingsScreen(state: PluginHomeState, id: String, dispatch: (PluginHomeIntent) -> Unit) {
    val source = state.catalog.subscriptions.firstOrNull { it.id == id } ?: return
    val clipboard = LocalClipboardManager.current
    val toasts = LocalEviloToastState.current
    val copiedMessage = stringResource(Res.string.source_url_copied)
    val snapshot = state.catalog.snapshots.firstOrNull { it.subscription.id == id }
    var checkRequest by rememberSaveable(id) { mutableStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        LazyColumn(
            Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(padding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
        ) {
            item {
                EviloSettingsGroup(sourceName(state, id)) {
                    Surface(
                        Modifier.toggleable(
                            source.enabled,
                            enabled = state.canMutate,
                            role = Role.Switch,
                            onValueChange = { dispatch(PluginHomeIntent.EnableSource(id, it)) },
                        ),
                        color = androidx.compose.ui.graphics.Color.Transparent,
                    ) {
                        EviloSettingContent(
                            EviloIcons.Link,
                            stringResource(if (source.enabled) Res.string.source_enabled else Res.string.source_disabled),
                            stringResource(Res.string.source_toggle_description),
                        ) { Switch(source.enabled, onCheckedChange = null, enabled = state.canMutate) }
                    }
                }
            }
            item {
                EviloSettingsGroup(stringResource(Res.string.plugin_subscription_source)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        SelectionContainer { Text(source.url, style = MaterialTheme.typography.bodyMedium) }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(source.url))
                                toasts.show(copiedMessage)
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Link, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.source_copy_url), Modifier.padding(start = EviloSpacing.Small))
                        }
                        if (source.allowHttp) Text(
                            stringResource(Res.string.plugin_http_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item {
                EviloSettingsGroup(stringResource(Res.string.source_check_updates)) {
                    Column(
                        Modifier.animateContentSize(EviloMotion.componentSpec()).padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        SourceCheckStatus(state, id, detailed = true, requested = checkRequest)
                        snapshot?.let {
                            Text(
                                stringResource(Res.string.source_catalog_updated_at, it.catalog.updatedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = { checkRequest++; dispatch(PluginHomeIntent.RefreshSource(id)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                            enabled = source.enabled && !state.catalog.refreshing,
                        ) {
                            Icon(EviloIcons.Refresh, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.source_check_updates), Modifier.padding(start = EviloSpacing.Small))
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    Text(
                        stringResource(Res.string.source_remove_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { dispatch(PluginHomeIntent.RequestSourceRemoval(id)) },
                        enabled = state.canMutate,
                        modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(EviloIcons.Delete, null, Modifier.size(EviloLayout.InlineIconSize))
                        Text(stringResource(Res.string.source_remove_action), Modifier.padding(start = EviloSpacing.Small))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourceCheckStatus(state: PluginHomeState, id: String, detailed: Boolean = false, showProgress: Boolean = true, requested: Int = 0) {
    val check = state.catalog.sourceChecks[id]
    val snapshot = state.catalog.snapshots.firstOrNull { it.subscription.id == id }
    val checking = rememberMinimumSourceCheck(check?.running == true, id, requested = requested + (check?.requestId ?: 0))
    SourceCheckIndicator(checking && showProgress)
    sourceCheckError(check, snapshot)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error) }
    if (detailed) Text(check?.lastSuccessAt?.let { stringResource(Res.string.source_checked_at, it) }
        ?: stringResource(Res.string.source_never_checked), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
