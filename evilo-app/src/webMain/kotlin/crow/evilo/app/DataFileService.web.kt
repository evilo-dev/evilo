package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal expect fun startBrowserTextSave(text: String, filename: String, mime: String, completion: (Int) -> Unit)
internal expect fun startBrowserTextOpen(accept: String, maxBytes: Int, onResult: (Int, String) -> Unit)
internal expect fun cleanBrowserDataFileUrls()

@Composable
internal actual fun rememberDataFileService(): DataFileService = remember {
    object : DataFileService {
        override val canSave: Boolean = true
        override val canOpen: Boolean = true

        override suspend fun saveText(text: String, filename: String, mimeType: String): DataFileSaveResult =
            suspendCancellableCoroutine { continuation ->
                startBrowserTextSave(text, filename, mimeType) { code ->
                    if (continuation.isActive) {
                        continuation.resume(
                            when (code) {
                                0 -> DataFileSaveResult.COMPLETED
                                1 -> DataFileSaveResult.PRESENTED
                                2 -> DataFileSaveResult.CANCELLED
                                else -> DataFileSaveResult.FAILED
                            },
                        )
                    }
                }
            }

        override suspend fun openText(mimeTypes: List<String>): DataFileOpenResult =
            suspendCancellableCoroutine { continuation ->
                val accept = if (mimeTypes.isEmpty()) ".json,application/json" else ".json," + mimeTypes.joinToString(",")
                startBrowserTextOpen(accept, MAX_IMPORT_TEXT_BYTES) { code, payload ->
                    if (continuation.isActive) {
                        continuation.resume(
                            when (code) {
                                0 -> DataFileOpenResult.Loaded(payload)
                                1 -> DataFileOpenResult.Cancelled
                                else -> DataFileOpenResult.Failed(payload.ifBlank { null })
                            },
                        )
                    }
                }
            }

        override fun close() {
            cleanBrowserDataFileUrls()
        }
    }
}
