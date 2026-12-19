package crow.evilo.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberDataFileService(): DataFileService {
    val context = LocalContext.current.applicationContext
    val holder = remember(context) { AndroidDataFileHolder() }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        holder.completeSave(uri)
    }

    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        holder.completeOpen(uri)
    }

    DisposableEffect(holder) {
        onDispose { holder.close() }
    }

    return remember(context, holder, saveLauncher, openLauncher) {
        object : DataFileService {
            override val canSave: Boolean = true
            override val canOpen: Boolean = true

            override suspend fun saveText(text: String, filename: String, mimeType: String): DataFileSaveResult =
                holder.operations.withLock {
                    val deferred = CompletableDeferred<Uri?>()
                    holder.pendingSave = deferred
                    try {
                        saveLauncher.launch(filename)
                        val uri = deferred.await() ?: return@withLock DataFileSaveResult.CANCELLED
                        withContext(Dispatchers.IO) {
                            val stream = context.contentResolver.openOutputStream(uri, "wt")
                                ?: error("Unable to open target document for writing.")
                            stream.use { it.write(text.encodeToByteArray()) }
                        }
                        DataFileSaveResult.COMPLETED
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        DataFileSaveResult.FAILED
                    } finally {
                        if (holder.pendingSave === deferred) holder.pendingSave = null
                    }
                }

            override suspend fun openText(mimeTypes: List<String>): DataFileOpenResult =
                holder.operations.withLock {
                    val deferred = CompletableDeferred<Uri?>()
                    holder.pendingOpen = deferred
                    try {
                        val types = if (mimeTypes.isEmpty()) arrayOf("*/*") else mimeTypes.toTypedArray()
                        openLauncher.launch(types)
                        val uri = deferred.await() ?: return@withLock DataFileOpenResult.Cancelled
                        val text = withContext(Dispatchers.IO) {
                            val input = context.contentResolver.openInputStream(uri)
                                ?: error("Unable to open selected document.")
                            input.use { stream ->
                                val out = ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val read = stream.read(buffer)
                                    if (read <= 0) break
                                    total += read
                                    require(total <= MAX_IMPORT_TEXT_BYTES) { "Selected file exceeds 32 MiB." }
                                    out.write(buffer, 0, read)
                                }
                                out.toByteArray().decodeToString()
                            }
                        }
                        DataFileOpenResult.Loaded(text)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DataFileOpenResult.Failed(failure.message)
                    } finally {
                        if (holder.pendingOpen === deferred) holder.pendingOpen = null
                    }
                }

            override fun close() {
                holder.close()
            }
        }
    }
}

private class AndroidDataFileHolder {
    val operations = Mutex()
    var pendingSave: CompletableDeferred<Uri?>? = null
    var pendingOpen: CompletableDeferred<Uri?>? = null

    fun completeSave(uri: Uri?) {
        pendingSave?.complete(uri)
    }

    fun completeOpen(uri: Uri?) {
        pendingOpen?.complete(uri)
    }

    fun close() {
        pendingSave?.complete(null)
        pendingSave = null
        pendingOpen?.complete(null)
        pendingOpen = null
    }
}
