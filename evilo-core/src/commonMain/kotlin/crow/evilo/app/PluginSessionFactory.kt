package crow.evilo.app

import crow.evilo.model.MediaStream
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.publisherStorageKey
import crow.evilo.plugin.catalog.releaseVerificationKeys
import crow.evilo.plugin.api.HOST_ACCESS_CAPABILITY
import crow.evilo.plugin.api.HOST_FILTER_CAPABILITY
import crow.evilo.plugin.api.HOST_INTERACTION_CAPABILITY
import crow.evilo.plugin.api.HOST_SCOPED_FILTER_CAPABILITY
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.PackageNetworkPolicy
import crow.evilo.network.ktor.PluginHttpClient
import crow.evilo.network.ktor.PluginNetworkPolicy
import crow.evilo.network.ktor.PolicyPackageNetworkClient
import crow.evilo.network.ktor.supportsConcurrentPluginRuntime
import crow.evilo.plugin.runtime.WasmlinePluginLoader
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.PluginManifestCache
import crow.evilo.storage.PluginStorageSession
import crow.evilo.storage.StoreLock
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.feature.reader.PluginSessionClosedException
import crow.wasmline.WasmlineConfig
import crow.wasmline.loader.WasmlineLoadOptions
import crow.wasmline.loader.WasmlineTrustedKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString

class PluginSessionFactory(
    private val host: HostDescriptor,
    private val preferences: EviloPreferencesRepository,
    private val trustedKeys: WasmlineTrustedKeys,
    private val transport: BoundedHttpTransport,
    private val manifests: PluginManifestCache,
    private val debugDiagnostics: Boolean = false,
) : PluginSessionConnector {
    override suspend fun connect(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        onPhase: PluginLoadObserver): MediaSourceSession {
        return connectVerified(plugin, release, allowHttp, release.manifestSha256, useCachedManifest = false, onPhase = onPhase)
    }

    override suspend fun connectInstalled(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String?, onPhase: PluginLoadObserver): MediaSourceSession {
        require(approvedManifestSha256 != null) { "Review and reinstall this legacy installation to pin its signed manifest." }
        return connectVerified(plugin, release, allowHttp, approvedManifestSha256, useCachedManifest = true, onPhase = onPhase)
    }

    override suspend fun connectForChapterCheck(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String): MediaSourceSession = connectVerified(plugin, release, allowHttp, approvedManifestSha256,
        useCachedManifest = true, onPhase = {}, isolated = true, chapterCheck = true)

    override suspend fun connectForSearch(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        approvedManifestSha256: String): MediaSourceSession = connectVerified(plugin, release, allowHttp, approvedManifestSha256,
        useCachedManifest = true, onPhase = {}, isolated = true, searchOnly = true)

    override suspend fun cacheVerifiedManifest(session: MediaSourceSession) {
        require(session is PluginMediaSession) { "The verified session must belong to the package loader." }
        withContext(Dispatchers.Default) { session.cacheVerifiedManifest() }
    }

    private suspend fun connectVerified(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
        expectedManifestSha256: String?, useCachedManifest: Boolean, onPhase: PluginLoadObserver,
        isolated: Boolean = false, chapterCheck: Boolean = false, searchOnly: Boolean = false): MediaSourceSession {
        val callerContext = currentCoroutineContext()
        suspend fun report(phase: PluginLoadPhase) = withContext(callerContext) { onPhase(phase) }
        val expected = PluginDescriptor(plugin.id, plugin.name, release.version, release.versionCode, release.kinds,
            release.languages, protocol = release.protocol)
        require(release.protocol.incompatibility(host) == null) { release.protocol.incompatibility(host).orEmpty() }
        crow.evilo.plugin.api.validateProtocolRequirement(release.protocol)
        require((release.protocol.major == 1 && release.protocol.minimumMinor == 0 && release.protocol.requiredCapabilities.all {
            it in setOf(crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY, crow.evilo.plugin.api.HOST_HTTP_CAPABILITY, crow.evilo.plugin.api.HOST_STORAGE_CAPABILITY)
        }) || release.minimumHostVersionCode >= crow.evilo.plugin.api.CONFIGURATION_MINIMUM_HOST_VERSION_CODE) {
            "Required new protocol features need minimumHostVersionCode protection."
        }
        require(host.appVersionCode >= release.minimumHostVersionCode &&
            (release.maximumHostVersionCode == null || host.appVersionCode <= release.maximumHostVersionCode)) { "Release is incompatible with this host version." }
        val packagePolicy = PackageNetworkPolicy(release.manifestUrl, allowHttp)
        val policy = PluginNetworkPolicy(plugin.id, allowHttp)
        val storageKey = publisherStorageKey(plugin.id, release, trustedKeys)
        // A manual check cannot mutate the foreground plugin's settings or inherit its accounts.
        val store = if (isolated) PluginStorageSession(plugin.id,
            crow.evilo.storage.MemoryDataStore(crow.evilo.storage.EviloPreferencesCodec.fresh()), Mutex(), storageKey)
        else preferences.pluginSession(plugin.id, storageKey)
        val credentials = crow.evilo.plugin.runtime.PluginSessionCredentials(storageKey, plugin.id)
        val verificationKeys = releaseVerificationKeys(release, trustedKeys)
        val sampler = PluginTransferSampler()
        val network = PolicyPackageNetworkClient(transport, packagePolicy) { bytes ->
            sampler.sample(bytes)?.let { progress ->
                withContext(callerContext) { onPhase.onTransfer(progress) }
            }
        }
        val packages = CachedPackageClient(packagePolicy.manifestUrl,
            network, manifests,
            expectedManifestSha256.takeIf { useCachedManifest }, ::report)
        var manifestDigest: String? = null
        var publisherId: String? = null
        val http = PluginHttpClient(transport, policy)
        var loaded: MediaSource? = null
        try {
            onPhase(PluginLoadPhase.LOADING_PACKAGE)
            withContext(Dispatchers.Default) {
                store.transaction { loaded = WasmlinePluginLoader(host, store, http, credentials, debugDiagnostics).loadRemote(
                    packagePolicy.manifestUrl,
                    WasmlineLoadOptions(runtimeConfig = WasmlineConfig(supportConcurrent = supportsConcurrentPluginRuntime), trustedKeys = verificationKeys,
                        networkClient = packages,
                        // Keep the loader's URL/TTL manifest cache disabled so both local and remote
                        // bytes always pass through our pinned identity check and signature verifier.
                        // The default loader cache still reuses content-addressed, hash-checked artifacts.
                        manifestTtlMs = 0, maxCacheBytes = 128L * 1024 * 1024, maxArtifactBytes = 64L * 1024 * 1024),
                    expected, release.sourceRevision, release.sourceArchiveSha256,
                    onNegotiating = { report(PluginLoadPhase.NEGOTIATING) },
                    expectedManifestSha256 = expectedManifestSha256,
                    onManifestChecked = { manifestDigest = it },
                    onSignerChecked = { algorithm, keyId ->
                        publisherId = verificationKeys.getPublicKey(algorithm, keyId)?.toByteString()?.sha256()?.hex()
                    },
                    chapterCheck = chapterCheck,
                    searchOnly = searchOnly,
                ) }
            }
            currentCoroutineContext().ensureActive()
            val publisher = checkNotNull(publisherId) { "The verified signer is unavailable." }
            credentials.bind(checkNotNull(loaded).descriptor.configuration)
            val officialPublisher = trustedKeys.getPublicKey("Ed25519", crow.evilo.plugin.catalog.OFFICIAL_PLUGIN_KEY_ID)
                ?.toByteString()?.sha256()?.hex() == publisher
            return PluginMediaSession(BackgroundMediaSource(checkNotNull(loaded), store), http, checkNotNull(manifestDigest),
                publisher, officialPublisher, packages, credentials, host)
        } catch (failure: Throwable) {
            credentials.close()
            try {
                withContext(NonCancellable + Dispatchers.Default) { loaded?.close() }
            } catch (closeFailure: Throwable) {
                failure.addSuppressed(closeFailure)
            }
            throw failure
        }
    }
}

private class PluginMediaSession(
    override val source: MediaSource,
    private val http: PluginHttpClient,
    override val verifiedManifestSha256: String,
    override val verifiedPublisherId: String,
    override val officialPublisher: Boolean,
    private val packages: CachedPackageClient,
    private val credentials: crow.evilo.plugin.runtime.PluginSessionCredentials,
    private val host: HostDescriptor,
) : crow.evilo.feature.reader.ConfigurableMediaSourceSession {
    override val libraryReferencesEnabled: Boolean get() = crow.evilo.feature.library.HOST_MEDIA_LIBRARY_CAPABILITY in host.capabilities
    override val configuration: crow.evilo.plugin.api.PluginConfiguration
        get() = source.descriptor.configuration.let { declared ->
            fun executableGroup(group: crow.evilo.plugin.api.PluginFilterGroup) = group.copy(fields = group.fields.filter { field ->
                field.control != crow.evilo.plugin.api.PluginFilterControl.UNKNOWN &&
                    (field.scope != crow.evilo.plugin.api.PluginFilterScope.LOCAL || field.localMetadataKey != null)
            }).takeIf { it.fields.isNotEmpty() }
            val supportsFilters = HOST_FILTER_CAPABILITY in host.capabilities
            val supportsInteraction = HOST_INTERACTION_CAPABILITY in host.capabilities
            declared.copy(
                groups = if (supportsFilters) declared.groups.mapNotNull(::executableGroup) else emptyList(),
                scopedGroups = if (supportsFilters && HOST_SCOPED_FILTER_CAPABILITY in host.capabilities)
                    declared.scopedGroups.mapNotNull { scoped -> executableGroup(scoped.group)?.let { scoped.copy(group = it) } } else emptyList(),
                entries = if (supportsInteraction) declared.entries else emptyList(),
                access = if (supportsInteraction) declared.access else declared.access.map { it.copy(interactionEntryId = null) },
                actions = declared.actions.map { action -> if (HOST_ACCESS_CAPABILITY in host.capabilities) action
                    else action.copy(kind = crow.evilo.plugin.api.PluginAccessActionKind.UNSUPPORTED, grants = emptyList()) },
            )
        }

    override fun grantCredential(actionId: String, accountId: String, secret: String): crow.evilo.plugin.api.PluginCredentialReference {
        ensureOpen()
        require(crow.evilo.plugin.api.HOST_ACCESS_CAPABILITY in host.capabilities) { "Session credential support is unavailable." }
        return credentials.grant(actionId, accountId, secret)
    }

    override fun revokeCredential(reference: crow.evilo.plugin.api.PluginCredentialReference) {
        ensureOpen()
        credentials.revoke(reference)
    }
    private val mutex = Mutex()
    private val stateLock = StoreLock()
    private var closed = false

    suspend fun cacheVerifiedManifest() = mutex.withLock {
        ensureOpen()
        packages.cacheVerifiedManifest(verifiedManifestSha256)
    }

    override fun approveImageRequest(url: String, headers: Map<String, String>): crow.evilo.plugin.api.SourceRequest {
        ensureOpen()
        return http.approvedImageRequest(url, headers)
    }

    override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = imageBytes(url, headers) { }

    override suspend fun imageBytes(url: String, headers: Map<String, String>, onProgress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray =
        withContext(Dispatchers.Default) {
            ensureOpen()
            val bytes = http.imageBytes(url, headers, onProgress)
            currentCoroutineContext().ensureActive()
            ensureOpen()
            bytes
        }

    override fun externalStreamUrl(stream: MediaStream): String {
        ensureOpen()
        require(stream.headers.isEmpty()) { "External playback cannot supply plugin HTTP headers." }
        return http.approvedStreamUrl(stream.url, stream.headers)
    }

    override fun approveStreamRequest(stream: MediaStream): crow.evilo.plugin.api.SourceRequest {
        ensureOpen()
        return http.approvedStreamRequest(stream.url, stream.headers)
    }

    override suspend fun close() = withContext(NonCancellable) {
        mutex.withLock {
            val wasOpen = stateLock.withLock { (!closed).also { closed = true } }
            if (wasOpen) {
                credentials.close()
                source.close()
            }
        }
    }

    private fun ensureOpen() = stateLock.withLock { if (closed) throw PluginSessionClosedException() }
}

private class BackgroundMediaSource(private val delegate: MediaSource, private val store: PluginStorageSession) : MediaSource by delegate {
    override suspend fun execute(operation: PluginOperation): PluginResult = withContext(Dispatchers.Default) {
        // Loading options and displaying form pages cannot commit plugin preferences.
        store.transaction<PluginResult>(shouldCommit = { result ->
            when (operation.operation) {
                PluginOperationKind.FILTER_OPTIONS -> false
                PluginOperationKind.INTERACTION -> operation.interaction?.submission != null && result.interaction?.completion != null
                else -> true
            }
        }) { delegate.execute(operation) }
    }
    override suspend fun close() = withContext(NonCancellable + Dispatchers.Default) { store.dispose { delegate.close() } }
}
