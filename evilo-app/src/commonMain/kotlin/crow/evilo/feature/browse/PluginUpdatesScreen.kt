package crow.evilo.feature.browse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@OptIn(ExperimentalLayoutApi::class)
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(EviloLayout.PagePadding),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
    ) {
        item(key = "updates-actions") {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = EviloLayout.ContentMaxWidth),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    OutlinedButton(
                        enabled = enabled && !progress.running && !homeState.catalog.refreshing,
                        onClick = { dispatch(PluginHomeIntent.RefreshInstalled) },
                    ) {
                        Icon(EviloIcons.Refresh, null)
                        Text(
                            stringResource(Res.string.plugin_updates_check_all),
                            Modifier.padding(start = EviloSpacing.Small),
                        )
                    }
                    if (state.candidates.isNotEmpty()) {
                        Button(
                            enabled = enabled && !progress.running && !homeState.busy && readyCount > 0,
                            onClick = { store.updateAllApproved() },
                        ) {
                            Text(stringResource(Res.string.plugin_updates_update_all, readyCount))
                        }
                    }
                }

                if (progress.running && progress.total > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                        Text(
                            text = stringResource(
                                Res.string.plugin_updates_progress,
                                (progress.completed + 1).coerceAtMost(progress.total),
                                progress.total,
                                progress.currentPluginName,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        LinearProgressIndicator(
                            progress = { (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (progress.total > 0) {
                    val summaryText = if (progress.failed.isEmpty()) {
                        stringResource(Res.string.plugin_updates_batch_success, progress.succeeded)
                    } else {
                        stringResource(Res.string.plugin_updates_batch_done, progress.succeeded, progress.failed.size)
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (progress.failed.isEmpty()) colors.primary else colors.error,
                    )
                }
            }
        }

        if (state.candidates.isEmpty()) {
            item(key = "updates-empty") {
                Box(Modifier.fillMaxWidth().padding(vertical = EviloSpacing.Large), contentAlignment = Alignment.Center) {
                    EviloEmptyState(
                        icon = EviloIcons.Check,
                        title = stringResource(Res.string.plugin_updates_title),
                        description = stringResource(Res.string.plugin_updates_empty),
                    )
                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginUpdateCard(
    candidate: PluginUpdateCandidate,
    approvedThirdParty: Boolean,
    failureMessage: String?,
    enabled: Boolean,
    onToggleThirdPartyApproval: (Boolean) -> Unit,
    onReviewUpdate: () -> Unit,
    onManage: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().widthIn(max = EviloLayout.ContentMaxWidth),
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
                        text = candidate.pluginName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${candidate.sourceName} · ${stringResource(Res.string.plugin_updates_version_transition, candidate.fromVersion, candidate.toVersion)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (candidate.blocked) {
                    TextButton(enabled = enabled, onClick = onManage) {
                        Text(stringResource(Res.string.browse_manage_installed))
                    }
                } else {
                    Button(enabled = enabled, onClick = onReviewUpdate) {
                        Text(stringResource(Res.string.plugin_updates_update_one))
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
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                        Text(
                            text = stringResource(Res.string.plugin_updates_notes_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Text(text = notes, style = MaterialTheme.typography.bodySmall)
                    }
                }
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
                val shortFingerprint = candidate.signerFingerprint?.take(16).orEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { onToggleThirdPartyApproval(!approvedThirdParty) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    Checkbox(
                        checked = approvedThirdParty,
                        enabled = enabled,
                        onCheckedChange = onToggleThirdPartyApproval,
                    )
                    Text(
                        text = stringResource(Res.string.plugin_updates_approve_third_party, candidate.toVersion, shortFingerprint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                    )
                }
            }

            failureMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodySmall, color = colors.error)
            }
        }
    }
}
