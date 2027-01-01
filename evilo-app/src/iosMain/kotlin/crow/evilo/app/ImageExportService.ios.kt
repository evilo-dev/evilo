@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Image
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.popoverPresentationController

internal actual suspend fun validateOriginalImage(bytes: ByteArray) = withContext(Dispatchers.Default) {
    validatePluginImage(bytes)
    val image = Image.makeFromEncoded(bytes)
    try { org.jetbrains.skia.Bitmap.makeFromImage(image).close() } finally { image.close() }
}
@Composable
internal actual fun rememberImageExportService(): ImageExportService = remember {
    object : ImageExportService {
        private val directory = (NSTemporaryDirectory() + "evilo-image-" + NSUUID().UUIDString).toPath()
        private var preparedFile: okio.Path? = null
        override val capabilities = ImageExportCapabilities(true, true)
        override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult = withContext(Dispatchers.Main) {
            if (!capabilities.supports(action)) return@withContext ImageExportResult.UNSUPPORTED
            try {
                val root = UIApplication.sharedApplication.keyWindow?.rootViewController
                    ?: return@withContext ImageExportResult.UNSUPPORTED
                var presenter: platform.UIKit.UIViewController = root
                while (presenter.presentedViewController != null) presenter = presenter.presentedViewController!!
                if (presenter.view.window == null) return@withContext ImageExportResult.UNSUPPORTED
                val file = directory / filename
                withContext(Dispatchers.Default) {
                    FileSystem.SYSTEM.createDirectories(directory)
                    preparedFile?.takeIf { it != file }?.let { FileSystem.SYSTEM.delete(it, mustExist = false) }
                    FileSystem.SYSTEM.write(file) { write(image.bytes) }
                    preparedFile = file
                }
                val url = NSURL.fileURLWithPath(file.toString())
                if (action == ImageExportAction.SAVE) {
                    val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
                    presenter.presentViewController(picker, animated = true, completion = null)
                } else {
                    val share = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                    share.popoverPresentationController?.sourceView = presenter.view
                    share.popoverPresentationController?.sourceRect = presenter.view.bounds
                    presenter.presentViewController(share, animated = true, completion = null)
                }
                // Presenting a picker/chooser is not proof that the user exported/shared a file.
                ImageExportResult.PRESENTED
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { ImageExportResult.FAILED }
        }
        override fun close() { if (FileSystem.SYSTEM.exists(directory)) FileSystem.SYSTEM.deleteRecursively(directory) }
    }
}
