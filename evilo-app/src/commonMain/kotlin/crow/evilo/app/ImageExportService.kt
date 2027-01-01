package crow.evilo.app

import androidx.compose.runtime.Composable

internal enum class ImageExportAction { SAVE, SHARE, WALLPAPER }
internal enum class ImageExportResult { COMPLETED, PRESENTED, CANCELLED, NEEDS_ACTIVATION, UNSUPPORTED, FAILED }
internal data class ImageExportCapabilities(val save: Boolean, val share: Boolean, val wallpaper: Boolean = false) {
    fun supports(action: ImageExportAction) = when (action) {
        ImageExportAction.SAVE -> save
        ImageExportAction.SHARE -> share
        ImageExportAction.WALLPAPER -> wallpaper
    }
}
internal interface ImageExportService {
    val capabilities: ImageExportCapabilities
    /** Called directly by the final user tap, after preparation; browsers require transient activation. */
    suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult
    fun close()
}
@Composable
internal expect fun rememberImageExportService(): ImageExportService
internal expect suspend fun validateOriginalImage(bytes: ByteArray)
internal fun imageExportFilename(pageNumber: Int, mimeType: String): String =
    "evilo-page-${pageNumber.coerceIn(1, 1_000_000)}.${imageExtension(mimeType)}"

/** Never use provider titles, signed URLs or headers in external filenames. */
internal fun coverExportFilename(mimeType: String): String = "evilo-cover.${imageExtension(mimeType)}"

private fun imageExtension(mimeType: String) = when (mimeType) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    else -> "jpg"
}
