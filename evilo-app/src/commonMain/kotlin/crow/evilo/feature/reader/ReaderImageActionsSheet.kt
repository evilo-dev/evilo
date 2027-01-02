package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import crow.evilo.app.*
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloSheetProperties
import crow.evilo.ui.imageFailureLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/** Menu entry never fetches. The first Save/Share tap prepares verified original bytes;
 * the second explicit tap invokes the platform operation with browser user activation intact.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderImageActionsSheet(images: SessionImages, request: ImageRequest?, pageNumber: Int,
    chapterTitle: String, onDismiss: () -> Unit, onReload: () -> Unit) {
    val service = rememberImageExportService()
    val parentScope = rememberCoroutineScope()
    val actionJob = remember(images, request) { kotlinx.coroutines.SupervisorJob(parentScope.coroutineContext[kotlinx.coroutines.Job]) }
    val scope = remember(actionJob) { kotlinx.coroutines.CoroutineScope(parentScope.coroutineContext + actionJob) }
    DisposableEffect(actionJob) { onDispose { actionJob.cancel() } }
    var prepared by remember(images, request) { mutableStateOf<OriginalImage?>(null) }
    var preparing by remember(images, request) { mutableStateOf(false) }
    var exporting by remember(images, request) { mutableStateOf(false) }
    var failure by remember(images, request) { mutableStateOf<ImageFailure?>(null) }
    var result by remember(images, request) { mutableStateOf<ImageExportResult?>(null) }
    var info by remember(images, request) { mutableStateOf(false) }
    val connected by images.connected.collectAsState()
    DisposableEffect(service) { onDispose { service.close() } }
    LaunchedEffect(connected) { if (!connected) { actionJob.cancel(); prepared = null; service.close() } }
    fun prepare() {
        if (request == null || preparing || !connected) return
        preparing = true
        failure = null
        scope.launch {
            try {
                val original = images.original(request)
                validateOriginalImage(original.bytes)
                prepared = original
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { failure = imageFailure(error, (request.data as? EviloImageData)?.url) }
            finally { preparing = false }
        }
    }
    fun export(action: ImageExportAction) {
        val original = prepared
        if (original == null) { prepare(); return }
        if (exporting || !connected) return
        exporting = true
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                request?.let(images::approveOriginal) ?: error("The original request is unavailable.")
                result = service.export(original, imageExportFilename(pageNumber, original.metadata.mimeType), action)
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { result = ImageExportResult.FAILED }
            finally { exporting = false }
        }
    }
    val busy = preparing || exporting
    var lastFailure by remember(images, request) { mutableStateOf<ImageFailure?>(null) }
    if (failure != null) lastFailure = failure
    var lastResult by remember(images, request) { mutableStateOf<ImageExportResult?>(null) }
    if (result != null) lastResult = result
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetMaxWidth = EviloLayout.SheetMaxWidth,
        sheetGesturesEnabled = !busy,
        containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
        contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
        scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
        dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
        tonalElevation = 0.dp,
        properties = eviloSheetProperties(LocalEviloDarkTheme.current, dismissOnBack = !busy, dismissOnOutside = !busy),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .animateContentSize(EviloMotion.componentSpec())
                .padding(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            Text(stringResource(Res.string.image_info_page, pageNumber), style = MaterialTheme.typography.titleLarge)
            AnimatedVisibility(
                visible = preparing,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.image_actions_preparing))
                }
            }
            AnimatedVisibility(
                visible = prepared != null,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                Text(stringResource(Res.string.image_actions_prepared), style = MaterialTheme.typography.bodyMedium)
            }
            AnimatedVisibility(
                visible = failure != null,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                lastFailure?.let { Text(imageFailureLabel(it), color = MaterialTheme.colorScheme.error) }
            }
            AnimatedVisibility(
                visible = result != null,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                lastResult?.let {
                    Text(stringResource(when (it) {
                        ImageExportResult.COMPLETED -> Res.string.image_export_completed
                        ImageExportResult.PRESENTED -> Res.string.image_export_presented
                        ImageExportResult.CANCELLED -> Res.string.image_export_cancelled
                        ImageExportResult.NEEDS_ACTIVATION -> Res.string.image_export_activation
                        ImageExportResult.UNSUPPORTED -> Res.string.image_export_unsupported
                        ImageExportResult.FAILED -> Res.string.image_export_failed
                    }), color = if (it == ImageExportResult.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
            val enabled = connected && request != null && !busy
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            ) {
                if (service.capabilities.save) ReaderImageExportActionButton(
                    icon = EviloIcons.Save,
                    label = stringResource(if (prepared == null) Res.string.image_actions_prepare_save else Res.string.image_actions_save),
                    enabled = enabled,
                    onClick = { export(ImageExportAction.SAVE) },
                )
                if (service.capabilities.share) ReaderImageExportActionButton(
                    icon = EviloIcons.Share,
                    label = stringResource(if (prepared == null) Res.string.image_actions_prepare_share else Res.string.image_actions_share),
                    enabled = enabled,
                    onClick = { export(ImageExportAction.SHARE) },
                )
            }
            if (!service.capabilities.share) Text(stringResource(Res.string.image_actions_share_unavailable), style = MaterialTheme.typography.bodySmall)
            ReaderImageSecondaryActions(
                enabled = connected && !busy,
                infoEnabled = !busy,
                onReload = { prepared = null; onReload(); onDismiss() },
                onInfo = { info = true },
            )
        }
    }
    }
    if (info) ReaderImageInfoDialog(images, request, pageNumber, chapterTitle, onDismiss = { info = false })
}

@Composable
internal fun ReaderImageExportActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(EviloSpacing.Small))
        Text(label)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderImageSecondaryActions(
    enabled: Boolean,
    infoEnabled: Boolean,
    onReload: () -> Unit,
    onInfo: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
    ) {
        TextButton(
            onClick = onReload,
            enabled = enabled,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Refresh, null)
            Spacer(Modifier.width(EviloSpacing.Small))
            Text(stringResource(Res.string.image_actions_reload))
        }
        TextButton(
            onClick = onInfo,
            enabled = infoEnabled,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Info, null)
            Spacer(Modifier.width(EviloSpacing.Small))
            Text(stringResource(Res.string.image_info_title))
        }
    }
}
