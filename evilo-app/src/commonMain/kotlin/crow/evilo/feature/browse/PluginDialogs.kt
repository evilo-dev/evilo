package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import crow.evilo.app.resources.*
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.fingerprint
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun PluginReleaseReviewDialog(entry: PluginEntry, release: PluginRelease, busy: Boolean, blocked: String?,
    openAfterInstall: Boolean, sharedPluginData: Boolean, onDismiss: () -> Unit, onApprove: (Boolean) -> Unit,
    targetKind: crow.evilo.model.MediaKind? = null) {
    val installed = entry.installation
    val update = installed != null && release.versionCode > installed.release.versionCode
    val official = entry.releases.firstOrNull { it.release == release }?.officialSigner == true
    var publisherApproved by remember(entry.key, release) { mutableStateOf(false) }
    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(when {
            update -> Res.string.plugin_update_title
            installed != null -> Res.string.plugin_review_title
            else -> Res.string.plugin_install_title
        }, entry.plugin.name),
        icon = EviloIcons.Shield,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.home_cancel), onClick = onDismiss,
                enabled = !busy, primary = false)
            EviloDialogButton(text = stringResource(when {
                openAfterInstall && update -> Res.string.plugin_accept_update_browse
                openAfterInstall -> Res.string.plugin_accept_install_browse
                update -> Res.string.plugin_accept_update
                installed != null && release.versionCode < installed.release.versionCode -> Res.string.plugin_accept_downgrade
                installed != null -> Res.string.plugin_accept_reinstall
                else -> Res.string.plugin_accept_install
            }), onClick = { onApprove(publisherApproved) },
                enabled = !busy && blocked == null && (official || publisherApproved))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
            Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                Icon(EviloIcons.Add, null)
                PluginBadge(stringResource(Res.string.plugin_version, release.version))
                if (targetKind != null) PluginBadge(mediaKindLabel(targetKind))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                Icon(EviloIcons.Link, null)
                Text(stringResource(Res.string.plugin_subscription_source), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface)
            }
            SelectionContainer { Text(entry.listing?.snapshot?.subscription?.url ?: installed?.sourceUrl.orEmpty(),
                style = MaterialTheme.typography.bodySmall) }
            PluginSigningText(release, official)
            if (!official) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .heightIn(min = EviloLayout.MinimumTouchTarget)
                    .toggleable(
                        value = publisherApproved,
                        enabled = !busy,
                        role = Role.Checkbox,
                        onValueChange = { publisherApproved = it },
                    )
                    .padding(vertical = EviloSpacing.ExtraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Checkbox(publisherApproved, onCheckedChange = null, enabled = !busy)
                Text(
                    stringResource(Res.string.plugin_publisher_accept),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(stringResource(Res.string.plugin_install_permission_summary), style = MaterialTheme.typography.bodyMedium)
            if (entry.allowHttp) Text(stringResource(Res.string.plugin_http_warning), color = MaterialTheme.colorScheme.error)
            if (sharedPluginData) Text(stringResource(Res.string.plugin_shared_publisher_data), style = MaterialTheme.typography.bodySmall)
            DialogBusyProgress(busy)
            blocked?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun PluginSigningText(release: PluginRelease, official: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Text(stringResource(if (official) Res.string.plugin_signer_official else Res.string.plugin_signer_third_party),
            style = MaterialTheme.typography.titleSmall)
        release.signing?.let { signing -> SelectionContainer {
            Text(stringResource(Res.string.plugin_signer_fingerprint, signing.fingerprint()), style = MaterialTheme.typography.bodySmall)
        } }
        if (!official) Text(stringResource(Res.string.plugin_publisher_warning), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun SourceRemovalDialog(name: String, installations: Int, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.source_remove_title),
        icon = EviloIcons.Delete,
        tone = EviloDialogTone.DANGER,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.home_cancel), onClick = onDismiss,
                enabled = !busy, primary = false)
            EviloDialogButton(stringResource(Res.string.source_remove_action), onClick = onConfirm,
                enabled = !busy, danger = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            Text(stringResource(Res.string.source_remove_count_description, name, installations))
            DialogBusyProgress(busy)
        }
    }
}
@Composable
internal fun PluginUninstallDialog(name: String, source: String, otherInstallations: Int, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.plugin_uninstall_title, name),
        icon = EviloIcons.Delete,
        tone = EviloDialogTone.DANGER,
        dismissEnabled = !busy,
        actions = {
            EviloDialogButton(stringResource(Res.string.home_cancel), onClick = onDismiss,
                enabled = !busy, primary = false)
            EviloDialogButton(stringResource(Res.string.plugin_uninstall), onClick = onConfirm,
                enabled = !busy, danger = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
            Text(stringResource(Res.string.plugin_uninstall_source_description, source, otherInstallations))
            DialogBusyProgress(busy)
        }
    }
}
@Composable
private fun DialogBusyProgress(busy: Boolean) {
    AnimatedVisibility(
        visible = busy,
        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
