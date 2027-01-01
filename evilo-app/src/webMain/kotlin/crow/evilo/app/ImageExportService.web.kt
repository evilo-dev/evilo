package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.ByteString.Companion.toByteString
import org.jetbrains.skia.Image
import kotlin.coroutines.resume

internal actual suspend fun validateOriginalImage(bytes: ByteArray) {
    validatePluginImage(bytes)
    val image = Image.makeFromEncoded(bytes)
    try { org.jetbrains.skia.Bitmap.makeFromImage(image).close() } finally { image.close() }
}
internal expect fun supportsImageFileShare(): Boolean
internal expect fun startBrowserImageExport(base64: String, filename: String, mime: String, share: Boolean, completion: (Int) -> Unit)
internal expect fun cleanBrowserImageExports()
@Composable
internal actual fun rememberImageExportService(): ImageExportService = remember {
    object : ImageExportService {
        override val capabilities get() = ImageExportCapabilities(true, runCatching { supportsImageFileShare() }.getOrDefault(false))
        override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult = suspendCancellableCoroutine { continuation ->
            if (!capabilities.supports(action)) {
                continuation.resume(ImageExportResult.UNSUPPORTED)
                return@suspendCancellableCoroutine
            }
            startBrowserImageExport(image.bytes.toByteString().base64(), filename, image.metadata.mimeType, action == ImageExportAction.SHARE) { result ->
                if (continuation.isActive) continuation.resume(when (result) {
                    0 -> ImageExportResult.COMPLETED
                    1 -> ImageExportResult.CANCELLED
                    2 -> ImageExportResult.NEEDS_ACTIVATION
                    3 -> ImageExportResult.UNSUPPORTED
                    4 -> ImageExportResult.PRESENTED
                    else -> ImageExportResult.FAILED
                })
            }
        }
        override fun close() = cleanBrowserImageExports()
    }
}
