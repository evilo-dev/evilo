package crow.evilo.feature.browse

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.app.EviloImages
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.resources.*
import crow.evilo.feature.reader.ImageFailure
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloImageErrorDetails
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

@Suppress("DEPRECATION")
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PluginDetailScreen(state: PluginHomeState, entry: PluginEntry, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val toasts = LocalEviloToastState.current
    val idCopied = stringResource(Res.string.plugin_id_copied)
    val urlCopied = stringResource(Res.string.source_url_copied)
    val plugin = entry.plugin
    val installed = entry.installation
    val copies = remember(state.entries, plugin.id) { state.entries.values.filter { it.plugin.id == plugin.id } }
    var versionCode by rememberSaveable(entry.key) { mutableStateOf(entry.recommended?.versionCode ?: entry.releases.firstOrNull()?.release?.versionCode ?: installed?.release?.versionCode) }
    var changedSelection by rememberSaveable(entry.key) { mutableStateOf(false) }
    var iconAttempt by remember(entry.key) { mutableStateOf(0) }
    var iconFailure by remember(entry.key) { mutableStateOf<ImageFailure?>(null) }
    var showIconError by remember(entry.key) { mutableStateOf(false) }
    LaunchedEffect(entry.releases, entry.recommended) {
        if (!changedSelection || entry.releases.none { it.release.versionCode == versionCode })
            versionCode = entry.recommended?.versionCode ?: entry.releases.firstOrNull()?.release?.versionCode ?: installed?.release?.versionCode
    }
    val choice = entry.releases.firstOrNull { it.release.versionCode == versionCode }
    val release = choice?.release
    val sameRelease = release != null && installed != null && installed.release == release && installed.approvedManifestSha256 != null
    val canBrowse = installed != null && entry.openBlock == null
    val source = state.catalog.subscriptions.firstOrNull { it.id == entry.sourceId }
    val blocked = pluginBlockLabel(choice?.block) ?: choice?.blocked
    val canInstall = release != null && choice.blocked == null && choice.block == null && !sameRelease && state.canMutate
    var checkRequest by remember(entry.sourceId) { mutableStateOf(0) }
    var refreshRequested by remember(entry.sourceId) { mutableStateOf(false) }
    val check = state.catalog.sourceChecks[entry.sourceId]
    val checking = rememberMinimumSourceCheck(check?.running == true, entry.sourceId,
        requested = checkRequest + (check?.requestId ?: 0))
    val pullState = rememberPullToRefreshState()
    val pageActive = LocalEviloPageActive.current
    LaunchedEffect(checking, checkRequest) {
        if (!checking) refreshRequested = false
    }
    val canRefresh = source?.enabled == true && !state.catalog.refreshing && !checking && !refreshRequested && pageActive
    Column(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = checking, onRefresh = {
            if (canRefresh && !refreshRequested) {
                // Close the gesture callback immediately, before recomposition observes busy.
                refreshRequested = true
                checkRequest++
                dispatch(PluginHomeIntent.RefreshSource(entry.sourceId))
            }
        }, state = pullState, enabled = canRefresh, modifier = Modifier.weight(1f).fillMaxWidth(),
            indicator = {
                if (checking || pullState.distanceFraction > 0f) {
                    PullToRefreshDefaults.LoadingIndicator(pullState, checking, Modifier.align(Alignment.TopCenter))
                }
            }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxSize().selectableGroup(),
            contentPadding = PaddingValues(EviloLayout.PagePadding)) {
            item(key = "identity") {
                EviloSettingsGroup(stringResource(Res.string.plugin_details), Modifier.padding(bottom = EviloSpacing.Large)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalAlignment = Alignment.CenterVertically) {
                            PluginAvatar(plugin.name, plugin.iconUrl, entry.allowHttp, images, iconAttempt) { iconFailure = it }
                            SelectionContainer(Modifier.weight(1f)) {
                                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    Text(crow.evilo.ui.displayText(plugin.name), style = MaterialTheme.typography.titleLarge)
                                    PluginMetadata(stringResource(Res.string.plugin_authors, plugin.authors.joinToString { it.name }), EviloIcons.Info)
                                }
                            }
                        }
                        if (iconFailure != null) TextButton(
                            onClick = { showIconError = true },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Image, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.image_icon_details), Modifier.padding(start = EviloSpacing.Small))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            PluginRegionBadge(plugin.overseas)
                            if (plugin.nsfw || state.catalog.isPluginNsfw(plugin.id)) PluginBadge(stringResource(Res.string.plugin_nsfw), warning = true)
                            plugin.kinds.forEach { PluginBadge(mediaKindLabel(it)) }
                            plugin.languages.forEach { PluginBadge(it) }
                            if (installed != null) PluginBadge(stringResource(Res.string.home_filter_installed), success = true)
                        }
                    }
                }
            }
            item(key = "description") {
                EviloSettingsGroup(stringResource(Res.string.plugin_description_heading), Modifier.padding(bottom = EviloSpacing.Large)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        SelectionContainer {
                            Text(crow.evilo.ui.displayText(plugin.description), style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            SelectionContainer(Modifier.weight(1f)) {
                                PluginMetadata(stringResource(Res.string.plugin_package, plugin.id), EviloIcons.Book)
                            }
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(plugin.id))
                                    toasts.show(idCopied)
                                },
                                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Copy, null, Modifier.size(EviloLayout.InlineIconSize))
                                Text(stringResource(Res.string.plugin_copy_id), Modifier.padding(start = EviloSpacing.Small))
                            }
                        }
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                                PluginMetadata(stringResource(Res.string.plugin_created, plugin.createdAt.substringBefore('T')), EviloIcons.Info)
                                PluginMetadata(stringResource(Res.string.plugin_updated, plugin.updatedAt.substringBefore('T')), EviloIcons.Refresh)
                            }
                        }
                    }
                }
            }
            item(key = "installation") {
                EviloSettingsGroup(stringResource(Res.string.plugin_installation), Modifier.padding(bottom = EviloSpacing.Large)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        if (installed == null) PluginBadge(stringResource(Res.string.plugin_not_installed))
                        installed?.let {
                            PluginBadge(stringResource(Res.string.plugin_installed_version, it.release.version), success = true)
                            SelectionContainer {
                                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    PluginMetadata(stringResource(Res.string.plugin_installed_at, it.installedAt.substringBefore('T')), EviloIcons.Info)
                                    PluginMetadata(stringResource(Res.string.plugin_published_at, it.release.publishedAt.substringBefore('T')), EviloIcons.Info)
                                }
                            }
                        }
                        val sourceUrl = (source?.url ?: installed?.sourceUrl).orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                            SourceAvatar(sourceName(state, entry.sourceId))
                            SelectionContainer(Modifier.weight(1f)) {
                                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    Text(crow.evilo.ui.displayText(sourceName(state, entry.sourceId)), style = MaterialTheme.typography.titleSmall)
                                    PluginMetadata(sourceUrl)
                                }
                            }
                        }
                        if (sourceUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(sourceUrl))
                                    toasts.show(urlCopied)
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Link, null, Modifier.size(EviloLayout.InlineIconSize))
                                Text(stringResource(Res.string.source_copy_url), Modifier.padding(start = EviloSpacing.Small))
                            }
                        }
                        pluginBlockLabel(entry.openBlock)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                        SourceCheckStatus(state, entry.sourceId, detailed = true, showProgress = false)
                        Text(stringResource(if (source?.enabled == true) Res.string.plugin_detail_refresh_hint
                            else Res.string.source_disabled_catalog), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (copies.size > 1) item(key = "copies") {
                EviloSettingsGroup(stringResource(Res.string.plugin_source_copies), Modifier.padding(bottom = EviloSpacing.Large)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                        Text(stringResource(Res.string.plugin_source_copy_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        copies.sortedBy { copy -> state.catalog.subscriptions.indexOfFirst { it.id == copy.sourceId }.takeIf { it >= 0 } ?: Int.MAX_VALUE }.forEachIndexed { index, copy ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            PluginSourceCopy(state, copy, dispatch)
                        }
                    }
                }
            }
            if (entry.releases.isNotEmpty()) item(key = "versions-heading") {
                Column(Modifier.padding(bottom = EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Text(stringResource(Res.string.plugin_versions), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.plugin_versions_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Keep each release lazy while giving it an independent full-width card.
            items(entry.releases, key = { option -> "release:${option.release.versionCode}" }) { option ->
                val selected = option.release.versionCode == versionCode
                val selectable = (option.block == null && option.blocked == null) || option.release == installed?.release
                Surface(modifier = Modifier.fillMaxWidth().padding(bottom = EviloSpacing.Medium)
                        .heightIn(min = EviloLayout.MinimumTouchTarget)
                        .selectable(selected, enabled = selectable && state.canMutate, role = Role.RadioButton,
                            onClick = { versionCode = option.release.versionCode; changedSelection = true })
                        .animateContentSize(EviloMotion.componentSpec()),
                    shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(EviloLayout.BorderWidth,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        Text(stringResource(Res.string.plugin_version, option.release.version),
                            style = MaterialTheme.typography.titleSmall)
                        PluginMetadata(stringResource(Res.string.plugin_published_at, option.release.publishedAt.substringBefore('T')))
                        if (selected || option.release == installed?.release || option.release == entry.recommended) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                if (option.release == installed?.release) PluginBadge(stringResource(Res.string.home_filter_installed), success = true)
                                if (option.release == entry.recommended) PluginBadge(stringResource(Res.string.plugin_recommended_release))
                                if (selected) PluginBadge(stringResource(Res.string.plugin_version_selected))
                            }
                        }
                        (pluginBlockLabel(option.block) ?: option.blocked)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // Paint the whole system-bottom area before insetting the bounded controls.
        // Home consumes horizontal insets only for this page and owns IME padding once.
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)),
                contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxWidth()
                .animateContentSize(EviloMotion.componentSpec()).padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                val installing = state.connection.installationKey == entry.key && state.connection.busy
                PluginInstallNotice(state.connection, installing)
                var showLoadDiagnostics by remember(entry.key) { mutableStateOf(false) }
                if (!installing && LocalAppDiagnostics.current && state.connection.installationKey == entry.key && state.connection.loadTimings.isNotEmpty()) {
                    TextButton(
                        onClick = { showLoadDiagnostics = true },
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) { Text(stringResource(Res.string.plugin_debug_timings)) }
                    if (showLoadDiagnostics) PluginLoadDiagnosticsDialog(state.connection.loadTimings) { showLoadDiagnostics = false }
                }
                if (!canBrowse && blocked != null) Text(blocked, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                val reviewRelease = release?.takeIf { !sameRelease && source?.enabled == true }
                val primary: @Composable (Modifier) -> Unit = { modifier ->
                    when {
                        source?.enabled == false -> Button(onClick = { dispatch(PluginHomeIntent.EnableSource(entry.sourceId, true)) },
                            modifier = modifier, enabled = state.canMutate) { Text(stringResource(Res.string.source_enable)) }
                        canBrowse -> Button(onClick = { dispatch(PluginHomeIntent.OpenPlugin(entry.key,
                            rememberSource = (state.page as? HomePage.PluginDetail)?.rememberSourceOnOpen ?: false)) },
                            modifier = modifier, enabled = state.canMutate) {
                            Icon(EviloIcons.Book, null, Modifier.padding(end = EviloSpacing.Small).size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.plugin_browse))
                        }
                        reviewRelease != null -> Button(onClick = { dispatch(PluginHomeIntent.ReviewRelease(entry.key, reviewRelease.versionCode)) },
                            modifier = modifier, enabled = canInstall) {
                            Icon(EviloIcons.Add, null, Modifier.padding(end = EviloSpacing.Small).size(EviloLayout.InlineIconSize))
                            Text(releaseActionLabel(entry, reviewRelease))
                        }
                    }
                }
                val hasPrimary = source?.enabled == false || canBrowse || reviewRelease != null
                val secondary: @Composable (Modifier) -> Unit = { modifier ->
                    when {
                        installed != null -> OutlinedButton(onClick = { dispatch(PluginHomeIntent.RequestUninstall(entry.key)) },
                            enabled = state.canMutate, modifier = modifier,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Icon(EviloIcons.Close, null, Modifier.padding(end = EviloSpacing.Small).size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.plugin_uninstall))
                        }
                        reviewRelease != null -> OutlinedButton(onClick = {
                            dispatch(PluginHomeIntent.ReviewRelease(entry.key, reviewRelease.versionCode, openAfterInstall = true))
                        }, modifier = modifier, enabled = canInstall) { Text(stringResource(Res.string.plugin_install_browse)) }
                    }
                }
                val hasSecondary = installed != null || reviewRelease != null
                val actions = mutableListOf<@Composable (Modifier) -> Unit>()
                if (!installing && canBrowse && reviewRelease != null) actions.add { modifier ->
                    OutlinedButton(onClick = { dispatch(PluginHomeIntent.ReviewRelease(entry.key, reviewRelease.versionCode)) },
                        modifier = modifier, enabled = canInstall) {
                        Icon(EviloIcons.Add, null, Modifier.padding(end = EviloSpacing.Small).size(EviloLayout.InlineIconSize))
                        Text(releaseActionLabel(entry, reviewRelease))
                    }
                }
                if (hasSecondary && !installing) actions.add(secondary)
                if (state.connection.busy) actions.add { modifier ->
                    OutlinedButton(onClick = { dispatch(PluginHomeIntent.ClosePlugin) }, modifier = modifier) {
                        Text(stringResource(Res.string.home_cancel))
                    }
                }
                // Keep the primary Browse/Install action at the trailing edge.
                if (hasPrimary && !installing) actions.add(primary)
                // One width rule for all actions, including updates and cancellation.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gapWidth = EviloSpacing.Small * (actions.size - 1).coerceAtLeast(0)
                    val horizontal = actions.size > 1 && (maxWidth - gapWidth) / LocalDensity.current.fontScale >=
                        EviloLayout.MediaCardMinWidth * actions.size
                    if (horizontal) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            actions.forEach { action -> action(Modifier.weight(1f).fillMaxHeight().heightIn(min = EviloLayout.MinimumTouchTarget)) }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            actions.forEach { action -> action(Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)) }
                        }
                    }
                }
            }
            }
        }
    }
    iconFailure?.takeIf { showIconError }?.let { failure -> EviloImageErrorDetails(failure, onDismiss = { showIconError = false }, onRetry = { iconAttempt++ }) }
}

@Composable
private fun PluginMetadata(text: String, icon: ImageVector? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PluginSourceCopy(state: PluginHomeState, entry: PluginEntry, dispatch: (PluginHomeIntent) -> Unit) {
    val installed = entry.installation
    val preferred = preferredInstallationKey(state.catalog, entry.plugin.id) == entry.key
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            SourceAvatar(sourceName(state, entry.sourceId))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Text(crow.evilo.ui.displayText(sourceName(state, entry.sourceId)), style = MaterialTheme.typography.titleSmall)
                PluginBadge(if (installed == null) stringResource(Res.string.plugin_not_installed)
                    else stringResource(Res.string.plugin_installed_version, installed.release.version), success = installed != null)
                if (preferred && installed != null) PluginBadge(stringResource(Res.string.plugin_primary_source))
            }
            if ((state.page as? HomePage.PluginDetail)?.key != entry.key) IconButton(
                onClick = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) },
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.ChevronRight, stringResource(Res.string.plugin_view_source_copy))
            }
        }
        SelectionContainer { PluginMetadata(state.catalog.subscriptions.firstOrNull { it.id == entry.sourceId }?.url ?: installed?.sourceUrl.orEmpty()) }
        pluginBlockLabel(entry.openBlock)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (installed != null && !preferred) OutlinedButton(onClick = { dispatch(PluginHomeIntent.SelectPreferredInstallation(entry.key)) },
            enabled = state.canMutate && copyCanOpen(state, entry), modifier = Modifier.fillMaxWidth()
                .heightIn(min = EviloLayout.MinimumTouchTarget)) {
            Icon(EviloIcons.Check, null, Modifier.padding(end = EviloSpacing.Small).size(EviloLayout.InlineIconSize))
            Text(stringResource(Res.string.plugin_use_source))
        }
        if ((state.page as? HomePage.PluginDetail)?.key != entry.key) TextButton(
            onClick = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
        ) {
            Text(stringResource(Res.string.plugin_view_source_copy))
        }
    }
}

@Composable
internal fun ChoosePluginSourceScreen(state: PluginHomeState, id: String, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit) {
    val copies = state.entries.values.filter { it.installation?.plugin?.id == id }
        .sortedBy { copy -> state.catalog.subscriptions.indexOfFirst { it.id == copy.sourceId }.takeIf { it >= 0 } ?: Int.MAX_VALUE }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        LazyColumn(
            Modifier.widthIn(max = EviloLayout.ReaderMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(padding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
        ) {
            item { Text(stringResource(Res.string.plugin_choose_source_description), style = MaterialTheme.typography.bodyMedium) }
            items(copies, key = { it.key }) { copy ->
                EviloSettingsGroup(sourceName(state, copy.sourceId)) {
                    Column(Modifier.padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
                            PluginAvatar(copy.plugin.name, copy.plugin.iconUrl, copy.allowHttp, images)
                            Text(crow.evilo.ui.displayText(copy.plugin.name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        }
                        PluginMetadata(stringResource(Res.string.plugin_installed_version, checkNotNull(copy.installation).release.version))
                        PluginSourceCopy(state, copy, dispatch)
                        if (preferredInstallationKey(state.catalog, id) == copy.key) Button(
                            onClick = { dispatch(PluginHomeIntent.SelectPreferredInstallation(copy.key)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget),
                            enabled = state.canMutate && copyCanOpen(state, copy),
                        ) { Text(stringResource(Res.string.plugin_use_source)) }
                    }
                }
            }
        }
    }
}

private fun copyCanOpen(state: PluginHomeState, entry: PluginEntry): Boolean {
    return entry.installation != null && entry.openBlock == null &&
        state.catalog.subscriptions.any { it.id == entry.sourceId && it.enabled }
}
