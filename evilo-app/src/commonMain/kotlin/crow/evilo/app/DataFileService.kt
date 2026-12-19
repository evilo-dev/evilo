package crow.evilo.app

import androidx.compose.runtime.Composable

internal enum class DataFileSaveResult { COMPLETED, PRESENTED, CANCELLED, UNSUPPORTED, FAILED }

internal sealed interface DataFileOpenResult {
    data class Loaded(val text: String) : DataFileOpenResult
    data object Cancelled : DataFileOpenResult
    data object Unsupported : DataFileOpenResult
    data class Failed(val message: String? = null) : DataFileOpenResult
}

internal interface DataFileService {
    val canSave: Boolean
    val canOpen: Boolean
    suspend fun saveText(text: String, filename: String, mimeType: String = "application/json"): DataFileSaveResult
    suspend fun openText(mimeTypes: List<String> = listOf("application/json", "text/plain")): DataFileOpenResult
    fun close()
}

@Composable
internal expect fun rememberDataFileService(): DataFileService

internal const val MAX_IMPORT_TEXT_BYTES = 32 * 1024 * 1024
