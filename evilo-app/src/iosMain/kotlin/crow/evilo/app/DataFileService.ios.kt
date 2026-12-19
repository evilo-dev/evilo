@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject

@Composable
internal actual fun rememberDataFileService(): DataFileService = remember {
    object : DataFileService {
        private val operations = Mutex()
        private val directory = (NSTemporaryDirectory() + "evilo-backup-" + NSUUID().UUIDString).toPath()
        private var activeDelegate: NSObject? = null
        override val canSave: Boolean = true
        override val canOpen: Boolean = true

        private fun topPresenter(): UIViewController? {
            val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
            var presenter: UIViewController = root
            while (presenter.presentedViewController != null) presenter = presenter.presentedViewController!!
            return if (presenter.view.window == null) null else presenter
        }

        override suspend fun saveText(text: String, filename: String, mimeType: String): DataFileSaveResult =
            operations.withLock {
                withContext(Dispatchers.Main) {
                    try {
                        val presenter = topPresenter() ?: return@withContext DataFileSaveResult.UNSUPPORTED
                        val file = directory / filename
                        withContext(Dispatchers.Default) {
                            FileSystem.SYSTEM.createDirectories(directory)
                            FileSystem.SYSTEM.write(file) { writeUtf8(text) }
                        }
                        val url = NSURL.fileURLWithPath(file.toString())
                        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
                        presenter.presentViewController(picker, animated = true, completion = null)
                        DataFileSaveResult.PRESENTED
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        DataFileSaveResult.FAILED
                    }
                }
            }

        override suspend fun openText(mimeTypes: List<String>): DataFileOpenResult =
            operations.withLock {
                withContext(Dispatchers.Main) {
                    val presenter = topPresenter() ?: return@withContext DataFileOpenResult.Unsupported
                    val deferred = CompletableDeferred<NSURL?>()
                    val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                        override fun documentPicker(
                            controller: UIDocumentPickerViewController,
                            didPickDocumentsAtURLs: List<*>,
                        ) {
                            deferred.complete(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
                        }

                        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                            deferred.complete(null)
                        }
                    }
                    activeDelegate = delegate
                    try {
                        val picker = UIDocumentPickerViewController(
                            forOpeningContentTypes = listOf(UTTypeJSON, UTTypePlainText),
                            asCopy = true,
                        )
                        picker.delegate = delegate
                        presenter.presentViewController(picker, animated = true, completion = null)
                        val picked = deferred.await() ?: return@withContext DataFileOpenResult.Cancelled
                        val text = withContext(Dispatchers.Default) {
                            val scoped = picked.startAccessingSecurityScopedResource()
                            try {
                                val rawPath = picked.path ?: error("Selected file has no readable path.")
                                val path = rawPath.toPath()
                                val bytes = FileSystem.SYSTEM.read(path) { readByteArray() }
                                require(bytes.size <= MAX_IMPORT_TEXT_BYTES) { "Selected file exceeds 32 MiB." }
                                bytes.decodeToString()
                            } finally {
                                if (scoped) picked.stopAccessingSecurityScopedResource()
                            }
                        }
                        DataFileOpenResult.Loaded(text)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DataFileOpenResult.Failed(failure.message)
                    } finally {
                        if (activeDelegate === delegate) activeDelegate = null
                    }
                }
            }

        override fun close() {
            activeDelegate = null
            if (FileSystem.SYSTEM.exists(directory)) FileSystem.SYSTEM.deleteRecursively(directory)
        }
    }
}
