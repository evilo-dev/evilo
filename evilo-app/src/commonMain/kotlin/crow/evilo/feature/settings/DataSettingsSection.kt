package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import crow.evilo.app.DataFileOpenResult
import crow.evilo.app.DataFileSaveResult
import crow.evilo.app.rememberDataFileService
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.feature.library.MediaLibraryImportResult
import crow.evilo.feature.library.PreparedLibraryBackup
import crow.evilo.feature.library.libraryDay
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal suspend fun MediaLibraryImportResult.importDoneMessage(): String = getString(
    Res.string.backup_import_done,
    favoritesImported,
    historyImported,
    positionsImported,
    bookmarksImported,
)

@Composable
internal fun DataSettingsSection(dispatch: (PluginHomeIntent) -> Unit) {
    val backupService = koinInject<MediaLibraryBackupService>()
    val fileService = rememberDataFileService()
    DisposableEffect(fileService) { onDispose { fileService.close() } }

    val scope = rememberCoroutineScope()
    val toasts = LocalEviloToastState.current
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PreparedLibraryBackup?>(null) }

    val errorTitle = stringResource(Res.string.home_error)
    val exportDone = stringResource(Res.string.backup_export_done)
    val exportPresented = stringResource(Res.string.backup_export_presented)
    val exportFailed = stringResource(Res.string.backup_export_failed)
    val unsupportedMessage = stringResource(Res.string.backup_file_unsupported)
    val importFailedPrefix = stringResource(Res.string.backup_import_failed, "")

    fun runImport(mode: BackupRestoreMode, confirmed: PreparedLibraryBackup? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val prepared = confirmed ?: when (val picked = fileService.openText()) {
                    is DataFileOpenResult.Loaded -> backupService.prepareImport(picked.text)
                    DataFileOpenResult.Cancelled -> return@launch
                    DataFileOpenResult.Unsupported -> {
                        toasts.show(unsupportedMessage, title = errorTitle, error = true)
                        return@launch
                    }
                    is DataFileOpenResult.Failed -> {
                        toasts.show(importFailedPrefix + picked.message.orEmpty(), title = errorTitle, error = true)
                        return@launch
                    }
                }
                if (mode == BackupRestoreMode.REPLACE && confirmed == null) {
                    pending = prepared
                    return@launch
                }
                val result = backupService.restore(prepared, mode)
                toasts.show(result.library.importDoneMessage())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                toasts.show(
                    importFailedPrefix + (failure.message ?: failure.toString()).take(300),
                    title = errorTitle,
                    error = true,
                )
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
        SettingsDetailGroup {
            SettingsSearchAnchor("data.export") {
                SettingLink(
                    icon = EviloIcons.Save,
                    title = stringResource(Res.string.backup_export_title),
                    description = stringResource(Res.string.backup_export_summary),
                    enabled = !busy && fileService.canSave,
                    descriptionMaxLines = 2,
                ) {
                    if (busy) return@SettingLink
                    busy = true
                    scope.launch {
                        try {
                            val json = backupService.exportJson()
                            val day = Clock.System.now().toEpochMilliseconds().libraryDay()
                            when (fileService.saveText(json, "evilo-backup-$day.json", "application/json")) {
                                DataFileSaveResult.COMPLETED -> toasts.show(exportDone)
                                DataFileSaveResult.PRESENTED -> toasts.show(exportPresented)
                                DataFileSaveResult.CANCELLED -> Unit
                                DataFileSaveResult.UNSUPPORTED -> toasts.show(unsupportedMessage, title = errorTitle, error = true)
                                DataFileSaveResult.FAILED -> toasts.show(exportFailed, title = errorTitle, error = true)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            toasts.show(exportFailed, title = errorTitle, error = true)
                        } finally {
                            busy = false
                        }
                    }
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("data.import_merge") {
                SettingLink(
                    icon = EviloIcons.Upload,
                    title = stringResource(Res.string.backup_import_merge_title),
                    description = stringResource(Res.string.backup_import_merge_summary),
                    enabled = !busy && fileService.canOpen,
                    descriptionMaxLines = 2,
                ) {
                    runImport(BackupRestoreMode.MERGE)
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("data.import_replace") {
                SettingLink(
                    icon = EviloIcons.Upload,
                    title = stringResource(Res.string.backup_import_replace_title),
                    description = stringResource(Res.string.backup_import_replace_summary),
                    enabled = !busy && fileService.canOpen,
                    descriptionMaxLines = 2,
                ) {
                    runImport(BackupRestoreMode.REPLACE)
                }
            }
        }

        SettingsDetailGroup {
            SettingsSearchAnchor("data.stats") {
                SettingLink(
                    icon = EviloIcons.BarChart,
                    title = stringResource(Res.string.stats_title),
                    description = stringResource(Res.string.stats_summary),
                    enabled = !busy,
                    descriptionMaxLines = 2,
                ) {
                    dispatch(PluginHomeIntent.ShowStatistics)
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("data.downloads") {
                SettingLink(
                    icon = EviloIcons.Download,
                    title = stringResource(Res.string.downloads_title),
                    description = stringResource(Res.string.downloads_summary),
                    enabled = !busy,
                    descriptionMaxLines = 2,
                ) {
                    dispatch(PluginHomeIntent.ShowDownloads)
                }
            }
        }
    }

    pending?.let { prepared ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(Res.string.backup_replace_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        Res.string.backup_replace_confirm_message,
                        prepared.favorites, prepared.history, prepared.positions, prepared.bookmarks,
                    ),
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        pending = null
                        runImport(BackupRestoreMode.REPLACE, prepared)
                    },
                ) {
                    Text(stringResource(Res.string.backup_import_replace_title))
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) {
                    Text(stringResource(Res.string.my_cancel))
                }
            },
        )
    }
}
