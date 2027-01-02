package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil3.request.ImageRequest
import crow.evilo.app.ImageExportAction
import crow.evilo.app.ImageExportResult
import crow.evilo.app.ImageExportService
import crow.evilo.app.OriginalImage
import crow.evilo.app.SessionImages
import crow.evilo.app.coverExportFilename
import crow.evilo.app.rememberImageExportService
import crow.evilo.app.resources.*
import crow.evilo.app.validateOriginalImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/** One request and permission scope. Opening a sheet or preview never prepares an export. */
internal class CoverExport(
    private val images: SessionImages,
    private val request: ImageRequest?,
    private val service: ImageExportService,
    private val scope: CoroutineScope,
) {
    private var original by mutableStateOf<OriginalImage?>(null)
    private var job: Job? = null
    private var closed = false
    val capabilities get() = service.capabilities
    val prepared get() = original != null
    var pending by mutableStateOf(false)
        private set
    var result by mutableStateOf<ImageExportResult?>(null)
        private set
    var action by mutableStateOf<ImageExportAction?>(null)
        private set

    fun perform(next: ImageExportAction): Job? {
        if (closed || request == null || pending || !images.connected.value || !capabilities.supports(next)) return null
        action = next
        pending = true
        result = null
        // The second tap must reach the browser's file API before transient activation expires.
        val operation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val ready = original
                if (ready == null) {
                    val verified = images.original(request)
                    validateOriginalImage(verified.bytes)
                    ensureActive()
                    images.approveOriginal(request)
                    original = verified
                } else {
                    ensureActive()
                    images.approveOriginal(request)
                    result = service.export(ready, coverExportFilename(ready.metadata.mimeType), next)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                original = null
                result = ImageExportResult.FAILED
            } finally {
                pending = false
            }
        }
        job = operation
        return operation
    }

    fun close() {
        closed = true
        job?.cancel()
        original = null
    }
}

@Composable
internal fun rememberCoverExport(images: SessionImages, request: ImageRequest?, enabled: Boolean,
    service: ImageExportService = rememberImageExportService()): CoverExport {
    val connected by images.connected.collectAsState()
    val scope = rememberCoroutineScope()
    val current = request.takeIf { connected && enabled }
    val export = remember(images, current, service) { CoverExport(images, current, service, scope) }
    DisposableEffect(service) { onDispose { service.close() } }
    DisposableEffect(export) { onDispose { export.close() } }
    return export
}

@Composable
internal fun CoverExport.statusMessage(): String? {
    if (pending) return stringResource(if (prepared) Res.string.catalog_cover_exporting else Res.string.image_actions_preparing)
    val message = when (result) {
        ImageExportResult.COMPLETED -> Res.string.image_export_completed
        ImageExportResult.PRESENTED -> if (action == ImageExportAction.WALLPAPER) Res.string.catalog_cover_presented else Res.string.image_export_presented
        ImageExportResult.CANCELLED -> Res.string.image_export_cancelled
        ImageExportResult.NEEDS_ACTIVATION -> Res.string.image_export_activation
        ImageExportResult.UNSUPPORTED -> Res.string.image_export_unsupported
        ImageExportResult.FAILED -> Res.string.image_export_failed
        null -> return if (prepared) stringResource(Res.string.catalog_cover_ready) + "\n" +
            stringResource(Res.string.image_info_privacy) else null
    }
    return stringResource(message)
}
