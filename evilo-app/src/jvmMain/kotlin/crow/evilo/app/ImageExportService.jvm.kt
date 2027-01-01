package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

internal actual suspend fun validateOriginalImage(bytes: ByteArray) = withContext(Dispatchers.Default) {
    validatePluginImage(bytes)
    val image = Image.makeFromEncoded(bytes)
    try { org.jetbrains.skia.Bitmap.makeFromImage(image).close() } finally { image.close() }
}
@Composable
internal actual fun rememberImageExportService(): ImageExportService = remember {
    object : ImageExportService {
        override val capabilities = ImageExportCapabilities(!GraphicsEnvironment.isHeadless(), false)
        override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult {
            if (!capabilities.supports(action)) return ImageExportResult.UNSUPPORTED
            var destination: java.nio.file.Path? = null
            withContext(Dispatchers.IO) {
                SwingUtilities.invokeAndWait {
                    val dialog = FileDialog(null as Frame?, "Save image", FileDialog.SAVE)
                    try {
                        dialog.file = filename
                        dialog.isVisible = true
                        dialog.file?.let { destination = java.nio.file.Path.of(dialog.directory, it) }
                    } finally { dialog.dispose() }
                }
            }
            val target = destination ?: return ImageExportResult.CANCELLED
            return withContext(Dispatchers.IO) {
                try {
                    val temporary = Files.createTempFile(target.parent, ".evilo-image-", ".tmp")
                    try {
                        Files.write(temporary, image.bytes)
                        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                    } finally { Files.deleteIfExists(temporary) }
                    ImageExportResult.COMPLETED
                } catch (_: Exception) { ImageExportResult.FAILED }
            }
        }
        override fun close() = Unit
    }
}
