package crow.evilo.plugin.runtime

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.validateMediaChapterGroup
import crow.evilo.model.validateMediaItemMetadata
import crow.evilo.plugin.api.EviloPluginService
import crow.evilo.plugin.api.HOST_ACCESS_CAPABILITY
import crow.evilo.plugin.api.HOST_FILTER_CAPABILITY
import crow.evilo.plugin.api.HOST_INTERACTION_CAPABILITY
import crow.evilo.plugin.api.HOST_SCOPED_FILTER_CAPABILITY
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.PluginStep
import crow.evilo.plugin.api.forFilterSurface
import crow.evilo.plugin.api.resolvePluginFilterOptionDraft
import crow.evilo.plugin.api.resolvePluginFilters
import crow.evilo.plugin.api.validatePluginFilterOptionsResult
import crow.evilo.plugin.api.validatePluginInteractionRequest
import crow.evilo.plugin.api.validatePluginInteractionResult
import crow.evilo.plugin.api.validatePluginLabel
import crow.evilo.plugin.api.SOURCE_API_VERSION
import crow.evilo.plugin.api.SourceHttpClient
import crow.evilo.plugin.api.SourceMetadata
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.api.SourceResponse
import crow.evilo.network.ktor.HttpNetworkException
import crow.evilo.network.ktor.HttpTransportException
import crow.evilo.network.ktor.HttpTransportTimeoutException
import crow.wasmline.Wasmline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Declared by plugins whose continuation can resume after a failed HTTP exchange. */
const val HOST_TRANSPORT_FAILURE_CAPABILITY = "http.transport-failure.v1"

/** No response was received; the plugin must not read headers or a body. */
const val TRANSPORT_FAILURE_STATUS = 0

internal fun transportFailureResponse(declared: Boolean, request: SourceRequest, failure: Throwable): SourceResponse? =
    if (declared && resumableTransportFailure(failure)) {
        SourceResponse(request.url, TRANSPORT_FAILURE_STATUS, emptyMap(), "")
    } else null

internal fun resumableTransportFailure(failure: Throwable): Boolean =
    failure is HttpNetworkException || failure is HttpTransportTimeoutException

internal class WasmlineMediaSource(
    override val descriptor: PluginDescriptor,
    private val service: EviloPluginService,
    private val http: SourceHttpClient,
    private val wasmline: Wasmline,
    private val host: crow.evilo.plugin.api.HostDescriptor,
    private val credentials: PluginSessionCredentials? = null,
    private val chapterCheck: Boolean = false,
    private val debugDiagnostics: Boolean = false,
    private val searchOnly: Boolean = false,
) : MediaSource {
    private val calls = Mutex()
    private var closed = false
    private val metadata = SourceMetadata(descriptor.id, descriptor.name, descriptor.languages.first(), descriptor.version, SOURCE_API_VERSION)

    override suspend fun execute(operation: PluginOperation): PluginResult {
        val snapshot = operation.copy(
            filters = operation.filters.mapValues { (_, value) -> value.copy(choiceIds = value.choiceIds.toList()) },
            credentialRefs = operation.credentialRefs.toMap(), extensions = operation.extensions.toMap(),
            interaction = operation.interaction?.let { interaction ->
                interaction.copy(submission = interaction.submission?.let { submission ->
                    submission.copy(values = submission.values.mapValues { (_, value) -> value.copy(choiceIds = value.choiceIds.toList()) })
                })
            },
        )
        return try {
            when (snapshot.operation) {
                PluginOperationKind.FILTER_OPTIONS, PluginOperationKind.INTERACTION ->
                    withTimeoutOrNull(30_000L) { executeSnapshot(snapshot) } ?: error("Plugin options or interaction request timed out.")
                else -> executeSnapshot(snapshot)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            // HTTP exchanges are traced by the transport; this covers plugin-side failures
            // that never reach a request (decoding, validation, guest exceptions).
            if (debugDiagnostics) println("[evilo-plugin] ${descriptor.id} ${snapshot.operation.name} failed" +
                (snapshot.item?.let { " · item=${it.id}" } ?: "") +
                (snapshot.chapter?.let { " · chapter=${it.id}" } ?: "") +
                "\n${failure.stackTraceToString()}")
            throw failure
        }
    }

    private suspend fun executeSnapshot(input: PluginOperation): PluginResult {
        val operation = validateOperation(input)
        if (chapterCheck) require(operation.operation in setOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS) &&
            operation.credentialRefs.isEmpty()) { "Chapter checks only load work and chapter metadata without session credentials." }
        if (searchOnly) require(operation.operation == PluginOperationKind.SEARCH &&
            operation.credentialRefs.isEmpty()) { "Aggregated search only runs search operations without session credentials." }
        val auxiliary = operation.operation == PluginOperationKind.FILTER_OPTIONS || operation.operation == PluginOperationKind.INTERACTION
        if (!auxiliary) missingAccess(operation).takeIf { it.isNotEmpty() }?.let { return PluginResult(access = it) }
        val operationJson = PluginJson.encodeToString(operation)
        require(operationJson.encodeToByteArray().size <= 256 * 1024) { "Media operation is too large." }
        val chapters = mutableListOf<MediaChapter>()
        var step = call { service.start(operationJson) }
        var requests = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            step.batch?.let { batch ->
                require(operation.operation == PluginOperationKind.CHAPTERS && batch.items.isEmpty() && batch.details == null && batch.content == null &&
                    batch.filterOptions == null && batch.interaction == null) {
                    "Only chapter operations may return intermediate chapter batches."
                }
                val tracked = chapterCheck || supports(crow.evilo.feature.library.HOST_MEDIA_LIBRARY_CAPABILITY)
                if (tracked && batch.access.any { it.status != PluginAccessStatus.READY }) {
                    return PluginResult(access = batch.access).also { validateResult(it, operation) }
                }
                // Accumulate before the page flag: a partial batch still carries chapters that
                // the viewer can show, and a truncated list must not become an empty one.
                chapters += checkedChapters(batch.chapters, operation)
                require(chapters.size <= 20_000) { "Too many chapters." }
                if (tracked && batch.hasNextPage) {
                    return PluginResult(chapters = chapters, hasNextPage = true).also { validateResult(it, operation) }
                }
            }
            step.result?.let { result ->
                val completed = if (operation.operation == PluginOperationKind.CHAPTERS) result.copy(chapters = chapters + result.chapters) else result
                validateResult(completed, operation)
                currentCoroutineContext().ensureActive()
                return completed
            }
            require(++requests <= (if (auxiliary) 8 else 512) && step.context.encodeToByteArray().size <= 128 * 1024) {
                "Plugin continuation limit exceeded."
            }
            val request = requireNotNull(step.request)
            if ((chapterCheck || searchOnly) && request.accessRequirementId != null) {
                val requirement = descriptor.configuration.access.singleOrNull { it.id == request.accessRequirementId }
                    ?: error("Undeclared access requirement.")
                return PluginResult(access = listOf(PluginAccessState(requirement.id, PluginAccessStatus.MISSING,
                    actionId = requirement.actionId)))
            }
            if (operation.operation == PluginOperationKind.FILTER_OPTIONS ||
                operation.operation == PluginOperationKind.INTERACTION && operation.interaction?.submission == null) {
                require(request.method == "GET" && request.body == null) { "Loading plugin pages or options only supports GET." }
            }
            val response = try {
                if (request.accessRequirementId != null) {
                    require(supports(HOST_ACCESS_CAPABILITY)) { "Host session credentials are unavailable." }
                    requireNotNull(http as? crow.evilo.network.ktor.PluginHttpClient) { "Credential mediation requires the host HTTP client." }
                        .executeWithCredentials(metadata, request, requireNotNull(credentials), operation.credentialRefs)
                } else http.execute(metadata, request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: HttpTransportException) {
                // Plugins that declare the capability receive transport failures as a
                // resumable empty response, so their mirror table can move to the next host
                // instead of aborting the whole operation on one dead DNS name.
                transportFailureResponse(request, failure) ?: throw failure
            }
            currentCoroutineContext().ensureActive()
            step = call { service.resume(operationJson, step.context, PluginJson.encodeToString(response)) }
        }
    }

    private fun supports(capability: String): Boolean = capability in host.capabilities &&
        (capability in descriptor.protocol.requiredCapabilities || capability in descriptor.protocol.optionalCapabilities)

    /**
     * A plugin that negotiated [HOST_TRANSPORT_FAILURE_CAPABILITY] gets `statusCode == 0`
     * with an empty body when nothing was received (DNS, connect, TLS, read timeout), so it
     * can retry another mirror. Everything else behaves exactly as before.
     */
    private fun transportFailureResponse(request: SourceRequest, failure: Throwable): SourceResponse? =
        transportFailureResponse(supports(HOST_TRANSPORT_FAILURE_CAPABILITY), request, failure)

    private fun validateOperation(operation: PluginOperation): PluginOperation {
        require(operation.kind in descriptor.kinds && operation.page > 0 && operation.query.length <= 4096) { "Invalid media operation." }
        require(descriptor.protocol.incompatibility(host) == null) { "Plugin protocol is not supported by this host." }
        val kind = operation.operation
        operation.item?.let { requireId(it.id, operation); requireAccessIds(it.accessRequirements) }
        operation.chapter?.let { requireId(it.itemId, operation) }
        require(kind !in setOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS) || operation.item != null) { "An item is required." }
        require(kind != PluginOperationKind.CONTENT || operation.chapter != null) { "A chapter is required." }
        require((kind == PluginOperationKind.INTERACTION) == (operation.interaction != null) &&
            (kind == PluginOperationKind.FILTER_OPTIONS) == (operation.filterOptionQuery != null)) { "Invalid auxiliary operation payload." }
        if (operation.interaction != null || operation.filterOptionQuery != null)
            require(operation.extensions.isEmpty()) { "Auxiliary operations do not take extension data." }
        require(operation.filterSurface == null || supports(HOST_SCOPED_FILTER_CAPABILITY)) { "Scoped filters were not negotiated." }
        val declared = descriptor.configuration
        val configuration = declared.forFilterSurface(operation.filterSurface)
        val filtersAvailable = supports(HOST_FILTER_CAPABILITY)
        require(operation.filters.isEmpty() || filtersAvailable && operation.filters.keys.all { id ->
            configuration.groups.any { group -> group.fields.any { it.id == id && it.scope == PluginFilterScope.PROVIDER } }
        }) { "Unknown or non-provider filter in the plugin request." }
        val filters = when (kind) {
            PluginOperationKind.INTERACTION -> {
                require(supports(HOST_INTERACTION_CAPABILITY) && operation.filters.isEmpty() && operation.filterSurface == null &&
                    operation.item == null && operation.chapter == null && operation.page == 1 && operation.query.isEmpty()) { "Invalid plugin interaction operation." }
                val interaction = checkNotNull(operation.interaction)
                validatePluginInteractionRequest(configuration, interaction)
                interaction.workId?.let { requireId(it, operation) }
                emptyMap()
            }
            PluginOperationKind.FILTER_OPTIONS -> {
                require(filtersAvailable && operation.filterSurface != null && operation.item == null && operation.chapter == null &&
                    operation.page == 1 && operation.query.isEmpty()) { "Invalid plugin filter options operation." }
                resolvePluginFilterOptionDraft(configuration, checkNotNull(operation.filterOptionQuery), operation.filters)
            }
            else -> if (filtersAvailable) resolvePluginFilters(configuration, operation.filters, PluginFilterScope.PROVIDER) else emptyMap()
        }
        require(operation.credentialRefs.isEmpty() || supports(HOST_ACCESS_CAPABILITY)) { "Host session credentials are unavailable." }
        if (operation.credentialRefs.isNotEmpty()) requireNotNull(credentials).validateReferences(operation.credentialRefs)
        return operation.copy(filters = filters)
    }

    private fun missingAccess(operation: PluginOperation): List<PluginAccessState> {
        val configuration = descriptor.configuration
        val required = configuration.access.filter { it.required }.map { it.id }.toSet() +
            if (operation.operation in setOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS, PluginOperationKind.CONTENT))
                operation.item?.accessRequirements.orEmpty() else emptySet()
        return (required - operation.credentialRefs.keys).map { id ->
            val requirement = configuration.access.first { it.id == id }
            val action = configuration.actions.firstOrNull { it.id == requirement.actionId }
            PluginAccessState(id, when {
                action?.kind == PluginAccessActionKind.SESSION_TOKEN && supports(HOST_ACCESS_CAPABILITY) -> PluginAccessStatus.MISSING
                else -> PluginAccessStatus.UNSUPPORTED
            }, actionId = requirement.actionId)
        }
    }

    override suspend fun close() = calls.withLock {
        if (!closed) {
            closed = true
            wasmline.close()
        }
    }

    private suspend fun call(block: () -> String): PluginStep = calls.withLock {
        check(!closed) { "Plugin ${descriptor.id} is closed." }
        val encoded = block()
        require(encoded.encodeToByteArray().size <= 4 * 1024 * 1024) { "Plugin result exceeds 4 MiB." }
        PluginJson.decodeFromString<PluginStep>(encoded)
    }

    private fun validateResult(result: PluginResult, operation: PluginOperation) {
        val mediaEmpty = result.items.isEmpty() && result.details == null && result.chapters.isEmpty() && result.content == null
        when (operation.operation) {
            PluginOperationKind.FILTER_OPTIONS, PluginOperationKind.INTERACTION -> {
                require(mediaEmpty && result.access.isEmpty() && result.extensions.isEmpty() && !result.hasNextPage) {
                    "Auxiliary results cannot include media, access states, or extension data."
                }
                if (operation.operation == PluginOperationKind.FILTER_OPTIONS) {
                    require(result.interaction == null) { "Unexpected interaction result." }
                    val query = checkNotNull(operation.filterOptionQuery)
                    validatePluginFilterOptionsResult(query, operation.filters[query.fieldId]?.choiceIds.orEmpty(),
                        requireNotNull(result.filterOptions) { "Missing filter options." })
                } else {
                    require(result.filterOptions == null) { "Unexpected filter options result." }
                    val interaction = requireNotNull(result.interaction) { "Missing interaction result." }
                    validatePluginInteractionResult(interaction)
                    require(operation.interaction?.submission != null || interaction.completion == null ||
                        interaction.completion?.effect == crow.evilo.plugin.api.PluginInteractionEffect.NONE) {
                        "Opening a plugin page cannot request a media refresh."
                    }
                }
                return
            }
            else -> require(result.filterOptions == null && result.interaction == null) { "Unexpected auxiliary plugin result." }
        }
        require(result.items.size <= 512 && result.items.distinctBy { it.id }.size == result.items.size) { "Invalid catalog result count or duplicate IDs." }
        result.items.forEach {
            requireId(it.id, operation)
            requireAccessIds(it.accessRequirements)
            require(it.title.isNotBlank() && it.title.length <= 512) { "Invalid media title." }
            validateMediaItemMetadata(it)
        }
        require(result.access.size <= 16 && result.access.distinctBy { it.requirementId }.size == result.access.size) { "Invalid access state count." }
        result.access.forEach { state ->
            requireAccessIds(setOf(state.requirementId))
            state.message?.let { crow.evilo.plugin.api.validatePluginLabel(it) }
            state.actionId?.let { actionId -> require(descriptor.configuration.actions.any { it.id == actionId && it.requirementId == state.requirementId }) { "Unknown access recovery action." } }
        }
        result.details?.let {
            requireAccessIds(it.accessRequirements)
            require(it.id == operation.item?.id && it.title.isNotBlank() && it.title.length <= 512) { "Details must preserve the requested media ID." }
            validateMediaItemMetadata(it)
        }
        checkedChapters(result.chapters, operation)
        require(result.chapters.size <= 20_000 && result.chapters.distinctBy { it.id }.size == result.chapters.size) { "Invalid chapter count or duplicate IDs." }
        result.content?.let { content ->
            require(content.images.size <= 2000 && content.images.map { it.index } == content.images.indices.toList()) { "Image pages must be contiguous and ordered from zero." }
            require(content.streams.size <= 32 && (content.text?.length ?: 0) <= 2 * 1024 * 1024) { "Media content exceeds its limits." }
        }
        if (result.access.any { it.status != PluginAccessStatus.READY } && mediaEmpty) return
        when (operation.operation) {
            PluginOperationKind.SEARCH -> require(result.details == null && result.chapters.isEmpty() && result.content == null)
            PluginOperationKind.DETAILS -> require(result.details != null && result.items.isEmpty() && result.chapters.isEmpty() && result.content == null)
            PluginOperationKind.CHAPTERS -> require(result.items.isEmpty() && result.details == null && result.content == null)
            PluginOperationKind.CONTENT -> require(result.content != null && result.items.isEmpty() && result.details == null && result.chapters.isEmpty())
            PluginOperationKind.FILTER_OPTIONS, PluginOperationKind.INTERACTION -> error("Expected a media operation.")
        }
    }

    private fun checkedChapters(chapters: List<MediaChapter>, operation: PluginOperation): List<MediaChapter> = chapters.also {
        it.forEach { chapter ->
            require(chapter.itemId == operation.item?.id && chapter.id.isNotBlank() && chapter.id.length <= 512 &&
                chapter.title.isNotBlank() && chapter.title.length <= 512) { "Chapters must preserve their requested media ID." }
            validateMediaChapterGroup(chapter)
        }
    }

    private fun requireAccessIds(ids: Set<String>) {
        require(ids.size <= 16 && ids.all { id -> descriptor.configuration.access.any { it.id == id } }) { "Unknown access requirement." }
    }

    private fun requireId(id: MediaId, operation: PluginOperation) {
        require(id.pluginId == descriptor.id && id.kind == operation.kind && id.value.length <= 512) { "Media ID belongs to another plugin or media kind." }
    }
}
