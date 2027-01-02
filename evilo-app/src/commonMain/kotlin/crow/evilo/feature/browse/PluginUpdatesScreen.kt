package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

/** Batch update summary with a dismiss action; long text wraps beside the button. */
@Composable
internal fun PluginUpdatesProgressRow(
    summary: String,
    failed: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        EviloAnimatedText(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) colors.error else colors.primary,
            label = "plugin-updates-summary",
            modifier = Modifier.weight(1f),
        )
        IconButton(
            enabled = enabled,
            onClick = onDismiss,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Close, stringResource(Res.string.home_dismiss))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PluginUpdatesScreen(
    homeState: PluginHomeState,
    dispatch: (PluginHomeIntent) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val store = koinInject<PluginUpdatesStore>()
    val state by store.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val readyCount = state.readyToBatchUpdate.size
    val progress = state.progress
    val pullState = rememberPullToRefreshState()
    val showBanner = state.candidates.isNotEmpty() || progress.total > 0

    PullToRefreshBox(
        isRefreshing = homeState.catalog.refreshing,
        onRefresh = {
            if (enabled && !progress.running && !homeState.catalog.refreshing) {
                dispatch(PluginHomeIntent.RefreshInstalled)
            }
        },
        modifier = modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            if (homeState.catalog.refreshing || pullState.distanceFraction > 0f) {
                PullToRefreshDefaults.LoadingIndicator(pullState, homeState.catalog.refreshing, Modifier.align(Alignment.TopCenter))
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            LazyColumn(
                modifier = Modifier.widthIn(max = EviloLayout.ContentMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(padding),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            ) {
                item(key = "updates-actions") {
                    AnimatedVisibility(
                        visible = showBanner,
                        enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            AnimatedVisibility(
                                visible = state.candidates.isNotEmpty(),
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Button(
                                        enabled = enabled && !progress.running && !homeState.busy && readyCount > 0,
                                        onClick = { store.updateAllApproved() },
                                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                    ) {
                                        Icon(EviloIcons.Download, null, Modifier.size(EviloLayout.InlineIconSize))
                                        Text(
                                            stringResource(Res.string.plugin_updates_update_all, readyCount),
                                            Modifier.padding(start = EviloSpacing.Small),
                                        )
                                    }
                                }
                            }

                            PluginInstallNotice(homeState.connection, homeState.connection.busy)
                            AnimatedVisibility(
                                visible = progress.total > 0,
                                enter = expandVertically(EviloMotion.spatialSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.spatialSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = colors.surfaceContainerLow,
                                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                    ) {
                                        if (progress.running) {
                                            val animatedProgress by animateFloatAsState(
                                                targetValue = (progress.completed.toFloat() / progress.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
                                                animationSpec = EviloMotion.componentSpec(),
                                                label = "plugin-updates-progress",
                                            )
                                            LinearProgressIndicator(
                                                progress = { animatedProgress },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            EviloChangingText(
                                                text = stringResource(
                                                    Res.string.plugin_updates_progress,
                                                    (progress.completed + 1).coerceAtMost(progress.total),
                                                    progress.total,
                                                    progress.currentPluginName,
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        } else {
                                            val summaryText = if (progress.failed.isEmpty()) {
                                                stringResource(Res.string.plugin_updates_batch_success, progress.succeeded)
                                            } else {
                                                stringResource(Res.string.plugin_updates_batch_done, progress.succeeded, progress.failed.size)
                                            }
                                            PluginUpdatesProgressRow(
                                                summary = summaryText,
                                                failed = progress.failed.isNotEmpty(),
                                                enabled = enabled,
                                                onDismiss = { store.dismissProgress() },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.candidates.isEmpty()) {
                    item(key = "updates-empty") {
                        EviloEmptyState(
                            icon = EviloIcons.Check,
                            title = stringResource(Res.string.plugin_updates_title),
                            description = stringResource(Res.string.plugin_updates_empty),
                            action = {
                                FilledTonalButton(
                                    enabled = enabled && !progress.running && !homeState.catalog.refreshing,
                                    onClick = { dispatch(PluginHomeIntent.RefreshInstalled) },
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) {
                                    Icon(EviloIcons.Refresh, null, Modifier.size(EviloLayout.InlineIconSize))
                                    Text(
                                        stringResource(Res.string.plugin_updates_check_all),
                                        Modifier.padding(start = EviloSpacing.Small),
                                    )
                                }
                            },
                        )
                    }
                } else {
                    items(state.candidates, key = { it.installationKey }) { candidate ->
                        val approved = state.approvedThirdParty[candidate.installationKey] == candidate.recommended.versionCode
                        val failureMessage = progress.failed[candidate.installationKey]
                        PluginUpdateCard(
                            candidate = candidate,
                            approvedThirdParty = approved,
                            failureMessage = failureMessage,
                            enabled = enabled && !progress.running && !homeState.busy,
                            modifier = Modifier.animateItem(),
                            onToggleThirdPartyApproval = { checked ->
                                store.setThirdPartyApproval(candidate.installationKey, candidate.recommended.versionCode, checked)
                            },
                            onReviewUpdate = {
                                dispatch(PluginHomeIntent.ReviewRelease(candidate.installationKey, candidate.recommended.versionCode))
                            },
                            onManage = {
                                dispatch(PluginHomeIntent.ManagePlugin(candidate.installationKey, rememberSourceOnOpen = false))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginReleaseNotes(
    notes: String,
    installationKey: String,
    versionCode: Long,
    enabled: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    var notesExpanded by rememberSaveable(installationKey, versionCode) { mutableStateOf(false) }
    var notesOverflow by remember(notes) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (notesExpanded) 180f else 0f,
        animationSpec = EviloMotion.componentSpec(),
        label = "update-notes-chevron",
    )
    val expandable = notesOverflow || notesExpanded
    val expandLabel = stringResource(
        if (notesExpanded) Res.string.plugin_updates_notes_collapse_action
        else Res.string.plugin_updates_notes_expand_action,
    )
    val stateText = stringResource(
        if (notesExpanded) Res.string.plugin_updates_notes_expanded
        else Res.string.plugin_updates_notes_collapsed,
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(EviloMotion.componentSpec())
            .then(
                if (expandable) {
                    Modifier
                        .clickable(enabled = enabled, onClickLabel = expandLabel, role = Role.Button) {
                            notesExpanded = !notesExpanded
                        }
                        .semantics { stateDescription = stateText }
                } else {
                    Modifier
                },
            ),
    ) {
        Column(Modifier.padding(EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.plugin_updates_notes_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                if (expandable) {
                    Icon(
                        EviloIcons.Down,
                        stringResource(
                            if (notesExpanded) Res.string.search_history_collapse
                            else Res.string.search_history_expand,
                        ),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(EviloLayout.InlineIconSize)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }
            Text(
                text = notes,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (notesExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout ->
                    if (!notesExpanded) notesOverflow = layout.hasVisualOverflow
                },
            )
        }
    }
}

@Composable
internal fun PluginApprovalRow(
    version: String,
    fingerprint: String,
    approved: Boolean,
    enabled: Boolean,
    onApprovedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = approved,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onApprovedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        Checkbox(checked = approved, enabled = enabled, onCheckedChange = null)
        Text(
            text = stringResource(Res.string.plugin_updates_approve_third_party, version, fingerprint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginUpdateCard(
    candidate: PluginUpdateCandidate,
    approvedThirdParty: Boolean,
    failureMessage: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onToggleThirdPartyApproval: (Boolean) -> Unit,
    onReviewUpdate: () -> Unit,
    onManage: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = crow.evilo.ui.displayText(candidate.pluginName),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${crow.evilo.ui.displayText(candidate.sourceName)} · ${stringResource(Res.string.plugin_updates_version_transition, candidate.fromVersion, candidate.toVersion)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (candidate.blocked) {
                    TextButton(
                        enabled = enabled,
                        onClick = onManage,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Info, null, Modifier.size(EviloLayout.InlineIconSize))
                        Text(stringResource(Res.string.more_installed), Modifier.padding(start = EviloSpacing.Small))
                    }
                } else {
                    Button(
                        enabled = enabled,
                        onClick = onReviewUpdate,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Download, null, Modifier.size(EviloLayout.InlineIconSize))
                        Text(
                            stringResource(Res.string.plugin_updates_update_one),
                            Modifier.padding(start = EviloSpacing.Small),
                        )
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                PluginBadge(
                    text = stringResource(
                        if (candidate.officialSigner) Res.string.plugin_signer_official else Res.string.plugin_signer_third_party,
                    ),
                    success = candidate.officialSigner,
                    warning = !candidate.officialSigner,
                )
                Text(
                    text = stringResource(Res.string.plugin_published_at, candidate.publishedAt.substringBefore('T')),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }

            candidate.releaseNotes?.let { notes ->
                PluginReleaseNotes(
                    notes = notes,
                    installationKey = candidate.installationKey,
                    versionCode = candidate.recommended.versionCode,
                    enabled = enabled,
                )
            }

            val block = candidate.block
            if (candidate.publisherChanged) {
                Text(
                    text = stringResource(Res.string.plugin_updates_blocked_publisher),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            } else if (block != null) {
                Text(
                    text = pluginBlockLabel(block) ?: block.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            } else if (!candidate.officialSigner) {
                PluginApprovalRow(
                    version = candidate.toVersion,
                    fingerprint = candidate.signerFingerprint?.take(16).orEmpty(),
                    approved = approvedThirdParty,
                    enabled = enabled,
                    onApprovedChange = onToggleThirdPartyApproval,
                )
            }

            failureMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodySmall, color = colors.error)
            }
        }
    }
}
