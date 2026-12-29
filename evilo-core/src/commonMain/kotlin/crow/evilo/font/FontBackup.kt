package crow.evilo.font

/** Result of applying a font selection carried by a library backup. */
enum class BackupFontRestoreOutcome {
    RESTORED,
    NOT_INSTALLED,
    VERSION_MISMATCH,
    FAILED,
}

/**
 * Restores a backed-up font selection only from verified fonts already available on this device.
 * Implementations never download from metadata carried inside a backup document.
 */
interface BackupFontRestorer {
    suspend fun restoreBackupFont(id: String, metadata: String): BackupFontRestoreOutcome
}
