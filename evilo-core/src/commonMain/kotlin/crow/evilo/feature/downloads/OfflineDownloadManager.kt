package crow.evilo.feature.downloads

import crow.evilo.architecture.closeResources
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import kotlinx.coroutines.CancellationException
import crow.evilo.storage.StoreLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class OfflineDownloadStatus { QUEUED, DOWNLOADING, COMPLETED, FAILED, CANCELLED }

data class OfflineDownloadTask(
    val workKey: MediaLibraryWorkKey,
    val workTitle: String,
    val chapterId: String,
    val chapterTitle: String,
    val chapterIndex: Int,
    val status: OfflineDownloadStatus,
    val completedPages: Int = 0,
    val totalPages: Int = 0,
    val error: String? = null,
) {
    val isActive: Boolean get() = status == OfflineDownloadStatus.QUEUED || status == OfflineDownloadStatus.DOWNLOADING
    val taskId: String = downloadTaskId(workKey, chapterId)
}

private fun downloadTaskId(key: MediaLibraryWorkKey, chapterId: String): String =
    listOf(key.sourceId, key.publisherId, key.mediaId.pluginId, key.mediaId.kind.name, key.mediaId.value, chapterId)
        .joinToString("") { "${it.length}:$it" }

data class OfflineDownloadQueueState(
    val tasks: List<OfflineDownloadTask> = emptyList(),
) {
    val activeCount: Int get() = tasks.count { it.isActive }
}

/**
 * Manages background chapter downloads using either a caller-supplied [MediaSourceSession] or an
 * independently retained session lease, and persists completed chapters atomically into
 * [OfflineDownloadStore].
 */
class OfflineDownloadManager(
    val store: OfflineDownloadStore,
    parentScope: CoroutineScope,
) {
    private class SessionLeaseHolder(
        val session: MediaSourceSession,
        val owned: Boolean,
        var references: Int,
    )

    private data class QueuedJob(
        val task: OfflineDownloadTask,
        val pluginName: String,
        val item: MediaItem,
        val chapter: MediaChapter,
        val lease: SessionLeaseHolder,
    )

    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val queueLock = StoreLock()
    private val pending = linkedMapOf<String, QueuedJob>()
    private var activeTaskId: String? = null
    private var activeJob: Job? = null
    private var workerRunning = false
    private val mutableState = MutableStateFlow(OfflineDownloadQueueState())
    val queueState = mutableState.asStateFlow()
    private var closed = false

    fun enqueue(
        workKey: MediaLibraryWorkKey,
        pluginName: String,
        item: MediaItem,
        chapters: List<Pair<Int, MediaChapter>>,
        session: MediaSourceSession,
        retainSession: (() -> MediaSourceSession)? = null,
    ): Int {
        if (workKey.mediaId.kind != MediaKind.MANGA && workKey.mediaId.kind != MediaKind.NOVEL) return 0
        if (chapters.isEmpty()) return 0
        var startWorker = false
        val count = queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock 0
            val fresh = mutableListOf<Triple<OfflineDownloadTask, Int, MediaChapter>>()
            val seenIds = mutableSetOf<String>()
            for ((index, chapter) in chapters) {
                val id = downloadTaskId(workKey, chapter.id)
                if (id == activeTaskId || id in pending || !seenIds.add(id)) continue
                val task = OfflineDownloadTask(
                    workKey = workKey,
                    workTitle = item.title,
                    chapterId = chapter.id,
                    chapterTitle = chapter.title,
                    chapterIndex = index,
                    status = OfflineDownloadStatus.QUEUED,
                )
                fresh += Triple(task, index, chapter)
            }
            if (fresh.isEmpty()) return@withLock 0
            val effectiveSession = if (retainSession != null) {
                try {
                    retainSession()
                } catch (_: Exception) {
                    return@withLock 0
                }
            } else {
                session
            }
            val lease = SessionLeaseHolder(
                session = effectiveSession,
                owned = retainSession != null,
                references = fresh.size,
            )
            val added = mutableListOf<OfflineDownloadTask>()
            for ((task, _, chapter) in fresh) {
                pending[task.taskId] = QueuedJob(task, pluginName, item, chapter, lease)
                added += task
            }
            val ids = added.mapTo(mutableSetOf()) { it.taskId }
            mutableState.update { current ->
                val previous = current.tasks.filterNot { it.taskId in ids }
                current.copy(tasks = added.asReversed() + previous)
            }
            if (!workerRunning) {
                workerRunning = true
                startWorker = true
            }
            added.size
        }
        if (startWorker) launchWorker()
        return count
    }

    fun cancel(workKey: MediaLibraryWorkKey, chapterId: String) {
        val id = downloadTaskId(workKey, chapterId)
        val leaseToClose = queueLock.withLock {
            val removed = pending.remove(id)
            if (removed != null || activeTaskId == id) {
                if (activeTaskId == id) {
                    activeTaskId = null
                    activeJob?.cancel()
                }
                updateTask(id) {
                    if (it.isActive) it.copy(status = OfflineDownloadStatus.CANCELLED) else it
                }
                removed?.let { releaseLeaseLocked(it.lease) }
            } else {
                null
            }
        }
        if (leaseToClose != null) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) {
                    runCatching { leaseToClose.close() }
                }
            }
        }
    }

    fun clearFinished() {
        mutableState.update { current ->
            current.copy(
                tasks = current.tasks.filter {
                    it.isActive
                },
            )
        }
    }

    suspend fun close() = withContext(NonCancellable) {
        val leasesToClose = queueLock.withLock {
            closed = true
            val removed = pending.values.toList()
            pending.clear()
            activeJob?.cancel()
            removed.mapNotNull { releaseLeaseLocked(it.lease) }
        }
        closeResources(
            { lifetime.cancelAndJoin() },
            *leasesToClose.map { lease -> suspend { lease.close() } }.toTypedArray(),
        )
    }

    private fun launchWorker() {
        scope.launch {
            while (true) {
                // Register the job before releasing the reservation or running plugin code.
                val started = queueLock.withLock {
                    val next = pending.values.firstOrNull()
                    if (closed || next == null) {
                        workerRunning = false
                        return@withLock null
                    }
                    pending.remove(next.task.taskId)
                    activeTaskId = next.task.taskId
                    val job = scope.launch(start = CoroutineStart.LAZY) { downloadSingle(next) }
                    activeJob = job
                    next to job
                } ?: break
                val (next, job) = started
                try {
                    job.join()
                } finally {
                    val leaseToClose = queueLock.withLock {
                        activeTaskId = null
                        activeJob = null
                        releaseLeaseLocked(next.lease)
                    }
                    if (leaseToClose != null) {
                        withContext(NonCancellable) {
                            runCatching { leaseToClose.close() }
                        }
                    }
                }
            }
        }
    }

    private fun releaseLeaseLocked(lease: SessionLeaseHolder): MediaSourceSession? {
        if (!lease.owned || lease.references <= 0) return null
        lease.references--
        return if (lease.references == 0) lease.session else null
    }

    private suspend fun downloadSingle(entry: QueuedJob) {
        val taskId = entry.task.taskId
        val session = entry.lease.session
        updateActive(taskId) { it.copy(status = OfflineDownloadStatus.DOWNLOADING, error = null) }
        try {
            currentCoroutineContext().ensureActive()
            val result = session.source.execute(
                PluginOperation(
                    operation = PluginOperationKind.CONTENT,
                    kind = entry.task.workKey.mediaId.kind,
                    item = entry.item,
                    chapter = entry.chapter,
                ),
            )
            currentCoroutineContext().ensureActive()
            if (result.access.any { it.status != PluginAccessStatus.READY }) {
                error("Chapter requires plugin access.")
            }
            val content = result.content ?: error("Plugin returned no chapter content.")
            val pages = mutableListOf<OfflineChapterPage>()
            val imagePages = content.images
            updateActive(taskId) { it.copy(totalPages = imagePages.size, completedPages = 0) }
            for (page in imagePages) {
                currentCoroutineContext().ensureActive()
                val url = page.imageUrl.takeIf { it.isNotBlank() }
                    ?: error("Page ${page.index + 1} has no image URL.")
                val approved = session.approveImageRequest(url, page.headers)
                val bytes = session.imageBytes(approved.url, approved.headers)
                require(bytes.isNotEmpty() && bytes.size <= MAX_OFFLINE_IMAGE_BYTES) {
                    "Page ${page.index + 1} image is invalid or exceeds 16 MiB."
                }
                pages += OfflineChapterPage(page.index, approved.url, bytes)
                updateActive(taskId) { it.copy(completedPages = pages.size) }
            }
            val coverBytes = entry.item.coverUrl?.takeIf { it.isNotBlank() }?.let { coverUrl ->
                val hasStoredCover = try {
                    store.work(entry.task.workKey)?.coverBytes != null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (hasStoredCover) {
                    null
                } else {
                    try {
                        val approved = session.approveImageRequest(coverUrl, emptyMap())
                        session.imageBytes(approved.url, approved.headers)
                            .takeIf { it.isNotEmpty() && it.size <= MAX_OFFLINE_COVER_BYTES }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            store.saveChapter(
                workKey = entry.task.workKey,
                pluginName = entry.pluginName,
                item = entry.item,
                chapter = entry.chapter,
                chapterIndex = entry.task.chapterIndex,
                textContent = content.text,
                pages = pages,
                coverBytes = coverBytes,
            )
            updateActive(taskId, finished = true) {
                it.copy(
                    status = OfflineDownloadStatus.COMPLETED,
                    completedPages = pages.size,
                    totalPages = imagePages.size,
                    error = null,
                )
            }
        } catch (cancelled: CancellationException) {
            updateActive(taskId, finished = true) { it.copy(status = OfflineDownloadStatus.CANCELLED) }
            throw cancelled
        } catch (failure: Exception) {
            updateActive(taskId, finished = true) {
                it.copy(
                    status = OfflineDownloadStatus.FAILED,
                    error = (failure.message ?: failure.toString()).take(400),
                )
            }
        }
    }

    private fun updateActive(
        taskId: String,
        finished: Boolean = false,
        edit: (OfflineDownloadTask) -> OfflineDownloadTask,
    ) {
        queueLock.withLock {
            // The single worker joins this job before starting another, even after cancellation.
            if (activeTaskId != taskId) return@withLock
            if (finished) activeTaskId = null
            updateTask(taskId, edit)
        }
    }

    private fun updateTask(taskId: String, edit: (OfflineDownloadTask) -> OfflineDownloadTask) {
        mutableState.update { current ->
            var finished = 0
            val tasks = current.tasks.mapNotNull { task ->
                val updated = if (task.taskId == taskId) edit(task) else task
                updated.takeIf { it.isActive || ++finished <= MAX_FINISHED_TASKS }
            }
            current.copy(tasks = tasks)
        }
    }

    private companion object {
        const val MAX_OFFLINE_IMAGE_BYTES = 16 * 1024 * 1024
        const val MAX_OFFLINE_COVER_BYTES = 4 * 1024 * 1024
        const val MAX_FINISHED_TASKS = 100
    }
}
