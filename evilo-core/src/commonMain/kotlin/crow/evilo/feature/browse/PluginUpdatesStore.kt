package crow.evilo.feature.browse

import crow.evilo.app.AppPluginController
import crow.evilo.architecture.LatestOperation
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginBlock
import crow.evilo.plugin.catalog.PluginBlockCode
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.fingerprint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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

data class PluginUpdateCandidate(
    val installationKey: String,
    val pluginName: String,
    val sourceName: String,
    val installation: InstalledPlugin,
    val listing: CatalogListing,
    val recommended: PluginRelease,
    val fromVersion: String,
    val toVersion: String,
    val publishedAt: String,
    val releaseNotes: String?,
    val officialSigner: Boolean,
    val signerFingerprint: String?,
    val block: PluginBlock? = null,
) {
    val publisherChanged: Boolean get() = block?.code == PluginBlockCode.PUBLISHER_CHANGED
    val blocked: Boolean get() = block != null
}

data class PluginBatchUpdateProgress(
    val running: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val currentPluginName: String = "",
    val succeeded: Int = 0,
    val failed: Map<String, String> = emptyMap(),
)

data class PluginUpdatesState(
    val candidates: List<PluginUpdateCandidate> = emptyList(),
    /** Explicitly approved third-party releases: installationKey -> approved versionCode. */
    val approvedThirdParty: Map<String, Long> = emptyMap(),
    val progress: PluginBatchUpdateProgress = PluginBatchUpdateProgress(),
) {
    fun isApprovable(candidate: PluginUpdateCandidate): Boolean =
        !candidate.blocked && (candidate.officialSigner || approvedThirdParty[candidate.installationKey] == candidate.recommended.versionCode)

    val readyToBatchUpdate: List<PluginUpdateCandidate> get() = candidates.filter(::isApprovable)
}

/** Coordinates batch update discovery, third-party approval tracking, and sequential installation. */
class PluginUpdatesStore(
    private val repository: PluginCatalogRepository,
    private val connections: AppPluginController,
    parentScope: CoroutineScope,
) {
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val operations = LatestOperation(scope)
    private val mutableState = MutableStateFlow(PluginUpdatesState(candidates = computeCandidates(repository.state.value)))
    val state = mutableState.asStateFlow()
    private var closed = false

    init {
        scope.launch {
            repository.state.collect { repo ->
                val candidates = computeCandidates(repo)
                mutableState.update { current ->
                    val retainedApprovals = current.approvedThirdParty.filter { (key, versionCode) ->
                        candidates.any { it.installationKey == key && it.recommended.versionCode == versionCode && !it.officialSigner && !it.blocked }
                    }
                    current.copy(candidates = candidates, approvedThirdParty = retainedApprovals)
                }
            }
        }
    }

    fun setThirdPartyApproval(installationKey: String, versionCode: Long, approved: Boolean) {
        if (closed || state.value.progress.running) return
        mutableState.update { current ->
            val next = if (approved) {
                val candidate = current.candidates.firstOrNull {
                    it.installationKey == installationKey && it.recommended.versionCode == versionCode && !it.officialSigner && !it.blocked
                } ?: return@update current
                current.approvedThirdParty + (candidate.installationKey to candidate.recommended.versionCode)
            } else {
                current.approvedThirdParty - installationKey
            }
            current.copy(approvedThirdParty = next)
        }
    }

    fun updateAllApproved() {
        if (closed || state.value.progress.running) return
        val targets = state.value.readyToBatchUpdate
        if (targets.isEmpty()) return
        val approvals = state.value.approvedThirdParty
        operations.launch(
            onStart = {
                mutableState.update {
                    it.copy(
                        progress = PluginBatchUpdateProgress(
                            running = true,
                            completed = 0,
                            total = targets.size,
                            currentPluginName = targets.first().pluginName,
                        ),
                    )
                }
            },
            onFailure = { failure ->
                mutableState.update {
                    it.copy(
                        progress = it.progress.copy(
                            running = false,
                            currentPluginName = "",
                            failed = it.progress.failed + ("batch" to (failure.message ?: failure.toString()).take(400)),
                        ),
                    )
                }
            },
            onFinish = {
                mutableState.update { it.copy(progress = it.progress.copy(running = false, currentPluginName = "")) }
            },
        ) {
            var succeeded = 0
            val failures = mutableMapOf<String, String>()
            targets.forEachIndexed { index, candidate ->
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        progress = it.progress.copy(
                            completed = index,
                            currentPluginName = candidate.pluginName,
                            succeeded = succeeded,
                            failed = failures.toMap(),
                        ),
                    )
                }
                val latestListing = repository.state.value.listings.firstOrNull { it.key == candidate.installationKey }
                if (latestListing == null) {
                    failures[candidate.installationKey] = "Plugin source is no longer available."
                    return@forEachIndexed
                }
                val block = repository.releaseBlock(latestListing, candidate.recommended)
                if (block != null) {
                    failures[candidate.installationKey] = block.message
                    return@forEachIndexed
                }
                val isOfficial = repository.officialRelease(candidate.recommended)
                val explicitlyApproved = approvals[candidate.installationKey] == candidate.recommended.versionCode
                if (!isOfficial && !explicitlyApproved) {
                    failures[candidate.installationKey] = "Explicit publisher approval is required."
                    return@forEachIndexed
                }
                val result = try {
                    connections.installNow(latestListing, candidate.recommended, publisherApproved = explicitlyApproved)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
                result.fold(
                    onSuccess = { succeeded++ },
                    onFailure = { failure ->
                        failures[candidate.installationKey] = (failure.message ?: failure.toString()).take(400)
                    },
                )
            }
            mutableState.update {
                it.copy(
                    progress = PluginBatchUpdateProgress(
                        running = false,
                        completed = targets.size,
                        total = targets.size,
                        succeeded = succeeded,
                        failed = failures.toMap(),
                    ),
                )
            }
        }
    }

    fun dismissProgress() {
        if (closed || state.value.progress.running) return
        mutableState.update { it.copy(progress = PluginBatchUpdateProgress()) }
    }

    suspend fun awaitIdle() = operations.awaitIdle()

    suspend fun close() = withContext(NonCancellable) {
        if (closed) return@withContext
        closed = true
        operations.close()
        lifetime.cancelAndJoin()
    }

    private fun computeCandidates(repo: crow.evilo.plugin.catalog.PluginRepositoryState): List<PluginUpdateCandidate> {
        val listingsByKey = repo.listingByKey
        val enabledSources = repo.subscriptions.filter { it.enabled }.map { it.id }.toSet()
        return repo.installed.mapNotNull { inst ->
            if (inst.sourceId !in enabledSources) return@mapNotNull null
            if (!repo.showNsfw && (inst.plugin.nsfw || repo.isPluginNsfw(inst.plugin.id))) return@mapNotNull null
            val listing = listingsByKey[inst.key] ?: return@mapNotNull null
            val recommended = repository.recommendedRelease(listing)?.takeIf { it.versionCode > inst.release.versionCode }
            val newest = listing.plugin.latestRelease.takeIf { it.versionCode > inst.release.versionCode }
            val targetRelease = recommended ?: newest ?: return@mapNotNull null
            val block = repository.releaseBlock(listing, targetRelease)
            val official = repository.officialRelease(targetRelease)
            val fingerprint = targetRelease.signing?.fingerprint()
            PluginUpdateCandidate(
                installationKey = inst.key,
                pluginName = listing.plugin.name,
                sourceName = repo.sourceDisplayNames[inst.sourceId] ?: inst.sourceId,
                installation = inst,
                listing = listing,
                recommended = targetRelease,
                fromVersion = inst.release.version,
                toVersion = targetRelease.version,
                publishedAt = targetRelease.publishedAt,
                releaseNotes = listing.plugin.notesFor(targetRelease.versionCode),
                officialSigner = official,
                signerFingerprint = fingerprint,
                block = block,
            )
        }.sortedWith(compareBy<PluginUpdateCandidate> { it.blocked }.thenBy { it.pluginName.lowercase() }.thenBy { it.installationKey })
    }
}
