package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.SwingUtilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberDataFileService(): DataFileService = remember {
    val supported = !GraphicsEnvironment.isHeadless()
    object : DataFileService {
        override val canSave: Boolean = supported
        override val canOpen: Boolean = supported

        override suspend fun saveText(text: String, filename: String, mimeType: String): DataFileSaveResult {
            if (!supported) return DataFileSaveResult.UNSUPPORTED
            return withContext(Dispatchers.IO) {
                try {
                    var target: File? = null
                    SwingUtilities.invokeAndWait {
                        val dialog = FileDialog(null as Frame?, "Export Evilo backup", FileDialog.SAVE)
                        dialog.file = filename
                        dialog.isVisible = true
                        val dir = dialog.directory
                        val file = dialog.file
                        dialog.dispose()
                        if (dir != null && file != null) target = File(dir, file)
                    }
                    val destination = target ?: return@withContext DataFileSaveResult.CANCELLED
                    val parent = destination.parentFile ?: File(".")
                    val temp = Files.createTempFile(parent.toPath(), ".evilo-backup-", ".tmp").toFile()
                    try {
                        temp.writeBytes(text.encodeToByteArray())
                        Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    } finally {
                        temp.delete()
                    }
                    DataFileSaveResult.COMPLETED
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DataFileSaveResult.FAILED
                }
            }
        }

        override suspend fun openText(mimeTypes: List<String>): DataFileOpenResult {
            if (!supported) return DataFileOpenResult.Unsupported
            return withContext(Dispatchers.IO) {
                try {
                    var target: File? = null
                    SwingUtilities.invokeAndWait {
                        val dialog = FileDialog(null as Frame?, "Import Evilo backup", FileDialog.LOAD)
                        dialog.setFilenameFilter { _, name -> name.endsWith(".json", ignoreCase = true) }
                        dialog.isVisible = true
                        val dir = dialog.directory
                        val file = dialog.file
                        dialog.dispose()
                        if (dir != null && file != null) target = File(dir, file)
                    }
                    val source = target ?: return@withContext DataFileOpenResult.Cancelled
                    require(source.length() <= MAX_IMPORT_TEXT_BYTES) { "Selected file exceeds 32 MiB." }
                    DataFileOpenResult.Loaded(source.readBytes().decodeToString())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DataFileOpenResult.Failed(failure.message)
                }
            }
        }

        override fun close() = Unit
    }
}
