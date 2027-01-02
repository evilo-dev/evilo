package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.PluginLoadTiming
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.delay
import crow.evilo.ui.eviloStringResource as stringResource

internal fun formatPluginLoadDiagnostics(title: String, lines: List<String>, totalLine: String? = null): String =
    buildList {
        if (title.isNotBlank()) add(title)
        addAll(lines)
        if (!totalLine.isNullOrBlank()) add(totalLine)
    }.joinToString("\n")

@Composable
private fun rememberRunningTimingMs(timings: List<PluginLoadTiming>): Long {
    val current = timings.lastOrNull() ?: return 0L
    var runningMs by remember(current) { mutableStateOf(current.started.elapsedNow().inWholeMilliseconds) }
    LaunchedEffect(current) {
        if (current.finishedAtMs == null) {
            while (true) {
                runningMs = current.started.elapsedNow().inWholeMilliseconds
                delay(100)
            }
        }
    }
    return runningMs
}

@Composable
internal fun PluginLoadDiagnostics(
    timings: List<PluginLoadTiming>,
    showHeading: Boolean = true,
    runningMs: Long = rememberRunningTimingMs(timings),
) {
    if (!LocalAppDiagnostics.current || timings.isEmpty()) return
    val current = timings.last()
    val tabularBodySmall = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        if (showHeading) {
            Text(stringResource(Res.string.plugin_debug_timings), style = MaterialTheme.typography.titleSmall)
        }
        timings.forEach { timing ->
            val elapsed = timing.finishedAtMs?.minus(timing.startedAtMs) ?: runningMs
            Text(stringResource(Res.string.plugin_debug_timing, pluginDebugPhaseLabel(timing.phase), elapsed),
                style = tabularBodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        current.finishedAtMs?.let {
            Text(stringResource(Res.string.plugin_debug_total, it), style = tabularBodySmall)
        }
        Text(stringResource(Res.string.plugin_debug_timing_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun PluginLoadDiagnosticsDialog(timings: List<PluginLoadTiming>, onDismiss: () -> Unit) {
    if (!LocalAppDiagnostics.current) return
    val clipboard = LocalClipboardManager.current
    val toasts = LocalEviloToastState.current
    val title = stringResource(Res.string.plugin_debug_timings)
    val copiedMessage = stringResource(Res.string.plugin_debug_copied)
    val runningMs = rememberRunningTimingMs(timings)
    val timingLines = timings.map { timing ->
        val elapsed = timing.finishedAtMs?.minus(timing.startedAtMs) ?: runningMs
        stringResource(Res.string.plugin_debug_timing, pluginDebugPhaseLabel(timing.phase), elapsed)
    }
    val totalLine = timings.lastOrNull()?.finishedAtMs?.let { stringResource(Res.string.plugin_debug_total, it) }
    EviloDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = EviloIcons.Info,
        actions = {
            if (timings.isNotEmpty()) EviloDialogButton(
                text = stringResource(Res.string.plugin_debug_copy),
                primary = false,
                onClick = {
                    val report = formatPluginLoadDiagnostics(title, timingLines, totalLine)
                    clipboard.setText(AnnotatedString(report))
                    toasts.show(copiedMessage)
                },
            )
            EviloDialogButton(stringResource(Res.string.home_dismiss), onClick = onDismiss)
        },
    ) {
        SelectionContainer {
            Column {
                PluginLoadDiagnostics(timings, showHeading = false, runningMs = runningMs)
            }
        }
    }
}
