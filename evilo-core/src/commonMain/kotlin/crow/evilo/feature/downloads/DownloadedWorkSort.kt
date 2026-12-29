package crow.evilo.feature.downloads

import crow.evilo.storage.storageKey

/** Local presentation order, independent of the download queue. */
enum class DownloadedWorkSort { UPDATED, TITLE, SIZE, CHAPTERS }

fun sortDownloadedWorks(works: List<OfflineDownloadedWork>, sort: DownloadedWorkSort): List<OfflineDownloadedWork> {
    val recent = compareByDescending<OfflineDownloadedWork> { it.updatedAtEpochMillis }
        .thenBy { it.workKey.storageKey() }
    val order = when (sort) {
        DownloadedWorkSort.UPDATED -> recent
        DownloadedWorkSort.TITLE -> compareBy<OfflineDownloadedWork> { it.title.trim().lowercase() }.then(recent)
        DownloadedWorkSort.SIZE -> compareByDescending<OfflineDownloadedWork> { it.totalBytes }.then(recent)
        DownloadedWorkSort.CHAPTERS -> compareByDescending<OfflineDownloadedWork> { it.chapterCount }.then(recent)
    }
    return works.sortedWith(order)
}
