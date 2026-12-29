package crow.evilo.feature.downloads

/** Presentation-only status filter for the download queue; it never changes manager state. */
internal enum class DownloadQueueFilter {
    ALL,
    ACTIVE,
    PAUSED,
    FAILED_OR_CANCELLED,
    COMPLETED,
}

internal fun OfflineDownloadTask.matchesDownloadQueueFilter(filter: DownloadQueueFilter): Boolean = when (filter) {
    DownloadQueueFilter.ALL -> true
    DownloadQueueFilter.ACTIVE -> isActive
    DownloadQueueFilter.PAUSED -> status == OfflineDownloadStatus.PAUSED
    DownloadQueueFilter.FAILED_OR_CANCELLED ->
        status == OfflineDownloadStatus.FAILED || status == OfflineDownloadStatus.CANCELLED
    DownloadQueueFilter.COMPLETED -> status == OfflineDownloadStatus.COMPLETED
}

internal fun filterDownloadQueueTasks(
    tasks: List<OfflineDownloadTask>,
    filter: DownloadQueueFilter,
): List<OfflineDownloadTask> = if (filter == DownloadQueueFilter.ALL) tasks
else tasks.filter { it.matchesDownloadQueueFilter(filter) }

internal fun downloadQueueFilterCounts(tasks: List<OfflineDownloadTask>): Map<DownloadQueueFilter, Int> =
    DownloadQueueFilter.entries.associateWith { filter -> tasks.count { it.matchesDownloadQueueFilter(filter) } }
