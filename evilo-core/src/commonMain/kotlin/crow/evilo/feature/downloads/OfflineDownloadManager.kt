package crow.evilo.feature.downloads

import crow.evilo.architecture.closeResources
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.Page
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

enum class OfflineDownloadStatus { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED }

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
    val canRetry: Boolean = false,
    val pluginName: String = workKey.mediaId.pluginId,
    val authors: List<String> = emptyList(),
) {
    val isActive: Boolean get() = status == OfflineDownloadStatus.QUEUED || status == OfflineDownloadStatus.DOWNLOADING
    val isPaused: Boolean get() = status == OfflineDownloadStatus.PAUSED
    val taskId: String = downloadTaskId(workKey, chapterId)
}

private fun downloadTaskId(key: MediaLibraryWorkKey, chapterId: String): String =
    listOf(key.sourceId, key.publisherId, key.mediaId.pluginId, key.mediaId.kind.name, key.mediaId.value, chapterId)
        .joinToString("") { "${it.length}:$it" }

data class OfflineDownloadQueueState(
    val tasks: List<OfflineDownloadTask> = emptyList(),
) {
    val activeCount: Int get() = tasks.count { it.isActive }
    val pausedCount: Int get() = tasks.count { it.isPaused }
}

/**
 * Manages background chapter downloads using either a caller-supplied [MediaSourceSession] or an
 * independently retained session lease, and persists completed chapters atomically into
 * [OfflineDownloadStore]. Paused tasks retain completed pages for resume and persist their queue
 * state across restarts without auto-starting.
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

    private data class PausedProgress(
        val contentLoaded: Boolean = false,
        val text: String? = null,
        val imagePages: List<Page> = emptyList(),
        val pages: List<OfflineChapterPage> = emptyList(),
    )

    private data class QueuedJob(
        val task: OfflineDownloadTask,
        val pluginName: String,
        val item: MediaItem,
        val chapter: MediaChapter,
        val lease: SessionLeaseHolder,
        val resume: PausedProgress? = null,
    )

    private data class RetrySpec(
        val workKey: MediaLibraryWorkKey,
        val pluginName: String,
        val item: MediaItem,
        val chapter: MediaChapter,
        val chapterIndex: Int,
        val session: MediaSourceSession,
        val retainSession: (() -> MediaSourceSession)?,
    )

    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val queueLock = StoreLock()
    private val pending = linkedMapOf<String, QueuedJob>()
    private val retryable = linkedMapOf<String, RetrySpec>()
    private val pausedProgress = linkedMapOf<String, PausedProgress>()
    private val pauseRequested = mutableSetOf<String>()
    private var activeTaskId: String? = null
    private var activeJob: Job? = null
    private var workerRunning = false
    private val mutableState = MutableStateFlow(OfflineDownloadQueueState())
    val queueState = mutableState.asStateFlow()
    // Only the single active job can own provisional artwork. Never attach bytes to each task.
    private val preview = MutableStateFlow<Pair<MediaLibraryWorkKey, ByteArray>?>(null)
    val activeCover = preview.asStateFlow()
    private var closed = false

    init {
        scope.launch {
            val restored = try {
                store.pausedDownloads()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (restored.isEmpty()) return@launch
            queueLock.withLock {
                if (closed) return@withLock
                val existing = mutableState.value.tasks.mapTo(mutableSetOf()) { it.taskId }
                val additions = restored.mapNotNull { paused ->
                    val id = downloadTaskId(paused.workKey, paused.chapter.id)
                    if (id == activeTaskId || id in pending || !existing.add(id)) return@mapNotNull null
                    OfflineDownloadTask(
                        workKey = paused.workKey,
                        workTitle = paused.item.title,
                        pluginName = paused.pluginName, authors = paused.item.authors,
                        chapterId = paused.chapter.id,
                        chapterTitle = paused.chapter.title,
                        chapterIndex = paused.chapterIndex,
                        status = OfflineDownloadStatus.PAUSED,
                        completedPages = paused.completedPages.coerceAtLeast(0),
                        totalPages = paused.totalPages.coerceAtLeast(0),
                        canRetry = false,
                    )
                }
                if (additions.isNotEmpty()) {
                    val ids = additions.mapTo(mutableSetOf()) { it.taskId }
                    mutableState.update { current ->
                        current.copy(tasks = current.tasks.filterNot { it.taskId in ids } + additions)
                    }
                }
            }
        }
    }

    fun enqueue(
        workKey: MediaLibraryWorkKey,
        pluginName: String,
        item: MediaItem,
        chapters: List<Pair<Int, MediaChapter>>,
        session: MediaSourceSession,
        retainSession: (() -> MediaSourceSession)? = null,
    ): Int = enqueueInternal(workKey, pluginName, item, chapters, session, retainSession, resume = null)

    private fun enqueueInternal(
        workKey: MediaLibraryWorkKey,
        pluginName: String,
        item: MediaItem,
        chapters: List<Pair<Int, MediaChapter>>,
        session: MediaSourceSession,
        retainSession: (() -> MediaSourceSession)?,
        resume: PausedProgress?,
    ): Int {
        if (workKey.mediaId.kind != MediaKind.MANGA && workKey.mediaId.kind != MediaKind.NOVEL) return 0
        if (chapters.isEmpty()) return 0
        var startWorker = false
        val pausedDeletes = mutableListOf<Pair<MediaLibraryWorkKey, String>>()
        val count = queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock 0
            val fresh = mutableListOf<Triple<OfflineDownloadTask, Int, MediaChapter>>()
            val seenIds = mutableSetOf<String>()
            val currentTasks = mutableState.value.tasks
            for ((index, chapter) in chapters) {
                val id = downloadTaskId(workKey, chapter.id)
                if (id == activeTaskId || id in pending || !seenIds.add(id)) continue
                val task = OfflineDownloadTask(
                    workKey = workKey,
                    workTitle = item.title,
                    pluginName = pluginName, authors = item.authors,
                    chapterId = chapter.id,
                    chapterTitle = chapter.title,
                    chapterIndex = index,
                    status = OfflineDownloadStatus.QUEUED,
                    completedPages = if (resume?.contentLoaded == true) resume.pages.size else 0,
                    totalPages = if (resume?.contentLoaded == true) resume.imagePages.size else 0,
                    canRetry = false,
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
            for ((task, index, chapter) in fresh) {
                val wasPaused = currentTasks.any { it.taskId == task.taskId && it.status == OfflineDownloadStatus.PAUSED }
                pausedProgress.remove(task.taskId)
                if (wasPaused) pausedDeletes += workKey to chapter.id
                pending[task.taskId] = QueuedJob(task, pluginName, item, chapter, lease, resume)
                retryable.remove(task.taskId)
                retryable[task.taskId] = RetrySpec(workKey, pluginName, item, chapter, index, session, retainSession)
                added += task
            }
            pruneRetryableLocked()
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
        if (pausedDeletes.isNotEmpty()) deletePausedRowsAsync(pausedDeletes)
        if (startWorker) launchWorker()
        return count
    }

    suspend fun pause(workKey: MediaLibraryWorkKey, chapterId: String): Boolean {
        val id = downloadTaskId(workKey, chapterId)
        var jobToJoin: Job? = null
        var leaseToClose: MediaSourceSession? = null
        var accepted = false
        queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock
            val task = mutableState.value.tasks.firstOrNull { it.taskId == id } ?: return@withLock
            when {
                id == activeTaskId -> {
                    jobToJoin = activeJob
                    activeTaskId = null
                    activeJob = null
                    pauseRequested.add(id)
                    if (id !in pausedProgress) pausedProgress[id] = PausedProgress()
                    updateTask(id) { it.copy(status = OfflineDownloadStatus.PAUSED, error = null, canRetry = false) }
                    accepted = true
                }
                id in pending -> {
                    val removed = pending.remove(id)!!
                    leaseToClose = releaseLeaseLocked(removed.lease)
                    pausedProgress[id] = removed.resume ?: PausedProgress()
                    updateTask(id) { it.copy(status = OfflineDownloadStatus.PAUSED, error = null, canRetry = false) }
                    accepted = true
                }
                task.status == OfflineDownloadStatus.PAUSED -> return@withLock
            }
        }
        if (!accepted) return false
        leaseToClose?.let { closeLeasesAsync(listOf(it)) }
        jobToJoin?.let { job ->
            job.cancel()
            job.join()
            queueLock.withLock { pauseRequested.remove(id) }
        }
        val record = queueLock.withLock {
            val task = mutableState.value.tasks.firstOrNull { it.taskId == id && it.status == OfflineDownloadStatus.PAUSED }
            val spec = retryable[id]
            if (task != null && spec != null) OfflinePausedDownload(
                workKey = spec.workKey,
                pluginName = spec.pluginName,
                item = spec.item,
                chapter = spec.chapter,
                chapterIndex = spec.chapterIndex,
                completedPages = task.completedPages,
                totalPages = task.totalPages,
            ) else null
        } ?: return false
        try {
            store.savePausedDownload(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        return true
    }

    /**
     * Pauses every queued and downloading task under one queue lock so the worker cannot start
     * another task in between, then persists the stopped progress for later resumption.
     */
    suspend fun pauseAll(): Int {
        val pausedIds = mutableListOf<String>()
        val leasesToClose = mutableListOf<MediaSourceSession>()
        var cancelledActiveId: String? = null
        var cancelledActiveJob: Job? = null
        queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock
            val active = mutableState.value.tasks.filter { it.isActive }
            if (active.isEmpty()) return@withLock
            for (id in active.mapTo(mutableSetOf()) { it.taskId }) {
                val removed = pending.remove(id)
                if (removed != null) {
                    releaseLeaseLocked(removed.lease)?.let { leasesToClose += it }
                    pausedProgress[id] = removed.resume ?: PausedProgress()
                    updateTask(id) { it.copy(status = OfflineDownloadStatus.PAUSED, error = null, canRetry = false) }
                    pausedIds += id
                } else if (id == activeTaskId) {
                    cancelledActiveId = id
                    cancelledActiveJob = activeJob
                    activeTaskId = null
                    activeJob = null
                    pauseRequested.add(id)
                    if (id !in pausedProgress) pausedProgress[id] = PausedProgress()
                    updateTask(id) { it.copy(status = OfflineDownloadStatus.PAUSED, error = null, canRetry = false) }
                    pausedIds += id
                }
            }
        }
        if (pausedIds.isEmpty()) return 0
        if (leasesToClose.isNotEmpty()) closeLeasesAsync(leasesToClose)
        val activeId = cancelledActiveId
        val activeJob = cancelledActiveJob
        if (activeId != null && activeJob != null) {
            activeJob.cancel()
            activeJob.join()
            queueLock.withLock { pauseRequested.remove(activeId) }
        }
        val records = queueLock.withLock {
            pausedIds.mapNotNull { id ->
                val task = mutableState.value.tasks.firstOrNull {
                    it.taskId == id && it.status == OfflineDownloadStatus.PAUSED
                }
                val spec = retryable[id]
                if (task != null && spec != null) OfflinePausedDownload(
                    workKey = spec.workKey,
                    pluginName = spec.pluginName,
                    item = spec.item,
                    chapter = spec.chapter,
                    chapterIndex = spec.chapterIndex,
                    completedPages = task.completedPages,
                    totalPages = task.totalPages,
                ) else null
            }
        }
        for (record in records) {
            try {
                store.savePausedDownload(record)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
        return pausedIds.size
    }

    suspend fun resume(workKey: MediaLibraryWorkKey, chapterId: String): Boolean {
        val id = downloadTaskId(workKey, chapterId)
        var spec: RetrySpec? = null
        var progress: PausedProgress? = null
        queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock
            val task = mutableState.value.tasks.firstOrNull { it.taskId == id } ?: return@withLock
            if (task.status != OfflineDownloadStatus.PAUSED || id == activeTaskId || id in pending) return@withLock
            spec = retryable[id]
            progress = pausedProgress[id]
        }
        val resumeSpec = spec ?: return false
        val resumeProgress = progress ?: return false
        val added = enqueueInternal(
            workKey = resumeSpec.workKey,
            pluginName = resumeSpec.pluginName,
            item = resumeSpec.item,
            chapters = listOf(resumeSpec.chapterIndex to resumeSpec.chapter),
            session = resumeSpec.session,
            retainSession = resumeSpec.retainSession,
            resume = resumeProgress,
        )
        if (added <= 0) return false
        queueLock.withLock {
            pausedProgress.remove(id)
            pauseRequested.remove(id)
        }
        try {
            store.deletePausedDownload(workKey, chapterId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        return true
    }

    /**
     * Resumes paused tasks in their current queue order. Restored tasks without a live session
     * stay paused and are reported by the returned count being smaller than the paused snapshot.
     */
    suspend fun resumeAll(): Int {
        val paused = queueLock.withLock {
            if (closed || !lifetime.isActive) emptyList()
            else mutableState.value.tasks
                .filter { it.status == OfflineDownloadStatus.PAUSED }
                .map { it.workKey to it.chapterId }
        }
        var resumed = 0
        for ((workKey, chapterId) in paused) {
            if (resume(workKey, chapterId)) resumed++
        }
        return resumed
    }

    suspend fun cancel(workKey: MediaLibraryWorkKey, chapterId: String) {
        val id = downloadTaskId(workKey, chapterId)
        var leaseToClose: MediaSourceSession? = null
        var changed = false
        queueLock.withLock {
            val currentTask = mutableState.value.tasks.firstOrNull { it.taskId == id }
            val removed = pending.remove(id)
            val wasActive = activeTaskId == id
            val wasPaused = currentTask?.status == OfflineDownloadStatus.PAUSED
            if (removed != null || wasActive || wasPaused) {
                if (wasActive) {
                    activeTaskId = null
                    activeJob?.cancel()
                    activeJob = null
                }
                pauseRequested.remove(id)
                pausedProgress.remove(id)
                val canRetry = id in retryable
                updateTask(id) {
                    if (it.isActive || it.status == OfflineDownloadStatus.PAUSED) {
                        it.copy(status = OfflineDownloadStatus.CANCELLED, canRetry = canRetry)
                    } else it
                }
                removed?.let { leaseToClose = releaseLeaseLocked(it.lease) }
                changed = true
            }
        }
        if (!changed) return
        leaseToClose?.let { closeLeasesAsync(listOf(it)) }
        try {
            store.deletePausedDownload(workKey, chapterId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    suspend fun cancelAll(): Int {
        var cancelledCount = 0
        val leasesToClose = mutableListOf<MediaSourceSession>()
        val pausedToDelete = mutableListOf<Pair<MediaLibraryWorkKey, String>>()
        queueLock.withLock {
            val removed = pending.values.toList()
            pending.clear()
            val cancelledIds = mutableSetOf<String>()
            removed.forEach { cancelledIds += it.task.taskId }
            val activeId = activeTaskId
            if (activeId != null) {
                activeTaskId = null
                activeJob?.cancel()
                activeJob = null
                cancelledIds += activeId
            }
            pausedProgress.clear()
            pauseRequested.clear()
            val pausedTasks = mutableState.value.tasks.filter { it.status == OfflineDownloadStatus.PAUSED }
            pausedTasks.forEach { cancelledIds += it.taskId }
            pausedToDelete += pausedTasks.map { it.workKey to it.chapterId }
            cancelledCount = cancelledIds.size
            if (cancelledIds.isNotEmpty()) {
                mutableState.update { current ->
                    var finished = 0
                    val tasks = current.tasks.mapNotNull { task ->
                        val updated = if (task.isActive || task.status == OfflineDownloadStatus.PAUSED) {
                            task.copy(status = OfflineDownloadStatus.CANCELLED, canRetry = task.taskId in retryable)
                        } else {
                            task
                        }
                        updated.takeIf { it.isActive || ++finished <= MAX_FINISHED_TASKS }
                    }
                    current.copy(tasks = tasks)
                }
            }
            removed.mapNotNullTo(leasesToClose) { releaseLeaseLocked(it.lease) }
        }
        if (leasesToClose.isNotEmpty()) closeLeasesAsync(leasesToClose)
        for ((key, chapterId) in pausedToDelete) {
            try {
                store.deletePausedDownload(key, chapterId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
        return cancelledCount
    }

    /**
     * Requeues every retryable failed or cancelled task in current queue order.
     * Paused, active, completed, or task-without-live-session entries remain unchanged.
     */
    fun retryAll(): Int {
        val targets = queueLock.withLock {
            if (closed || !lifetime.isActive) emptyList()
            else mutableState.value.tasks
                .filter { (it.status == OfflineDownloadStatus.FAILED || it.status == OfflineDownloadStatus.CANCELLED) &&
                    it.taskId != activeTaskId && it.taskId !in pending && it.taskId in retryable }
                .map { it.workKey to it.chapterId }
        }
        return targets.count { (workKey, chapterId) -> retry(workKey, chapterId) }
    }

    fun retry(workKey: MediaLibraryWorkKey, chapterId: String): Boolean {
        val id = downloadTaskId(workKey, chapterId)
        val spec = queueLock.withLock {
            if (closed || !lifetime.isActive) return@withLock null
            if (id == activeTaskId || id in pending) return@withLock null
            retryable[id]
        } ?: return false
        val added = enqueue(
            workKey = spec.workKey,
            pluginName = spec.pluginName,
            item = spec.item,
            chapters = listOf(spec.chapterIndex to spec.chapter),
            session = spec.session,
            retainSession = spec.retainSession,
        )
        if (added > 0) return true
        queueLock.withLock {
            if (id != activeTaskId && id !in pending) {
                retryable.remove(id)
                updateTask(id) { if (!it.isActive) it.copy(canRetry = false) else it }
            }
        }
        return false
    }

    fun clearFinished() {
        queueLock.withLock {
            val activeIds = mutableState.value.tasks.asSequence()
                .filter { it.isActive || it.status == OfflineDownloadStatus.PAUSED }
                .map { it.taskId }.toSet()
            retryable.keys.retainAll(activeIds)
            mutableState.update { current ->
                current.copy(tasks = current.tasks.filter { it.taskId in activeIds })
            }
        }
    }

    suspend fun close() = withContext(NonCancellable) {
        val leasesToClose = queueLock.withLock {
            closed = true
            val removed = pending.values.toList()
            pending.clear()
            retryable.clear()
            pausedProgress.clear()
            pauseRequested.clear()
            activeJob?.cancel()
            removed.mapNotNull { releaseLeaseLocked(it.lease) }
        }
        closeResources(
            { lifetime.cancelAndJoin() },
            *leasesToClose.map { lease -> suspend { lease.close() } }.toTypedArray(),
        )
    }

    private fun deletePausedRowsAsync(rows: List<Pair<MediaLibraryWorkKey, String>>) {
        if (rows.isEmpty()) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                for ((key, chapterId) in rows) {
                    runCatching { store.deletePausedDownload(key, chapterId) }
                }
            }
        }
    }

    private fun closeLeasesAsync(leases: List<MediaSourceSession>) {
        if (leases.isEmpty()) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                runCatching {
                    closeResources(*leases.map { lease -> suspend { lease.close() } }.toTypedArray())
                }
            }
        }
    }

    private fun pruneRetryableLocked() {
        val limit = MAX_FINISHED_TASKS + pending.size + pausedProgress.size + 1
        while (retryable.size > limit) {
            val oldestKey = retryable.keys.firstOrNull { it != activeTaskId && it !in pending && it !in pausedProgress } ?: break
            retryable.remove(oldestKey)
        }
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
        val resume = entry.resume
        var contentLoaded = resume?.contentLoaded == true
        var contentText: String? = if (contentLoaded) resume?.text else null
        var imagePages: List<Page> = if (contentLoaded) resume?.imagePages.orEmpty() else emptyList()
        val pages = if (contentLoaded) resume?.pages?.toMutableList() ?: mutableListOf() else mutableListOf<OfflineChapterPage>()
        updateActive(taskId) { it.copy(status = OfflineDownloadStatus.DOWNLOADING, error = null) }
        try {
            currentCoroutineContext().ensureActive()
            if (!contentLoaded) {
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
                contentText = content.text
                imagePages = content.images
                contentLoaded = true
                updateActive(taskId) { it.copy(totalPages = imagePages.size, completedPages = 0) }
            } else {
                updateActive(taskId) { it.copy(totalPages = imagePages.size, completedPages = pages.size) }
            }
            val coverBytes = entry.item.coverUrl?.takeIf { it.isNotBlank() }?.let { coverUrl ->
                val hasStoredCover = try {
                    store.hasCover(entry.task.workKey)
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
                        kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                            session.imageBytes(approved.url, approved.headers)
                                .takeIf { it.isNotEmpty() && it.size <= MAX_OFFLINE_COVER_BYTES }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            if (coverBytes != null) preview.value = entry.task.workKey to coverBytes
            for (page in imagePages.drop(pages.size)) {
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
            currentCoroutineContext().ensureActive()
            store.saveChapter(
                workKey = entry.task.workKey,
                pluginName = entry.pluginName,
                item = entry.item,
                chapter = entry.chapter,
                chapterIndex = entry.task.chapterIndex,
                textContent = contentText,
                pages = pages,
                coverBytes = coverBytes,
            )
            queueLock.withLock {
                pausedProgress.remove(taskId)
                pauseRequested.remove(taskId)
            }
            updateActive(taskId, finished = true, removeRetryable = true) {
                it.copy(
                    status = OfflineDownloadStatus.COMPLETED,
                    completedPages = pages.size,
                    totalPages = imagePages.size,
                    error = null,
                    canRetry = false,
                )
            }
        } catch (cancelled: CancellationException) {
            val paused = queueLock.withLock {
                if (pauseRequested.remove(taskId)) {
                    pausedProgress[taskId] = PausedProgress(
                        contentLoaded = contentLoaded,
                        text = contentText,
                        imagePages = imagePages,
                        pages = pages.toList(),
                    )
                    updateTask(taskId) { task ->
                        if (task.isActive || task.status == OfflineDownloadStatus.PAUSED) task.copy(
                            status = OfflineDownloadStatus.PAUSED,
                            completedPages = pages.size,
                            totalPages = if (contentLoaded) imagePages.size else 0,
                            error = null,
                            canRetry = false,
                        ) else task
                    }
                    true
                } else false
            }
            if (!paused) {
                updateActive(taskId, finished = true) {
                    it.copy(status = OfflineDownloadStatus.CANCELLED, canRetry = taskId in retryable)
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            queueLock.withLock { pauseRequested.remove(taskId) }
            updateActive(taskId, finished = true) {
                it.copy(
                    status = OfflineDownloadStatus.FAILED,
                    error = (failure.message ?: failure.toString()).take(400),
                    canRetry = taskId in retryable,
                )
            }
        } finally {
            preview.value = null
        }
    }

    private fun updateActive(
        taskId: String,
        finished: Boolean = false,
        removeRetryable: Boolean = false,
        edit: (OfflineDownloadTask) -> OfflineDownloadTask,
    ) {
        queueLock.withLock {
            // The single worker joins this job before starting another, even after cancellation.
            if (activeTaskId != taskId) return@withLock
            if (finished) activeTaskId = null
            if (removeRetryable) retryable.remove(taskId)
            updateTask(taskId, edit)
        }
    }

    private fun updateTask(taskId: String, edit: (OfflineDownloadTask) -> OfflineDownloadTask) {
        mutableState.update { current ->
            var finished = 0
            val tasks = current.tasks.mapNotNull { task ->
                val updated = if (task.taskId == taskId) edit(task) else task
                updated.takeIf {
                    it.isActive || it.status == OfflineDownloadStatus.PAUSED || ++finished <= MAX_FINISHED_TASKS
                }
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
