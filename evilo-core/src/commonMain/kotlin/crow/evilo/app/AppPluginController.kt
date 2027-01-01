package crow.evilo.app

import crow.evilo.architecture.LatestOperation
import crow.evilo.architecture.closeResources
import crow.evilo.feature.reader.ConfigurableMediaSourceSession
import crow.evilo.feature.reader.PluginSessionClosedException
import crow.evilo.storage.StoreLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.browseKind
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class ActivePlugin(val installationKey: String, val session: MediaSourceSession,
    val kind: MediaKind = MediaKind.MANGA, val installation: InstalledPlugin? = null)
data class InstallationCompletion(val serial: Long, val key: String)

data class PluginConnectionState(
    val busy: Boolean = false,
    val active: ActivePlugin? = null,
    val error: String? = null,
    val installationKey: String? = null,
    val phase: PluginLoadPhase? = null,
    val completedInstallation: InstallationCompletion? = null,
    val loadTimings: List<PluginLoadTiming> = emptyList(),
    val transfer: PluginTransferProgress? = null,
)

class AppPluginController(
    private val repository: PluginCatalogRepository,
    private val sessions: PluginSessionConnector,
    parentScope: CoroutineScope,
    private val debugDiagnostics: Boolean = false,
) {
    private val mutableState = MutableStateFlow(PluginConnectionState())
    val state = mutableState.asStateFlow()
    private val operations = LatestOperation(parentScope)
    private var active: SessionOwner? = null
    private val sessionLock = StoreLock()
    private val ownedSessions = mutableListOf<SessionOwner>()

    private class SessionOwner(val key: String, val session: MediaSourceSession) {
        var attached = true
        var references = 0
        var closing = false
        var disposed = false
        val closeMutex = Mutex()
    }
    private var closed = false
    private var serial = 0L
    private var loadStarted: TimeMark? = null

    fun install(listing: CatalogListing, release: PluginRelease, openAfterInstall: Boolean = false,
        publisherApproved: Boolean = false, targetKind: MediaKind? = if (openAfterInstall)
            release.browseKind(repository.state.value.selectedKind) else null) = replace(key = listing.key) { token ->
        val current = repository.state.value.listings.firstOrNull { it.key == listing.key }
            ?: error("This plugin source is no longer available.")
        val kind = if (openAfterInstall) requireNotNull(targetKind) else null
        repository.releaseBlockReason(current, release, kind)?.let { error(it) }
        require(repository.officialRelease(release) || publisherApproved) {
            "Explicit publisher approval is required for this third-party release."
        }
        repository.prepareInstallation(current.plugin.id, release)
        val existing = repository.state.value.installed.firstOrNull { it.key == current.key }
        val pinned = existing?.approvedManifestSha256?.takeIf { existing.release.versionCode == release.versionCode }
        val installation = acquire(current.plugin, release, current.snapshot.subscription.allowHttp, token, kind,
            approvedManifestSha256 = pinned) { session ->
            phase(token, PluginLoadPhase.RECORDING_INSTALLATION)
            require(pinned == null || pinned == session.verifiedManifestSha256) {
                "The signed manifest changed without a new version."
            }
            repository.releaseBlockReason(current, release, kind)?.let { error(it) }
            val installed = repository.state.value.installed.firstOrNull { it.key == current.key && it.release == release }
            if (installed?.approvedManifestSha256 == null)
                repository.recordInstallation(current, release, session.source.descriptor, session.verifiedManifestSha256)
            val accepted = repository.state.value.installed.firstOrNull { it.key == current.key && it.release == release }
                ?: error("This plugin was uninstalled.")
            require(accepted.approvedManifestSha256 == session.verifiedManifestSha256) { "The signed manifest differs from the installed approval." }
            repository.installationBlockReason(accepted, kind)?.let { error(it) }
            if (openAfterInstall) repository.selectPreferredInstallation(current.key)
            accepted
        }
        currentCoroutineContext().ensureActive()
        mutableState.update { it.copy(completedInstallation = InstallationCompletion(token, installation.key)) }
    }

    /**
     * Sequentially installs a single release without opening a browser session and returns its
     * outcome to callers such as batch plugin updates.
     */
    suspend fun installNow(
        listing: CatalogListing,
        release: PluginRelease,
        publisherApproved: Boolean = false,
    ): Result<InstalledPlugin> {
        if (closed) return Result.failure(IllegalStateException("Plugin controller is closed."))
        val outcome = CompletableDeferred<Result<InstalledPlugin>>()
        val token = ++serial
        operations.launch(
            onStart = {
                loadStarted = if (debugDiagnostics) TimeSource.Monotonic.markNow() else null
                mutableState.value = PluginConnectionState(
                    busy = true,
                    installationKey = listing.key,
                    phase = PluginLoadPhase.PRECHECK,
                    loadTimings = if (debugDiagnostics) listOf(PluginLoadTiming(PluginLoadPhase.PRECHECK, 0)) else emptyList(),
                )
            },
            onFailure = { failure ->
                val message = (failure.message ?: failure.toString()).take(4000)
                mutableState.update { it.copy(error = message) }
                if (!outcome.isCompleted) outcome.complete(Result.failure(failure))
            },
            onFinish = {
                val elapsed = loadStarted?.elapsedNow()?.inWholeMilliseconds ?: 0L
                mutableState.update { it.copy(busy = false, phase = null, transfer = null, loadTimings = finishTimings(it.loadTimings, elapsed)) }
                if (!outcome.isCompleted) outcome.complete(Result.failure(CancellationException("Installation cancelled.")))
            },
        ) {
            closeSession(false)
            val current = repository.state.value.listings.firstOrNull { it.key == listing.key }
                ?: error("This plugin source is no longer available.")
            repository.releaseBlockReason(current, release, null)?.let { error(it) }
            require(repository.officialRelease(release) || publisherApproved) {
                "Explicit publisher approval is required for this third-party release."
            }
            repository.prepareInstallation(current.plugin.id, release)
            val existing = repository.state.value.installed.firstOrNull { it.key == current.key }
            val pinned = existing?.approvedManifestSha256?.takeIf { existing.release.versionCode == release.versionCode }
            val installation = acquire(current.plugin, release, current.snapshot.subscription.allowHttp, token, null,
                approvedManifestSha256 = pinned) { session ->
                phase(token, PluginLoadPhase.RECORDING_INSTALLATION)
                require(pinned == null || pinned == session.verifiedManifestSha256) {
                    "The signed manifest changed without a new version."
                }
                repository.releaseBlockReason(current, release, null)?.let { error(it) }
                val installed = repository.state.value.installed.firstOrNull { it.key == current.key && it.release == release }
                if (installed?.approvedManifestSha256 == null)
                    repository.recordInstallation(current, release, session.source.descriptor, session.verifiedManifestSha256)
                val accepted = repository.state.value.installed.firstOrNull { it.key == current.key && it.release == release }
                    ?: error("This plugin was uninstalled.")
                require(accepted.approvedManifestSha256 == session.verifiedManifestSha256) {
                    "The signed manifest differs from the installed approval."
                }
                repository.installationBlockReason(accepted, null)?.let { error(it) }
                accepted
            }
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(completedInstallation = InstallationCompletion(token, installation.key)) }
            outcome.complete(Result.success(installation))
        }
        return outcome.await()
    }

    fun open(installation: InstalledPlugin, rememberSource: Boolean = false,
        targetKind: MediaKind = repository.state.value.selectedKind, publisherId: String? = null) = replace(key = installation.key) { token ->
        val current = repository.state.value.installed.firstOrNull { it.key == installation.key }
            ?: error("This plugin was uninstalled.")
        repository.installationBlockReason(current, targetKind)?.let { error(it) }
        require(publisherId == null || repository.expectedPublisherId(current) == publisherId) { "This work belongs to a different publisher." }
        if (rememberSource && repository.state.value.preferredInstallations[current.plugin.id] != current.key) {
            repository.selectPreferredInstallation(current.key)
            // The preference commit is non-cancellable. Back must still stop the load.
            currentCoroutineContext().ensureActive()
            require(repository.isCurrentInstallation(current, targetKind)) { "The installed release is no longer available." }
        }
        acquire(current.plugin, current.release, current.allowHttp, token, targetKind,
            approvedManifestSha256 = current.approvedManifestSha256) { session ->
            require(current.approvedManifestSha256 == session.verifiedManifestSha256) {
                "The signed manifest differs from the installed approval."
            }
            require(publisherId == null || session.verifiedPublisherId == publisherId) { "This work belongs to a different publisher." }
            require(repository.isCurrentInstallation(current, targetKind)) { "The installed release is no longer available." }
            current
        }
    }

    fun closeActive(force: Boolean = false) = replace(busy = false, forceClose = force) { }
    fun invalidate(reason: String) = replace(busy = false, forceClose = true) { error(reason) }
    /** Destructive source/install changes cannot leave a detached outgoing session authorized. */
    suspend fun closeSessions(installationKeys: Set<String>) = withContext(NonCancellable) {
        if (state.value.installationKey in installationKeys || state.value.active?.installationKey in installationKeys) {
            closeActive(force = true)
            awaitIdle()
        }
        val matching = sessionLock.withLock {
            ownedSessions.filter { it.key in installationKeys }.onEach { it.attached = false; it.closing = true }
        }
        closeResources(*matching.map { owner -> suspend { disposeSession(owner) } }.toTypedArray())
    }

    fun dismissError() { mutableState.update { it.copy(error = null) } }
    suspend fun awaitIdle() = operations.awaitIdle()

    /**
     * Mounted browser pages retain the original session through a closeable view.
     * Navigation removes the active owner immediately, but does not invalidate outgoing
     * image requests until the last mounted page has completed its disposal.
     */
    fun retainSession(session: MediaSourceSession): MediaSourceSession {
        val owner = sessionLock.withLock {
            if (closed) throw PluginSessionClosedException()
            val found = ownedSessions.firstOrNull { it.session === session && !it.closing && !it.disposed }
                ?: throw PluginSessionClosedException()
            check(found.references < Int.MAX_VALUE) { "Session reference count overflow." }
            found.references++
            found
        }
        val lease = SessionLease(owner)
        return if (session is ConfigurableMediaSourceSession) ConfigurableSessionLease(lease, session) else lease
    }

    /** Shutdown overrides mounted references and attempts every acquired session close. */
    suspend fun close() = withContext(NonCancellable) {
        if (sessionLock.withLock { closed.also { closed = true } }) return@withContext
        mutableState.update { it.copy(active = null, busy = false, phase = null, transfer = null) }
        closeResources(
            { operations.close() },
            {
                val remaining = sessionLock.withLock {
                    active = null
                    ownedSessions.toList().onEach { it.attached = false; it.closing = true }
                }
                closeResources(*remaining.map { owner -> suspend { disposeSession(owner) } }.toTypedArray())
            },
        )
    }

    private inner class SessionLease(private val owner: SessionOwner) : MediaSourceSession {
        private var released = false
        private fun ensureAvailable() = sessionLock.withLock {
            if (released || owner.closing || owner.disposed || closed) throw PluginSessionClosedException()
        }
        override val source = object : crow.evilo.plugin.api.MediaSource {
            override val descriptor get() = owner.session.source.descriptor
            override suspend fun execute(operation: crow.evilo.plugin.api.PluginOperation): crow.evilo.plugin.api.PluginResult {
                ensureAvailable()
                return owner.session.source.execute(operation).also { ensureAvailable() }
            }
            override suspend fun close() = this@SessionLease.close()
        }
        override val verifiedManifestSha256 get() = owner.session.verifiedManifestSha256
        override val verifiedPublisherId get() = owner.session.verifiedPublisherId
        override val officialPublisher get() = owner.session.officialPublisher
        override val libraryReferencesEnabled get() = owner.session.libraryReferencesEnabled
        override fun approveImageRequest(url: String, headers: Map<String, String>): crow.evilo.plugin.api.SourceRequest {
            ensureAvailable()
            return owner.session.approveImageRequest(url, headers)
        }
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray {
            ensureAvailable()
            return owner.session.imageBytes(url, headers).also { ensureAvailable() }
        }
        override suspend fun imageBytes(url: String, headers: Map<String, String>,
            onProgress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray {
            ensureAvailable()
            return owner.session.imageBytes(url, headers, onProgress).also { ensureAvailable() }
        }
        override fun externalStreamUrl(stream: crow.evilo.model.MediaStream): String {
            ensureAvailable()
            return owner.session.externalStreamUrl(stream)
        }
        override fun approveStreamRequest(stream: crow.evilo.model.MediaStream): crow.evilo.plugin.api.SourceRequest {
            ensureAvailable()
            return owner.session.approveStreamRequest(stream)
        }
        fun grant(delegate: ConfigurableMediaSourceSession, action: String, account: String, secret: String): crow.evilo.plugin.api.PluginCredentialReference {
            ensureAvailable()
            return delegate.grantCredential(action, account, secret)
        }
        fun revoke(delegate: ConfigurableMediaSourceSession, reference: crow.evilo.plugin.api.PluginCredentialReference) {
            ensureAvailable()
            delegate.revokeCredential(reference)
        }
        override suspend fun close() = withContext(NonCancellable) {
            val dispose = sessionLock.withLock {
                if (released) false else {
                    released = true
                    check(owner.references > 0)
                    owner.references--
                    (!owner.attached && owner.references == 0 && !owner.disposed).also { if (it) owner.closing = true }
                }
            }
            if (dispose) disposeSession(owner)
        }
    }

    private class ConfigurableSessionLease(private val lease: SessionLease,
        private val delegate: ConfigurableMediaSourceSession) : ConfigurableMediaSourceSession, MediaSourceSession by lease {
        override val configuration get() = delegate.configuration
        override fun grantCredential(actionId: String, accountId: String, secret: String) = lease.grant(delegate, actionId, accountId, secret)
        override fun revokeCredential(reference: crow.evilo.plugin.api.PluginCredentialReference) = lease.revoke(delegate, reference)
    }

    private suspend fun disposeSession(owner: SessionOwner): Unit = withContext(NonCancellable) {
        owner.closeMutex.withLock {
            if (sessionLock.withLock { owner.disposed }) return@withLock
            // Keep failed closes tracked so shutdown retries and still closes other owners.
            owner.session.close()
            sessionLock.withLock {
                owner.disposed = true
                ownedSessions.remove(owner)
            }
        }
    }

    private suspend fun acquire(plugin: crow.evilo.plugin.catalog.CatalogPlugin, release: PluginRelease,
        allowHttp: Boolean, token: Long, targetKind: MediaKind?, approvedManifestSha256: String? = null,
        accept: suspend (MediaSourceSession) -> InstalledPlugin): InstalledPlugin {
        closeSession()
        var acquired: MediaSourceSession? = null
        var retained = false
        var failure: Throwable? = null
        try {
            val observer = object : PluginLoadObserver {
                override fun invoke(phase: PluginLoadPhase) = phase(token, phase)
                override fun onTransfer(progress: PluginTransferProgress) {
                    if (closed || token != serial) return
                    mutableState.update {
                        if (it.busy && it.phase == PluginLoadPhase.DOWNLOADING_ARTIFACT) it.copy(transfer = progress) else it
                    }
                }
            }
            val session = if (approvedManifestSha256 != null)
                sessions.connectInstalled(plugin, release, allowHttp, approvedManifestSha256, observer)
            else sessions.connect(plugin, release, allowHttp, observer)
            acquired = session
            currentCoroutineContext().ensureActive()
            require(targetKind == null || targetKind in session.source.descriptor.kinds) {
                "This release does not support the requested content type."
            }
            val installation = accept(session)
            currentCoroutineContext().ensureActive()
            sessions.cacheVerifiedManifest(session)
            currentCoroutineContext().ensureActive()
            if (targetKind != null) {
                require(repository.isCurrentInstallation(installation, targetKind)) { "The installed release is no longer available." }
                sessionLock.withLock {
                    val owner = SessionOwner(installation.key, session)
                    ownedSessions += owner
                    active = owner
                }
                mutableState.update { it.copy(active = ActivePlugin(installation.key, session, targetKind, installation)) }
                retained = true
            }
            return installation
        } catch (caught: Throwable) {
            failure = caught
            throw caught
        } finally {
            if (!retained) {
                try {
                    withContext(NonCancellable) { acquired?.close() }
                } catch (closeFailure: Throwable) {
                    val original = failure
                    if (original != null) original.addSuppressed(closeFailure) else throw closeFailure
                }
            }
        }
    }

    private suspend fun closeSession(force: Boolean = false) = withContext(NonCancellable) {
        val previous = sessionLock.withLock {
            val owner = active
            active = null
            owner?.attached = false
            owner?.takeIf { (force || it.references == 0) && !it.disposed }?.also { it.closing = true }
        }
        if (previous != null) disposeSession(previous)
    }

    private fun phase(token: Long, phase: PluginLoadPhase) {
        if (closed || token != serial) return
        val elapsed = loadStarted?.elapsedNow()?.inWholeMilliseconds ?: 0L
        mutableState.update { state ->
            val timings = if (!debugDiagnostics || state.phase == phase) state.loadTimings
            else (finishTimings(state.loadTimings, elapsed) + PluginLoadTiming(phase, elapsed)).takeLast(32)
            state.copy(phase = phase, loadTimings = timings, transfer = null)
        }
    }

    private fun finishTimings(timings: List<PluginLoadTiming>, elapsed: Long): List<PluginLoadTiming> =
        timings.map { if (it.finishedAtMs == null) it.copy(finishedAtMs = elapsed) else it }

    private fun replace(busy: Boolean = true, key: String? = null, forceClose: Boolean = false, block: suspend (Long) -> Unit) {
        if (closed) return
        val token = ++serial
        operations.launch(
            onStart = {
                loadStarted = if (busy && debugDiagnostics) TimeSource.Monotonic.markNow() else null
                mutableState.value = PluginConnectionState(busy = busy, installationKey = key,
                    phase = PluginLoadPhase.PRECHECK.takeIf { busy },
                    loadTimings = if (busy && debugDiagnostics) listOf(PluginLoadTiming(PluginLoadPhase.PRECHECK, 0)) else emptyList())
            },
            onFailure = { failure -> mutableState.update { it.copy(error = (failure.message ?: failure.toString()).take(4000)) } },
            onFinish = {
                val elapsed = loadStarted?.elapsedNow()?.inWholeMilliseconds ?: 0L
                mutableState.update { it.copy(busy = false, phase = null, transfer = null, loadTimings = finishTimings(it.loadTimings, elapsed)) }
            },
        ) { closeSession(forceClose); block(token) }
    }
}
