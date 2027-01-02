package crow.evilo.feature.browse

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import crow.evilo.app.PluginConnectionState
import crow.evilo.app.PluginLoadPhase
import crow.evilo.app.resources.*
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.feature.downloads.formatDownloadBytes
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloMotionScale
import crow.evilo.ui.LocalEviloMotionSettings
import crow.evilo.ui.eviloStringResource as stringResource

/** Retain the last observation during the exit instead of flashing the preparation label. */
@Composable
internal fun PluginInstallNotice(connection: PluginConnectionState, visible: Boolean) {
    var last by remember { mutableStateOf<PluginConnectionState?>(null) }
    if (visible) SideEffect { last = connection }
    EviloBarTransition(visible) {
        (if (visible) connection else last)?.let { PluginInstallProgress(it) }
    }
}

/** A measured transfer is just one phase. A cache hit never pretends to be a download. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PluginInstallProgress(connection: PluginConnectionState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (icon, label) = when (connection.phase) {
        PluginLoadPhase.DOWNLOADING_ARTIFACT -> EviloIcons.Download to Res.string.plugin_transfer_downloading
        PluginLoadPhase.VERIFYING_PACKAGE, PluginLoadPhase.INITIALIZING_RUNTIME -> EviloIcons.Shield to Res.string.plugin_transfer_verifying
        PluginLoadPhase.NEGOTIATING -> EviloIcons.Link to Res.string.plugin_transfer_starting
        PluginLoadPhase.RECORDING_INSTALLATION -> EviloIcons.Save to Res.string.plugin_installing
        else -> EviloIcons.Folder to Res.string.plugin_transfer_preparing
    }
    val transfer = connection.transfer
    val fraction = transfer?.fraction
    Column(modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            EviloAnimatedIcon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
            EviloAnimatedText(stringResource(label), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 2)
            if (fraction != null) Text(stringResource(Res.string.image_transfer_percent,
                (transfer.receivedBytes * 100 / checkNotNull(transfer.totalBytes)).toInt()),
                style = MaterialTheme.typography.titleSmall, color = colors.primary)
        }
        if (transfer != null) key(connection.installationKey) {
            if (fraction != null) {
                val shown by animateFloatAsState(fraction, EviloMotion.componentSpec(), label = "package-download")
                val width = with(LocalDensity.current) { 6.dp.toPx() }
                val stroke = remember(width) { Stroke(width, cap = StrokeCap.Round) }
                val scale = LocalEviloMotionScale.current
                val system = rememberCoroutineScope().coroutineContext[MotionDurationScale]
                val still = scale <= 0f || system?.scaleFactor == 0f || LocalEviloMotionSettings.current.panel == PanelTransitionStyle.NONE
                LinearWavyProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth().height(12.dp),
                    stroke = stroke, trackStroke = stroke, trackColor = colors.surfaceContainerHighest,
                    waveSpeed = if (still) 0.dp else 24.dp / scale, wavelength = 24.dp)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                val size = formatDownloadBytes(transfer.receivedBytes)
                Text(if (fraction != null) "$size / ${formatDownloadBytes(checkNotNull(transfer.totalBytes))}"
                    else stringResource(Res.string.plugin_transfer_received, size),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                transfer.bytesPerSecond?.let { speed ->
                    Text(stringResource(Res.string.plugin_transfer_speed, formatDownloadBytes(speed)),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}
