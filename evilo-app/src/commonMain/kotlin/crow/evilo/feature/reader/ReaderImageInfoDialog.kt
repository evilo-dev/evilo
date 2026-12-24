package crow.evilo.feature.reader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import coil3.request.ImageRequest
import crow.evilo.app.*
import crow.evilo.app.resources.*
import crow.evilo.ui.*
import org.jetbrains.compose.resources.stringResource

internal fun formatReaderImageBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "$safe B"
    val kb = 1024L
    val mb = kb * 1024L
    val gb = mb * 1024L
    return when {
        safe < mb -> "${formatOneDecimal(safe, kb)} KB"
        safe < gb -> "${formatOneDecimal(safe, mb)} MB"
        else -> "${formatOneDecimal(safe, gb)} GB"
    }
}

private fun formatOneDecimal(value: Long, unit: Long): String {
    val tenths = (value * 10L + unit / 2L) / unit
    return "${tenths / 10L}.${tenths % 10L}"
}

@Composable
internal fun ReaderImageInfoDialog(images: SessionImages, request: ImageRequest?, pageNumber: Int,
    chapterTitle: String, onDismiss: () -> Unit) {
    val flow = remember(images, request) { request?.let { runCatching { images.loadState(it) }.getOrNull() } }
    val state = flow?.collectAsState()?.value
    val unknown = stringResource(Res.string.image_info_unknown)
    Dialog(onDismissRequest = onDismiss) {
        EviloGlassSurface {
            Column(Modifier.padding(EviloSpacing.Large).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Text(stringResource(Res.string.image_info_title), style = MaterialTheme.typography.titleLarge)
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        Text(stringResource(Res.string.image_info_page, pageNumber), style = MaterialTheme.typography.titleMedium)
                        if (chapterTitle.isNotBlank()) Text(chapterTitle.take(512), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(Res.string.image_info_load_state, stringResource(when (state?.phase) {
                            ImageLoadPhase.QUEUED -> Res.string.image_phase_queued
                            ImageLoadPhase.DOWNLOADING -> Res.string.image_phase_downloading
                            ImageLoadPhase.DECODING -> Res.string.image_phase_decoding
                            ImageLoadPhase.READY -> Res.string.image_phase_ready
                            ImageLoadPhase.FAILED -> Res.string.image_phase_failed
                            null -> Res.string.image_info_unknown
                        })))
                        Text(stringResource(Res.string.image_info_dimensions, state?.metadata?.let { "${it.width} × ${it.height}" } ?: unknown))
                        Text(stringResource(Res.string.image_info_format, state?.metadata?.mimeType ?: unknown))
                        Text(stringResource(Res.string.image_info_bytes, state?.metadata?.byteSize?.let(::formatReaderImageBytes) ?: unknown))
                        Text(stringResource(Res.string.image_info_origin, state?.origin ?: unknown))
                        state?.failure?.let { Text(imageFailureLabel(it), color = MaterialTheme.colorScheme.error) }
                    }
                }
                Text(stringResource(Res.string.image_info_privacy), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onDismiss, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                    Text(stringResource(Res.string.image_actions_close))
                }
            }
        }
    }
}
