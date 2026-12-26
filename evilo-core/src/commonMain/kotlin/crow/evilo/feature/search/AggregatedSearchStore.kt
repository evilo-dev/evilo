package crow.evilo.feature.search

import crow.evilo.app.PluginSessionConnector
import crow.evilo.architecture.LatestOperation
import crow.evilo.architecture.closeResources
import crow.evilo.feature.library.checkLibraryGroups
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.supportsConcurrentPluginRuntime
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.plugin.catalog.installationOrderTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class AggregatedPluginSearchStatus { LOADING, READY, NEEDS_ACCESS, ERROR }

data class AggregatedPluginGroup(
    val installationKey: String,
    val sourceId: String,
    val pluginId: String,
    val pluginName: String,
    val sourceName: String,
    val kind: MediaKind,
    val status: AggregatedPluginSearchStatus,
    val items: List<MediaItem> = emptyList(),
    val page: Int = 0,
    val hasNextPage: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val session: MediaSourceSession? = null,
)

data class AggregatedSearchState(
    val kind: MediaKind = MediaKind.MANGA,
    val query: String = "",
    val submittedQuery: String = "",
    val searching: Boolean = false,
    val totalPlugins: Int = 0,
    val completedPlugins: Int = 0,
    val groups: List<AggregatedPluginGroup> = emptyList(),
) {
    val totalItems: Int get() = groups.sumOf { it.items.size }
}

/** Searches across multiple installed plugins concurrently using isolated read-only search sessions. */
class AggregatedSearchStore(
    private val catalog: PluginCatalogRepository,
    private val sessions: PluginSessionConnector,
    parentScope: CoroutineScope,
    private val perPluginTimeoutMs: Long = 30_000L,
) {
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val operations = LatestOperation(scope)
    private val groupRequests = SupervisorJob(lifetime)
    private val groupScope = CoroutineScope(scope.coroutineContext + groupRequests)
    private val sessionMutex = Mutex()
    private val activeSessions = mutableMapOf<String, MediaSourceSession>()
    private val mutableState = MutableStateFlow(AggregatedSearchState())
    val state = mutableState.asStateFlow()
    private var closed = false

    fun setKind(kind: MediaKind) {
        if (closed || state.value.kind == kind) return
        val pendingQuery = state.value.submittedQuery
        mutableState.update { it.copy(kind = kind) }
        if (pendingQuery.isNotBlank()) search(kind, pendingQuery)
    }

    fun editQuery(query: String) {
        if (closed) return
        mutableState.update { it.copy(query = query.take(200)) }
    }

    fun search(kind: MediaKind, rawQuery: String) {
        if (closed) return
        val normalized = rawQuery.trim().take(200)
        if (normalized.isEmpty()) {
            clear(kind)
            return
        }
        val targets = eligibleInstallations(kind)
        val initialGroups = targets.map { (inst, sourceName) ->
            AggregatedPluginGroup(
                installationKey = inst.key,
                sourceId = inst.sourceId,
                pluginId = inst.plugin.id,
                pluginName = inst.plugin.name,
                sourceName = sourceName,
                kind = kind,
                status = AggregatedPluginSearchStatus.LOADING,
            )
        }
        operations.launch(
            onStart = {
                groupRequests.cancelChildren()
                mutableState.value = AggregatedSearchState(
                    kind = kind,
                    query = normalized,
                    submittedQuery = normalized,
                    searching = targets.isNotEmpty(),
                    totalPlugins = targets.size,
                    completedPlugins = 0,
                    groups = initialGroups,
                )
            },
            onFailure = { failure ->
                val message = failure.message?.takeIf { it.isNotBlank() }?.take(500)
                mutableState.update { current ->
                    val groups = current.groups.map { group ->
                        if (group.status == AggregatedPluginSearchStatus.LOADING)
                            group.copy(status = AggregatedPluginSearchStatus.ERROR, error = message, loadingMore = false)
                        else group
                    }
                    current.copy(searching = false, groups = groups,
                        completedPlugins = groups.count { it.status != AggregatedPluginSearchStatus.LOADING }.coerceAtMost(current.totalPlugins))
                }
            },
            onFinish = {
                mutableState.update { it.copy(searching = false) }
            },
        ) {
            groupRequests.children.toList().joinAll()
            currentCoroutineContext().ensureActive()
            closeAllSessions()
            if (targets.isEmpty()) return@launch
            val parallelism = if (supportsConcurrentPluginRuntime) 2 else 1
            checkLibraryGroups(targets, parallelism) { (inst, _) ->
                searchSinglePlugin(inst, kind, normalized)
            }
        }
    }

    fun retryPlugin(installationKey: String) {
        if (closed) return
        val current = state.value
        val query = current.submittedQuery.takeIf { it.isNotBlank() } ?: return
        if (current.groups.none { it.installationKey == installationKey && it.status == AggregatedPluginSearchStatus.ERROR }) return
        val inst = catalog.state.value.installed.firstOrNull { it.key == installationKey } ?: return
        updateGroup(installationKey) { it.copy(status = AggregatedPluginSearchStatus.LOADING, error = null) }
        groupScope.launch {
            searchSinglePlugin(inst, current.kind, query, incrementCompleted = false)
        }
    }

    fun loadMore(installationKey: String) {
        if (closed) return
        val current = state.value
        val group = current.groups.firstOrNull { it.installationKey == installationKey } ?: return
        val session = group.session ?: return
        if (group.loadingMore || !group.hasNextPage || group.status != AggregatedPluginSearchStatus.READY) return
        val nextPage = group.page + 1
        val query = current.submittedQuery
        val kind = group.kind
        updateGroup(installationKey) { it.copy(loadingMore = true, error = null) }
        groupScope.launch {
            try {
                val result = withTimeoutOrNull(perPluginTimeoutMs) {
                    session.source.execute(PluginOperation(PluginOperationKind.SEARCH, kind, query, nextPage))
                } ?: error("Search request timed out.")
                currentCoroutineContext().ensureActive()
                if (result.access.any { it.status != PluginAccessStatus.READY }) {
                    releaseSession(installationKey, session)
                    updateGroup(installationKey) {
                        it.copy(
                            loadingMore = false,
                            status = AggregatedPluginSearchStatus.NEEDS_ACCESS,
                            hasNextPage = false,
                            error = null,
                            session = null,
                        )
                    }
                    return@launch
                }
                updateGroup(installationKey) { latest ->
                    val merged = (latest.items + result.items).distinctBy { it.id }
                    val progressed = merged.size > latest.items.size
                    latest.copy(
                        items = merged,
                        page = nextPage,
                        hasNextPage = result.hasNextPage && progressed,
                        loadingMore = false,
                        error = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                updateGroup(installationKey) {
                    it.copy(loadingMore = false, error = (failure.message ?: failure.toString()).take(500))
                }
            }
        }
    }

    fun clear(kind: MediaKind = state.value.kind) {
        if (closed) return
        operations.launch(
            onStart = {
                groupRequests.cancelChildren()
                mutableState.value = AggregatedSearchState(kind = kind)
            },
            onFailure = {},
        ) {
            groupRequests.children.toList().joinAll()
            currentCoroutineContext().ensureActive()
            closeAllSessions()
        }
    }

    suspend fun awaitIdle() = operations.awaitIdle()

    suspend fun close() = withContext(NonCancellable) {
        if (closed) return@withContext
        closed = true
        groupRequests.cancelAndJoin()
        operations.close()
        closeAllSessions()
        lifetime.cancelAndJoin()
    }

    private suspend fun searchSinglePlugin(
        inst: InstalledPlugin,
        kind: MediaKind,
        query: String,
        incrementCompleted: Boolean = true,
    ) {
        var session: MediaSourceSession? = null
        var keepSession = false
        try {
            val approvedDigest = inst.approvedManifestSha256
                ?: error("Review and reinstall this legacy plugin before searching.")
            if (catalog.installationBlockReason(inst, kind) != null || !catalog.isCurrentInstallation(inst, kind)) {
                error("Installed plugin release is unavailable.")
            }
            val opened = withTimeoutOrNull(perPluginTimeoutMs) {
                sessions.connectForSearch(inst.plugin, inst.release, inst.allowHttp, approvedDigest)
            } ?: error("Connecting to plugin timed out.")
            session = opened
            currentCoroutineContext().ensureActive()
            require(opened.verifiedManifestSha256 == approvedDigest) {
                "Signed manifest changed from approved installation."
            }
            val result = withTimeoutOrNull(perPluginTimeoutMs) {
                opened.source.execute(PluginOperation(PluginOperationKind.SEARCH, kind, query, page = 1))
            } ?: error("Search request timed out.")
            currentCoroutineContext().ensureActive()

            if (result.access.any { it.status != PluginAccessStatus.READY }) {
                updateGroup(inst.key) {
                    it.copy(status = AggregatedPluginSearchStatus.NEEDS_ACCESS, items = emptyList(), hasNextPage = false, session = null)
                }
            } else {
                val items = result.items.distinctBy { it.id }
                val shouldKeep = items.isNotEmpty() || result.hasNextPage
                if (shouldKeep) {
                    retainSession(inst.key, opened)
                    keepSession = true
                    currentCoroutineContext().ensureActive()
                }
                updateGroup(inst.key) {
                    it.copy(
                        status = AggregatedPluginSearchStatus.READY,
                        items = items,
                        page = 1,
                        hasNextPage = result.hasNextPage,
                        error = null,
                        session = if (shouldKeep) opened else null,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            updateGroup(inst.key) {
                it.copy(
                    status = AggregatedPluginSearchStatus.ERROR,
                    error = (failure.message ?: failure.toString()).take(500),
                    session = null,
                )
            }
        } finally {
            if (!keepSession && session != null) {
                withContext(NonCancellable) {
                    runCatching { session.close() }
                }
            }
            if (incrementCompleted && currentCoroutineContext().isActive) {
                mutableState.update { it.copy(completedPlugins = (it.completedPlugins + 1).coerceAtMost(it.totalPlugins)) }
            }
        }
    }

    private suspend fun retainSession(key: String, session: MediaSourceSession) {
        val previous = sessionMutex.withLock {
            val prev = activeSessions[key]
            activeSessions[key] = session
            prev
        }
        if (previous != null && previous !== session) {
            withContext(NonCancellable) { runCatching { previous.close() } }
        }
    }

    private suspend fun releaseSession(key: String, session: MediaSourceSession) {
        val removed = sessionMutex.withLock {
            if (activeSessions[key] === session) activeSessions.remove(key) else null
        }
        if (removed != null) {
            withContext(NonCancellable) { runCatching { removed.close() } }
        }
    }

    private suspend fun closeAllSessions() = withContext(NonCancellable) {
        val toClose = sessionMutex.withLock {
            val list = activeSessions.values.toList()
            activeSessions.clear()
            list
        }
        if (toClose.isNotEmpty()) {
            closeResources(*toClose.map { s -> suspend { s.close() } }.toTypedArray())
        }
    }

    private fun updateGroup(key: String, edit: (AggregatedPluginGroup) -> AggregatedPluginGroup) {
        mutableState.update { current ->
            val updated = current.groups.map { if (it.installationKey == key) edit(it) else it }
            current.copy(groups = updated)
        }
    }

    private fun eligibleInstallations(kind: MediaKind): List<Pair<InstalledPlugin, String>> {
        val repo = catalog.state.value
        val enabledSources = repo.subscriptions.filter { it.enabled }.map { it.id }.toSet()
        val eligible = repo.installed.filter { inst ->
            inst.sourceId in enabledSources &&
                kind in inst.release.kinds &&
                (repo.showNsfw || (!inst.plugin.nsfw && !repo.isPluginNsfw(inst.plugin.id))) &&
                catalog.installationBlockReason(inst, kind) == null
        }
        val selected = if (!repo.mergeDuplicatePlugins) {
            eligible
        } else {
            eligible.groupBy { it.plugin.id }.values.map { copies ->
                val preferredKey = repo.preferredInstallations[copies.first().plugin.id]
                copies.firstOrNull { it.key == preferredKey }
                    ?: copies.minWith(compareBy<InstalledPlugin> { installationOrderTime(it.installedAt) }.thenBy { it.key })
            }
        }
        return selected
            .sortedWith(compareBy<InstalledPlugin> { it.plugin.name.lowercase() }.thenBy { it.key })
            .map { inst -> inst to (repo.sourceDisplayNames[inst.sourceId] ?: inst.sourceId) }
    }
}
