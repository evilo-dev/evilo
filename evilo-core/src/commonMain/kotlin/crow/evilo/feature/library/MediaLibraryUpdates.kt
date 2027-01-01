package crow.evilo.feature.library

import crow.evilo.app.PluginSessionConnector
import crow.evilo.architecture.LatestOperation
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaKind
import crow.evilo.model.isMediaMetadataText
import crow.evilo.network.ktor.supportsConcurrentPluginRuntime
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginCatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class LibraryUpdateFailure(val work: MediaLibraryWorkSnapshot, val issue: LibraryIssue)

data class LibraryUpdateCheck(
    val running: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val newChapters: Int = 0,
    val failureCount: Int = 0,
    val failures: List<LibraryUpdateFailure> = emptyList(),
    val storageFailure: Boolean = false,
    val checked: Boolean = false,
    val kind: MediaKind? = null,
)

/** Fixed worker count, with no barrier between unrelated installations. */
internal suspend fun <T> checkLibraryGroups(groups: Collection<T>, parallelism: Int, check: suspend (T) -> Unit) {
    require(parallelism > 0)
    if (parallelism == 1 || groups.size <= 1) {
        for (group in groups) {
            currentCoroutineContext().ensureActive()
            check(group)
        }
        return
    }
    coroutineScope {
        val pending = groups.iterator()
        val lock = Mutex()
        List(minOf(groups.size, parallelism)) {
            async {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val group = lock.withLock { if (pending.hasNext()) pending.next() else return@async }
                    check(group)
                }
            }
        }.awaitAll()
    }
}

/** This controller never calls AppPluginController.open or reads its active session. */
class MediaLibraryUpdates(
    private val library: MediaLibraryStore,
    private val catalog: PluginCatalogRepository,
    private val sessions: PluginSessionConnector,
    parentScope: CoroutineScope,
) {
    private val operation = LatestOperation(parentScope)
    private val mutableState = MutableStateFlow(LibraryUpdateCheck())
    val state = mutableState.asStateFlow()

    fun refresh(kind: MediaKind? = null) {
        if (state.value.running) return
        operation.launch(onStart = { mutableState.value = LibraryUpdateCheck(running = true, kind = kind) },
            onFailure = { mutableState.update { it.copy(storageFailure = true) } },
            onFinish = { mutableState.update { it.copy(running = false, checked = true) } }) {
            val favorites = library.favoritesForRefresh().let { all ->
                if (kind == null) all else all.filter { it.work.key.mediaId.kind == kind }
            }
            mutableState.update { it.copy(total = favorites.size) }
            val groups = favorites.groupBy { it.work.key.installationKey }.values
            checkLibraryGroups(groups, if (supportsConcurrentPluginRuntime) 2 else 1, ::checkGroup)
        }
    }

    private suspend fun checkGroup(group: List<MediaLibraryFavorite>) {
        val allowed = group.mapNotNull { favorite ->
            val resolved = catalog.resolveLibraryInstallation(favorite.work.key)
            val issue = resolved.issue ?: if (favorite.work.reopenReference == null) LibraryIssue(LibraryFailure.NO_PUBLIC_REFERENCE) else null
            if (issue != null) { finish(favorite, issue); null } else favorite to checkNotNull(resolved.installation)
        }
        if (allowed.isEmpty()) return
        val installation = allowed.first().second
        val subscription = catalog.state.value.subscriptions.firstOrNull { it.id == installation.sourceId && it.enabled }
        val kinds = allowed.map { it.first.work.key.mediaId.kind }.toSet()
        fun changed() = subscription == null || catalog.state.value.subscriptions.none { it === subscription } ||
            kinds.any { !catalog.isCurrentInstallation(installation, it) }
        if (subscription == null || allowed.any { it.second !== installation } || changed()) {
            allowed.forEach { (favorite, _) -> finish(favorite, changedIssue(favorite)) }
            return
        }
        var completed = 0
        fun finishRemaining() {
            val installationChanged = changed()
            for (index in completed until allowed.size) {
                val favorite = allowed[index].first
                finish(favorite, if (installationChanged) changedIssue(favorite) else LibraryIssue(LibraryFailure.REQUEST_FAILED))
            }
            completed = allowed.size
        }
        coroutineScope {
            val checking = async {
                var session: MediaSourceSession? = null
                try {
                    // Retain ownership inside the timeout so a session delivered just as it
                    // expires is still closed by finally.
                    val opened = withTimeoutOrNull(60_000L) {
                        sessions.connectForChapterCheck(installation.plugin, installation.release, installation.allowHttp,
                            checkNotNull(installation.approvedManifestSha256)).also { session = it }
                    } ?: error("Opening the pinned installation timed out.")
                    currentCoroutineContext().ensureActive()
                    require(opened.verifiedManifestSha256 == installation.approvedManifestSha256 &&
                        opened.verifiedPublisherId == allowed.first().first.work.key.publisherId)
                    for ((favorite, _) in allowed) {
                        fun report(issue: LibraryIssue?, added: Int = 0) {
                            finish(favorite, issue, added)
                            completed++
                        }
                        currentCoroutineContext().ensureActive()
                        if (changed()) break
                        val fetched = withTimeoutOrNull(60_000L) { fetch(favorite.work, opened) }
                            ?: FetchedChapters.Failed(LibraryFailure.REQUEST_FAILED)
                        currentCoroutineContext().ensureActive()
                        if (changed()) break
                        if (fetched is FetchedChapters.Failed) { report(LibraryIssue(fetched.reason)); continue }
                        check(fetched is FetchedChapters.Complete)
                        val chapters = fetched.chapters
                        val work = favorite.work
                        val artwork = fetched.cover?.let { url ->
                            // Missing legacy covers can be populated during an explicit update check.
                            // Keep this optional request outside the catalog/storage transaction.
                            try {
                                if (library.workCover(work.key) != null) null else withTimeoutOrNull(5_000L) {
                                    val request = opened.approveImageRequest(url, emptyMap())
                                    val bytes = opened.imageBytes(request.url, request.headers)
                                    opened.approveImageRequest(url, emptyMap())
                                    bytes.takeIf { it.size in 1..MAX_LIBRARY_COVER_BYTES }
                                }
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                        }
                        val committed = catalog.commitIfCurrent(installation, subscription, work.key.mediaId.kind) {
                            currentCoroutineContext().ensureActive()
                            // Only network work is timed. Once the local transaction starts, publish
                            // its outcome before cancellation can classify this work as unfinished.
                            withContext(NonCancellable) {
                                try {
                                    val added = library.applyChapterList(work.key, favorite.generation, chapters)
                                    if (added != null && artwork != null) {
                                        try { library.saveWorkCover(work.key, artwork) }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (_: Exception) { /* A cover is not a chapter update. */ }
                                    }
                                    report(null, added ?: 0)
                                } catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { report(LibraryIssue(LibraryFailure.STORAGE_FAILED)) }
                            }
                        }
                        if (!committed) report(changedIssue(favorite))
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Unfinished works are reported after the session closes. */ }
                finally {
                    withContext(NonCancellable) {
                        try { session?.close() } catch (_: Exception) { /* Never write a second outcome for a checked work. */ }
                    }
                }
            }
            val watch = launch {
                catalog.state.first { changed() }
                checking.cancel()
            }
            try { checking.join() } finally { watch.cancel() }
            finishRemaining()
        }
    }

    private sealed interface FetchedChapters {
        data class Complete(val chapters: List<MediaLibraryChapter>, val cover: String?) : FetchedChapters
        data class Failed(val reason: LibraryFailure) : FetchedChapters
    }

    private suspend fun fetch(work: MediaLibraryWorkSnapshot, session: MediaSourceSession): FetchedChapters {
        val kind = work.key.mediaId.kind
        return try {
            if (!session.supportsCompleteChapterList(kind)) return FetchedChapters.Failed(LibraryFailure.INCOMPLETE_CHAPTERS)
            val item = work.reopenItem(session) ?: return FetchedChapters.Failed(LibraryFailure.NO_PUBLIC_REFERENCE)
            val result = session.source.execute(PluginOperation(PluginOperationKind.DETAILS, kind, item = item))
            currentCoroutineContext().ensureActive()
            if (result.access.any { it.status != PluginAccessStatus.READY }) return FetchedChapters.Failed(LibraryFailure.NEEDS_ACCESS)
            val details = result.details ?: return FetchedChapters.Failed(LibraryFailure.REQUEST_FAILED)
            if (details.id != work.key.mediaId) return FetchedChapters.Failed(LibraryFailure.REQUEST_FAILED)
            if (details.accessRequirements.isNotEmpty()) return FetchedChapters.Failed(LibraryFailure.NEEDS_ACCESS)
            if (result.hasNextPage) return FetchedChapters.Failed(LibraryFailure.INCOMPLETE_CHAPTERS)
            val chapters = session.source.execute(PluginOperation(PluginOperationKind.CHAPTERS, kind, item = details))
            currentCoroutineContext().ensureActive()
            if (chapters.access.any { it.status != PluginAccessStatus.READY }) return FetchedChapters.Failed(LibraryFailure.NEEDS_ACCESS)
            if (chapters.hasNextPage || chapters.chapters.any { it.itemId != work.key.mediaId || !mediaLibraryOpaqueId(it.id) } ||
                chapters.chapters.distinctBy { it.id }.size != chapters.chapters.size)
                return FetchedChapters.Failed(LibraryFailure.INCOMPLETE_CHAPTERS)
            FetchedChapters.Complete(chapters.chapters.map { chapter ->
                MediaLibraryChapter(chapter.id, chapter.title.takeIf { isMediaMetadataText(it) }.orEmpty())
            }, details.coverUrl?.takeIf { it.isNotBlank() })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { FetchedChapters.Failed(LibraryFailure.REQUEST_FAILED) }
    }

    private fun changedIssue(favorite: MediaLibraryFavorite) = catalog.resolveLibraryInstallation(favorite.work.key).issue
        ?: LibraryIssue(LibraryFailure.SOURCE_CHANGED)

    private fun finish(favorite: MediaLibraryFavorite, issue: LibraryIssue?, added: Int = 0) = mutableState.update { state ->
        state.copy(completed = state.completed + 1, newChapters = state.newChapters + added,
            failureCount = state.failureCount + if (issue == null) 0 else 1,
            failures = if (issue == null || state.failures.size >= 100) state.failures
            else state.failures + LibraryUpdateFailure(favorite.work, issue))
    }

    suspend fun close() = operation.close()
}
