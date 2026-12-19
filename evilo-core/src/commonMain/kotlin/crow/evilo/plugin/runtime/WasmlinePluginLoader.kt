@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.plugin.runtime

import crow.evilo.plugin.api.EviloHostService
import crow.evilo.plugin.api.EviloPluginService
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.api.SourceHttpClient
import crow.evilo.storage.KeyValueStore
import crow.wasmline.WasmlineLoadResult
import crow.wasmline.WasmlineExecutionModel
import crow.wasmline.WasmlineInvocationProtocol
import crow.wasmline.bind
import crow.wasmline.link
import crow.wasmline.loader.WasmlineLoadOptions
import crow.wasmline.loader.WasmlineLoader
import crow.wasmline.loader.WasmlineSource
import crow.wasmline.loader.model.SignedManifestEnvelope
import crow.wasmline.loader.model.WasmlineManifest
import crow.wasmline.loader.model.WasmlineManifestLimits
import crow.wasmline.loader.network.WasmlineHttpResponse
import crow.wasmline.loader.network.WasmlineHttpStatus
import crow.wasmline.loader.network.WasmlineNetworkClient
import crow.wasmline.loader.network.WasmlineNetworkSink
import kotlinx.serialization.protobuf.ProtoBuf
import okio.ByteString.Companion.toByteString

class WasmlinePluginLoader(
    private val host: HostDescriptor,
    private val store: KeyValueStore,
    private val http: SourceHttpClient,
    private val credentials: PluginSessionCredentials? = null,
    private val debugDiagnostics: Boolean = false,
) {
    suspend fun loadRemote(
        manifestUrl: String,
        options: WasmlineLoadOptions,
        expected: PluginDescriptor,
        sourceRevision: String,
        sourceArchiveSha256: String,
        onNegotiating: suspend () -> Unit = {},
        expectedManifestSha256: String? = null,
        onManifestChecked: (String) -> Unit = {},
        onSignerChecked: (algorithm: String, keyId: String?) -> Unit = { _, _ -> },
        chapterCheck: Boolean = false,
        searchOnly: Boolean = false,
    ): MediaSource {
        require(options.trustedKeys != null && options.manifestTtlMs == 0L) {
            "Plugin loads require explicit trusted keys and a freshly verified manifest."
        }
        val network = requireNotNull(options.networkClient) { "A policy-approved package network client is required." }
        require(expected.protocol.incompatibility(host) == null) { expected.protocol.incompatibility(host).orEmpty() }
        val grantedHost = host
        var signedDescriptor: PluginDescriptor? = null
        val checkedOptions = options.copy(networkClient = ManifestIdentityClient(manifestUrl, network, expected, sourceRevision, sourceArchiveSha256,
            expectedManifestSha256, onDescriptorChecked = { signedDescriptor = it }, onManifestChecked = onManifestChecked,
            onSignerChecked = onSignerChecked))
        val wasmline = when (val result = WasmlineLoader.load(WasmlineSource.RemoteManifestUrl(manifestUrl), checkedOptions)) {
            is WasmlineLoadResult.Success -> result.wasmline
            is WasmlineLoadResult.Failure -> throw SourcePluginLoadException(result.failure)
        }
        try {
            onNegotiating()
            wasmline.bind(EviloHostService::class, PluginHostStorageService(expected.id, grantedHost, store))
            val service = wasmline.link<EviloPluginService>()
            val descriptorJson = service.describe()
            require(descriptorJson.encodeToByteArray().size <= WasmlineManifestLimits.DEFAULT_MAX_STRING_BYTES) { "Plugin descriptor is too large." }
            val descriptor = PluginJson.decodeFromString<PluginDescriptor>(descriptorJson)
            requireDescriptorMatch(descriptor, expected)
            requireRuntimeDescriptorMatch(descriptor, signedDescriptor)
            crow.evilo.plugin.api.validatePluginDescriptorConfiguration(descriptor)
            require(descriptor.protocol.incompatibility(host) == null) { descriptor.protocol.incompatibility(host).orEmpty() }
            return WasmlineMediaSource(descriptor, service, http, wasmline, host, credentials, chapterCheck, debugDiagnostics, searchOnly)
        } catch (failure: Throwable) {
            try {
                wasmline.close()
            } catch (closeFailure: Throwable) {
                failure.addSuppressed(closeFailure)
            }
            throw failure
        }
    }
}

internal class ManifestIdentityClient(
    private val manifestUrl: String,
    private val delegate: WasmlineNetworkClient,
    private val expected: PluginDescriptor,
    private val sourceRevision: String,
    private val sourceArchiveSha256: String,
    private val expectedManifestSha256: String?,
    private val onDescriptorChecked: (PluginDescriptor) -> Unit = {},
    private val onSignerChecked: (String, String?) -> Unit = { _, _ -> },
    private val onManifestChecked: (String) -> Unit,
) : WasmlineNetworkClient {
    override suspend fun fetch(url: String): WasmlineHttpResponse = delegate.fetch(url).also {
        if (isManifest(url) && it.statusCode in 200..299) checkManifest(it.bytes)
    }

    override suspend fun fetchTo(url: String, sink: WasmlineNetworkSink): WasmlineHttpStatus {
        if (!isManifest(url)) return delegate.fetchTo(url, sink)
        val response = fetch(url)
        sink.write(response.bytes, 0, response.bytes.size)
        return WasmlineHttpStatus(response.statusCode)
    }

    private fun checkManifest(bytes: ByteArray) {
        require(bytes.size <= 2 * 1024 * 1024) { "Plugin manifest exceeds its byte limit." }
        val digest = bytes.toByteString().sha256().hex()
        require(expectedManifestSha256 == null || digest == expectedManifestSha256) {
            "The signed manifest changed; select a new release and review it before installation."
        }
        onManifestChecked(digest)
        val envelope = ProtoBuf.decodeFromByteArray(SignedManifestEnvelope.serializer(), bytes)
        require(envelope.algorithm == "Ed25519") { "Plugin signatures must use Ed25519." }
        onSignerChecked(envelope.algorithm, envelope.publicKeyId)
        val manifest = ProtoBuf.decodeFromByteArray(WasmlineManifest.serializer(), envelope.payload)
        require(manifest.runtimeContract.executionModel == WasmlineExecutionModel.CORE_WASM &&
            manifest.runtimeContract.invocationProtocol == WasmlineInvocationProtocol.WASMLINE_SERVICE) {
            "The current evilo SDK requires a Core Wasm WasmlineService package."
        }
        require(manifest.pluginId == expected.id && manifest.version == expected.version && manifest.versionCode == expected.versionCode) {
            "Manifest identity/version does not match the selected catalog release."
        }
        val descriptorJson = requireNotNull(manifest.metadata["evilo.descriptor"]) { "The signed manifest must declare its evilo descriptor." }
        require(descriptorJson.encodeToByteArray().size <= WasmlineManifestLimits.DEFAULT_MAX_STRING_BYTES) { "Signed plugin descriptor exceeds its byte limit." }
        val descriptor = PluginJson.decodeFromString<PluginDescriptor>(descriptorJson)
        requireDescriptorMatch(descriptor, expected)
        crow.evilo.plugin.api.validatePluginDescriptorConfiguration(descriptor)
        onDescriptorChecked(descriptor)
        require(manifest.metadata["evilo.sourceRevision"] == sourceRevision &&
            manifest.metadata["evilo.sourceArchiveSha256"] == sourceArchiveSha256) { "Catalog source provenance differs from the signed package." }
        // This is an identity check, not signature verification; the unchanged bytes still pass through Wasmline's signed loader.
    }

    private fun isManifest(url: String): Boolean = url == manifestUrl || url.substringBefore('?').endsWith(".wlm")
}

internal fun requireRuntimeDescriptorMatch(runtime: PluginDescriptor, signed: PluginDescriptor?) {
    require(runtime == signed) { "Runtime configuration differs from the verified signed descriptor." }
}

private fun requireDescriptorMatch(actual: PluginDescriptor, expected: PluginDescriptor) {
    require(actual.id == expected.id && actual.version == expected.version && actual.versionCode == expected.versionCode &&
        actual.kinds == expected.kinds && actual.languages == expected.languages && actual.protocol == expected.protocol &&
        actual.name.isNotBlank() && actual.name.length <= 120) {
        "The signed plugin descriptor does not match its selected catalog release."
    }
}
