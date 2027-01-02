package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import crow.evilo.app.DataFileOpenResult
import crow.evilo.app.DataFileSaveResult
import crow.evilo.app.DataFileService
import crow.evilo.app.rememberDataFileService
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.downloads.OfflineDownloadedWork
import crow.evilo.feature.downloads.formatDownloadBytes
import crow.evilo.feature.library.BackupRestoreMode
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.feature.library.MediaLibraryImportResult
import crow.evilo.feature.library.PreparedLibraryBackup
import crow.evilo.feature.library.libraryDay
import crow.evilo.font.BackupFontRestoreOutcome
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloDialogTone
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

internal data class OfflineStorageOverview(
    val workCount: Int,
    val totalBytes: Long,
    val activeDownloads: Int,
)

internal fun summarizeOfflineStorage(
    works: List<OfflineDownloadedWork>,
    activeDownloads: Int,
): OfflineStorageOverview = OfflineStorageOverview(
    workCount = works.size,
    totalBytes = works.sumOf { it.totalBytes.coerceAtLeast(0L) },
    activeDownloads = activeDownloads.coerceAtLeast(0),
)

internal suspend fun MediaLibraryImportResult.importDoneMessage(): String = getString(
    Res.string.backup_import_done,
    favoritesImported,
    historyImported,
    positionsImported,
    bookmarksImported,
)

@Composable
internal fun DataSettingsSection(dispatch: (PluginHomeIntent) -> Unit) {
    DataSettingsContent(dispatch, rememberDataFileService())
}

@Composable
internal fun DataSettingsContent(dispatch: (PluginHomeIntent) -> Unit, fileService: DataFileService) {
    val backupService = koinInject<MediaLibraryBackupService>()
    val downloadManager = koinInject<OfflineDownloadManager>()
    DisposableEffect(fileService) { onDispose { fileService.close() } }

    val downloadedWorks by remember(downloadManager) { downloadManager.store.works() }.collectAsState(emptyList())
    val downloadQueue by downloadManager.queueState.collectAsState()
    val offlineOverview = remember(downloadedWorks, downloadQueue.activeCount) {
        summarizeOfflineStorage(downloadedWorks, downloadQueue.activeCount)
    }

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
                val fontNotice = when (result.fontRestore) {
                    BackupFontRestoreOutcome.NOT_INSTALLED -> getString(Res.string.backup_font_not_restored_missing)
                    BackupFontRestoreOutcome.VERSION_MISMATCH -> getString(Res.string.backup_font_not_restored_version)
                    BackupFontRestoreOutcome.FAILED -> getString(Res.string.backup_font_not_restored_failed)
                    else -> null
                }
                if (fontNotice != null) {
                    toasts.show(fontNotice, title = getString(Res.string.backup_import_done_title))
                } else {
                    toasts.show(result.library.importDoneMessage())
                }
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
            AnimatedVisibility(
                visible = busy,
                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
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
                val downloadsDescription = when {
                    offlineOverview.workCount > 0 && offlineOverview.activeDownloads > 0 ->
                        "${stringResource(Res.string.downloads_storage_summary, offlineOverview.workCount, formatDownloadBytes(offlineOverview.totalBytes))} · ${stringResource(Res.string.downloads_active_count, offlineOverview.activeDownloads)}"
                    offlineOverview.activeDownloads > 0 ->
                        stringResource(Res.string.downloads_active_count, offlineOverview.activeDownloads)
                    offlineOverview.workCount > 0 ->
                        stringResource(Res.string.downloads_storage_summary, offlineOverview.workCount, formatDownloadBytes(offlineOverview.totalBytes))
                    else -> stringResource(Res.string.downloads_summary)
                }
                SettingLink(
                    icon = EviloIcons.Download,
                    title = stringResource(Res.string.downloads_title),
                    description = downloadsDescription,
                    enabled = !busy,
                    descriptionMaxLines = 2,
                ) {
                    dispatch(PluginHomeIntent.ShowDownloads)
                }
            }
        }
    }

    pending?.let { prepared ->
        EviloDialog(
            onDismissRequest = { pending = null },
            title = stringResource(Res.string.backup_replace_confirm_title),
            icon = EviloIcons.Save,
            tone = EviloDialogTone.DANGER,
            actions = {
                EviloDialogButton(stringResource(Res.string.my_cancel), onClick = { pending = null }, primary = false)
                EviloDialogButton(stringResource(Res.string.backup_import_replace_title), danger = true, onClick = {
                    pending = null
                    runImport(BackupRestoreMode.REPLACE, prepared)
                })
            },
        ) {
            Text(
                stringResource(
                    Res.string.backup_replace_confirm_message,
                    prepared.favorites, prepared.history, prepared.positions, prepared.bookmarks,
                ),
            )
        }
    }
}
