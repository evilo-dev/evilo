package crow.evilo.feature.reader

import crow.evilo.architecture.LatestOperation
import crow.evilo.architecture.MviStore
import crow.evilo.architecture.closeResources
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryOpenTarget
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.installationKey
import crow.evilo.feature.library.mediaLibraryOpaqueId
import crow.evilo.feature.library.reopenItem
import crow.evilo.feature.library.supportsCompleteChapterList
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginCredentialReference
import crow.evilo.plugin.api.PluginFilterOptionQuery
import crow.evilo.plugin.api.PluginFilterOptions
import crow.evilo.plugin.api.PluginFilterScope
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginInteractionEffect
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginInteractionRequest
import crow.evilo.plugin.api.PluginInteractionSubmission
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.forFilterSurface
import crow.evilo.plugin.api.resolvePluginFilterOptionDraft
import crow.evilo.plugin.api.resolvePluginFilters
import crow.evilo.plugin.api.validatePluginFilterOptionsResult
import crow.evilo.plugin.api.validatePluginFormSubmission
import crow.evilo.plugin.api.validatePluginInteractionRequest
import crow.evilo.plugin.api.validatePluginInteractionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class MediaBrowserController(private val session: MediaSourceSession, kind: MediaKind, parentScope: CoroutineScope,
    private val preparationDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val loadSavedPosition: suspend (MediaLibraryWorkKey) -> MediaLibraryPosition? = { null },
    private val installationKey: String = "") :
    MviStore<MediaBrowserState, MediaBrowserIntent> {
    private val mutableState = MutableStateFlow(MediaBrowserState(kind))
    override val state = mutableState.asStateFlow()
    private val operations = LatestOperation(parentScope)
    private val interactionOperations = LatestOperation(parentScope)
    private val optionCache = FilterOptionCache(parentScope)
    private val mutableInteraction = MutableStateFlow(PluginInteractionState())
    val interaction = mutableInteraction.asStateFlow()
    private var interactionRequest: PluginInteractionRequest? = null
    private var interactionOrigin: InteractionOrigin? = null
    private var interactionContext = ""
    private var interactionPageRevision = 0L
    private var closed = false
    private val credentials = mutableMapOf<String, PluginCredentialReference>()
    private var credentialRevision = 0L
    private var savedLaunch: MediaLibraryLaunch? = null
    private var savedReferenceItem: MediaItem? = null

    /** A successful grant means host session authorization, not provider login verification. */
    fun grantCredential(actionId: String, accountId: String, secret: String) {
        if (closed || interactionRequest != null) return
        val configurable = session as? ConfigurableMediaSourceSession ?: error("Session access is unavailable.")
        val requirement = configurable.configuration.actions.firstOrNull { it.id == actionId }?.requirementId
            ?: error("Unknown access action.")
        val reference = configurable.grantCredential(actionId, accountId, secret)
        val replaced = credentials.put(requirement, reference)
        credentialRevision++
        if (replaced != null) {
            configurable.revokeCredential(replaced)
            discardAccountResults()
        } else {
            operations.cancel()
            invalidateLists()
            mutableState.update { it.copy(busy = false) }
        }
        val ready = PluginAccessState(requirement, PluginAccessStatus.READY, actionId = actionId)
        publishCredentialState(requirement, ready)
    }

    /** Revoke only this requirement's session grant; no account/token values are exposed to Compose. */
    fun revokeCredential(requirementId: String) {
        if (closed || interactionRequest != null) return
        val configurable = session as? ConfigurableMediaSourceSession ?: error("Session access is unavailable.")
        val requirement = configurable.configuration.access.firstOrNull { it.id == requirementId }
            ?: error("Unknown access requirement.")
        val reference = credentials[requirementId] ?: return
        configurable.revokeCredential(reference)
        credentials.remove(requirementId)
        credentialRevision++
        discardAccountResults()
        val action = configurable.configuration.actions.firstOrNull { it.id == requirement.actionId }
        publishCredentialState(requirementId, PluginAccessState(requirementId,
            if (action?.kind == PluginAccessActionKind.SESSION_TOKEN) PluginAccessStatus.MISSING else PluginAccessStatus.UNSUPPORTED,
            actionId = requirement.actionId))
        loadInvalidatedList()
    }

    private fun publishCredentialState(requirement: String, access: PluginAccessState) {
        fun List<PluginAccessState>.updated() = filterNot { it.requirementId == requirement } + access
        mutableState.update { current -> current.copy(access = current.access.updated(),
            authorizedRequirements = credentials.keys.toSet(),
            accessBeforeReader = if (current.page == MediaBrowserPage.READER) current.accessBeforeReader.updated() else emptyList(),
            catalogue = current.catalogue.copy(access = current.catalogue.access.updated()),
            searchResults = current.searchResults.copy(access = current.searchResults.access.updated())) }
    }

    private fun filterSurface(page: MediaBrowserPage): PluginFilterSurface? =
        page.filterSurface()?.takeIf { session.pluginConfiguration.scopedGroups.isNotEmpty() }

    private fun operation(kind: PluginOperationKind, item: MediaItem? = null, chapter: MediaChapter? = null,
        query: String = "", page: Int = 1, providerFilters: Map<String, PluginFilterValue>? = null,
        filterSurface: PluginFilterSurface? = if (state.value.savedEntry) null else filterSurface(state.value.listOrigin)): PluginOperation =
        PluginOperation(kind, state.value.kind, query, page, item, chapter,
            filters = providerFilters ?: resolvePluginFilters(session.pluginConfiguration.forFilterSurface(filterSurface),
                state.value.filters, PluginFilterScope.PROVIDER),
            credentialRefs = credentials.toMap(), filterSurface = filterSurface)

    fun cachedFilterOptions(surface: PluginFilterSurface, query: PluginFilterOptionQuery,
        draft: Map<String, PluginFilterValue>): PluginFilterOptions? {
        if (closed || query.term.isNotEmpty() || surface != filterSurface(state.value.page)) return null
        val values = resolvePluginFilterOptionDraft(session.pluginConfiguration.forFilterSurface(surface), query, draft)
        return optionCache.peek(FilterOptionCache.Key(surface, query.fieldId, values))
    }

    suspend fun queryFilterOptions(surface: PluginFilterSurface, query: PluginFilterOptionQuery,
        draft: Map<String, PluginFilterValue>): PluginFilterOptions {
        check(!closed && surface == filterSurface(state.value.page)) { "This filter surface is no longer open." }
        val configuration = session.pluginConfiguration.forFilterSurface(surface)
        val filters = resolvePluginFilterOptionDraft(configuration, query, draft).immutableValues()
        val revision = credentialRevision
        val selected = filters[query.fieldId]?.choiceIds.orEmpty()
        suspend fun fetch(lookup: PluginFilterOptionQuery): PluginFilterOptions {
            val response = session.source.execute(PluginOperation(PluginOperationKind.FILTER_OPTIONS, state.value.kind,
                filters = filters, credentialRefs = credentials.toMap(), filterSurface = surface, filterOptionQuery = lookup))
            currentCoroutineContext().ensureActive()
            check(!closed && surface == filterSurface(state.value.page) && revision == credentialRevision) { "The filter context changed." }
            return requireNotNull(response.filterOptions).also { validatePluginFilterOptionsResult(lookup, selected, it) }
        }
        if (query.term.isEmpty()) return optionCache.load(FilterOptionCache.Key(surface, query.fieldId, filters)) { fetch(query) }
        val result = fetch(query)
        // Selected IDs are echoed even for an unmatched query. Only retry a genuine miss,
        // and never retry an error or override the provider's invalidation of a selection.
        if (result.unavailableChoiceIds.isNotEmpty() || result.options.any { it.id !in selected }) return result
        val alternate = alternateFilterTerm(query.term) ?: return result
        return fetch(query.copy(term = alternate))
    }

    private fun warmFilterOptions() {
        val current = state.value
        val surface = filterSurface(current.page) ?: return
        if (current.page == MediaBrowserPage.SEARCH && !current.searchSubmitted || current.error != null) return
        val fields = session.pluginConfiguration.forFilterSurface(surface).groups.flatMap { it.fields }
            .filter { it.dynamicOptions && it.scope == PluginFilterScope.PROVIDER }.map { it.id }
        if (fields.isNotEmpty()) optionCache.warm(fields) { id ->
            // The SDK checks dependencies and defaults before issuing any provider operation.
            val choices = queryFilterOptions(surface, PluginFilterOptionQuery(id), current.filters)
            currentCoroutineContext().ensureActive()
            mutableState.update { latest ->
                if (latest.page != current.page || latest.filters != current.filters ||
                    latest.accountGeneration != current.accountGeneration) latest
                else if (choices.options.isEmpty()) latest.copy(emptyFilterFields = latest.emptyFilterFields + id)
                else if (id in latest.emptyFilterFields) latest.copy(emptyFilterFields = latest.emptyFilterFields - id)
                else latest
            }
        }
    }

    /** Returns false when media from this request must not be published. */
    private fun publishAccess(reported: List<PluginAccessState>, request: PluginOperation, revision: Long): Boolean {
        if (revision != credentialRevision) return false
        val configurable = session as? ConfigurableMediaSourceSession
        val expired = reported.filter { access ->
            val reference = request.credentialRefs[access.requirementId]
            access.status == PluginAccessStatus.EXPIRED && reference != null && credentials[access.requirementId] == reference
        }
        if (expired.isNotEmpty()) {
            expired.forEach { access -> credentials.remove(access.requirementId)?.let { configurable?.revokeCredential(it) } }
            credentialRevision++
            discardAccountResults()
            // The originating work or chapter was discarded. Keep only the session-wide expiry notices.
            expired.forEach { publishCredentialState(it.requirementId, it) }
            return false
        }
        val ready = credentials.keys.filter { id -> reported.none { it.requirementId == id } }.map { id ->
            PluginAccessState(id, PluginAccessStatus.READY,
                actionId = session.pluginConfiguration.access.firstOrNull { it.id == id }?.actionId)
        }
        mutableState.update { retainList(it.copy(access = reported + ready, authorizedRequirements = credentials.keys.toSet())) }
        return true
    }

    private fun discardAccountResults() {
        operations.cancel()
        closeInteraction()
        invalidateLists(accountChanged = true)
    }

    private fun invalidateLists(accountChanged: Boolean = false) {
        optionCache.invalidate()
        fun MediaListSnapshot.invalidated() = copy(searchPage = 0, items = emptyList(), hasNextPage = false,
            error = null, listRequest = null, itemsIdentity = null, needsReload = true,
            filters = if (accountChanged) emptyMap() else filters,
            access = if (accountChanged) emptyList() else access)
        mutableState.update { value ->
            val current = retainList(value)
            val catalog = current.catalogue.invalidated()
            val search = current.searchResults.invalidated()
            val origin = current.page.takeIf { it in listPages } ?: current.listOrigin
            val invalidated = current.copy(catalogue = catalog, searchResults = search,
                accountGeneration = if (accountChanged) current.accountGeneration + 1 else current.accountGeneration)
            if (accountChanged && current.savedEntry) invalidated.copy(page = MediaBrowserPage.DETAILS,
                selectedItem = savedReferenceItem, busy = false, detailsLoaded = false, chapters = emptyList(),
                chapterIndex = null, requestedChapterIndex = null, content = null, readerTextBlocks = emptyList(),
                filters = emptyMap(), access = emptyList(), accessBeforeReader = emptyList(), error = null,
                returnFromReaderToOrigin = false, savedChapterMissing = false,
                savedChapterListIncomplete = false, chapterListComplete = false, detailsResponseComplete = false,
                resumePositionFailure = null)
            else if (accountChanged || current.page in listPages)
                invalidated.showList(origin, if (origin == MediaBrowserPage.SEARCH) search else catalog)
            else invalidated
        }
    }

    private fun loadInvalidatedList() {
        if (state.value.listNeedsReload) refreshList()
    }

    override fun dispatch(intent: MediaBrowserIntent) {
        if (closed) return
        if (interactionRequest != null) {
            when (intent) {
                is MediaBrowserIntent.SubmitInteraction -> submitInteraction(intent)
                MediaBrowserIntent.RetryInteractionOpen -> retryInteractionOpen()
                MediaBrowserIntent.CloseInteraction, MediaBrowserIntent.Back -> {
                    val screen = mutableInteraction.value.screen
                    if (screen == null || !screen.busy || screen.page == null) closeInteraction()
                }
                else -> Unit
            }
            return
        }
        if (state.value.savedEntry && intent !is MediaBrowserIntent.OpenSaved && intent !is MediaBrowserIntent.OpenExternalItem &&
            intent !is MediaBrowserIntent.OpenChapter && intent !is MediaBrowserIntent.ResumeWork &&
            intent !is MediaBrowserIntent.OpenInteraction && intent != MediaBrowserIntent.Retry && intent != MediaBrowserIntent.Back) return
        when (intent) {
            is MediaBrowserIntent.OpenSaved -> openSaved(intent.launch)
            is MediaBrowserIntent.OpenInteraction -> openInteraction(intent)
            is MediaBrowserIntent.SubmitInteraction, MediaBrowserIntent.CloseInteraction, MediaBrowserIntent.RetryInteractionOpen -> Unit
            is MediaBrowserIntent.Search -> searchCatalogue(intent.query)
            MediaBrowserIntent.OpenSearch -> openSearch()
            is MediaBrowserIntent.EditSearch -> if (state.value.page == MediaBrowserPage.SEARCH)
                mutableState.update { it.copy(searchDraft = intent.query.take(200)) }
            is MediaBrowserIntent.SubmitSearch -> submitSearch(intent.query)
            MediaBrowserIntent.RefreshList -> refreshList()
            is MediaBrowserIntent.ApplyFilters -> applyFilters(intent.values)
            MediaBrowserIntent.LoadMore -> loadMore()
            is MediaBrowserIntent.OpenItem -> openItem(intent.item)
            is MediaBrowserIntent.OpenExternalItem -> openItem(intent.item, launch = null, externalEntry = true, initialChapterId = intent.initialChapterId)
            is MediaBrowserIntent.OpenChapter -> openChapter(intent.index)
            is MediaBrowserIntent.ResumeWork -> resumeFromDetails(intent.key)
            MediaBrowserIntent.Retry -> retry()
            MediaBrowserIntent.Back -> back()
        }
    }

    private fun openInteraction(intent: MediaBrowserIntent.OpenInteraction) {
        val current = state.value
        if (current.busy) return
        val configuration = session.pluginConfiguration
        val entry = configuration.entries.singleOrNull { it.id == intent.entryId && intent.location in it.locations } ?: return
        val allowed = when (intent.location) {
            PluginInteractionLocation.CATALOG -> intent.requirementId == null && current.page == MediaBrowserPage.CATALOG
            PluginInteractionLocation.SEARCH -> intent.requirementId == null && current.page == MediaBrowserPage.SEARCH
            PluginInteractionLocation.WORK_DETAILS -> intent.requirementId == null && current.page == MediaBrowserPage.DETAILS && current.selectedItem != null
            PluginInteractionLocation.ACCESS -> configuration.access.any {
                it.id == intent.requirementId && it.interactionEntryId == entry.id
            } && current.access.any { it.requirementId == intent.requirementId && it.status !in setOf(PluginAccessStatus.READY, PluginAccessStatus.UNSUPPORTED) }
        }
        if (!allowed) return
        val origin = current.interactionOrigin()
        val request = PluginInteractionRequest(entry.id, intent.location, intent.requirementId,
            workId = origin.workId, chapterId = origin.chapterId)
        validatePluginInteractionRequest(configuration, request)
        interactionRequest = request
        interactionOrigin = origin
        mutableInteraction.value = PluginInteractionState(screen = PluginInteractionScreenState(entry))
        executeInteraction(request)
    }

    private fun submitInteraction(intent: MediaBrowserIntent.SubmitInteraction) {
        val request = interactionRequest ?: return
        val screen = mutableInteraction.value.screen ?: return
        val page = screen.page ?: return
        if (screen.busy || screen.pageRevision != intent.pageRevision) return
        val values = intent.values.mapValues { (_, value) -> value.copy(choiceIds = value.choiceIds.toList()) }
        try {
            validatePluginFormSubmission(page, intent.actionId, values)
        } catch (_: IllegalArgumentException) {
            mutableInteraction.update { it.copy(screen = screen.copy(failure = PluginInteractionFailure.INVALID_INPUT)) }
            return
        }
        executeInteraction(request.copy(submission = PluginInteractionSubmission(page.id, intent.actionId, values, interactionContext)))
    }

    private fun retryInteractionOpen() {
        val screen = mutableInteraction.value.screen ?: return
        if (!screen.busy && screen.page == null && screen.failure == PluginInteractionFailure.REQUEST)
            interactionRequest?.let(::executeInteraction)
    }

    private fun executeInteraction(request: PluginInteractionRequest) {
        val origin = interactionOrigin ?: return
        val revision = credentialRevision
        interactionOperations.launch(
            onStart = { mutableInteraction.update { it.copy(screen = it.screen?.copy(busy = true, failure = null)) } },
            onFailure = { mutableInteraction.update { it.copy(screen = it.screen?.copy(failure = PluginInteractionFailure.REQUEST)) } },
            onFinish = { mutableInteraction.update { it.copy(screen = it.screen?.copy(busy = false)) } },
        ) {
            val result = session.source.execute(PluginOperation(PluginOperationKind.INTERACTION, state.value.kind,
                credentialRefs = credentials.toMap(), interaction = request))
            currentCoroutineContext().ensureActive()
            if (origin != state.value.interactionOrigin() || revision != credentialRevision) {
                closeInteraction()
                return@launch
            }
            val returned = requireNotNull(result.interaction)
            validatePluginInteractionResult(returned)
            val page = returned.page
            if (page != null) {
                interactionContext = page.context
                val pageRevision = ++interactionPageRevision
                mutableInteraction.update { it.copy(screen = it.screen?.copy(page = page.copy(context = ""), pageRevision = pageRevision)) }
            } else {
                val completion = checkNotNull(returned.completion)
                check(request.submission != null || completion.effect == PluginInteractionEffect.NONE)
                clearInteractionContext()
                mutableInteraction.value = PluginInteractionState(completionMessage = completion.message)
                when (completion.effect) {
                    PluginInteractionEffect.NONE -> Unit
                    PluginInteractionEffect.REFRESH_LIST -> {
                        invalidateLists()
                        loadInvalidatedList()
                    }
                    PluginInteractionEffect.RETRY_ORIGIN -> when (request.location) {
                        PluginInteractionLocation.ACCESS -> retry()
                        PluginInteractionLocation.WORK_DETAILS -> {
                            val launch = savedLaunch
                            if (launch != null) openSaved(launch) else state.value.selectedItem?.let { openItem(it) }
                        }
                        PluginInteractionLocation.CATALOG, PluginInteractionLocation.SEARCH -> refreshList()
                    }
                }
            }
        }
    }

    fun clearInteractionMessage() {
        mutableInteraction.update { it.copy(completionMessage = null) }
    }

    fun dismissDisconnectedInteraction() {
        closeInteraction()
    }

    private fun closeInteraction() {
        interactionOperations.cancel()
        clearInteractionContext()
        mutableInteraction.value = PluginInteractionState()
    }

    private fun clearInteractionContext() {
        interactionRequest = null
        interactionOrigin = null
        interactionContext = ""
    }

    private data class InteractionOrigin(val page: MediaBrowserPage, val workId: MediaId?, val chapterId: String?)

    private fun MediaBrowserState.interactionOrigin(): InteractionOrigin = InteractionOrigin(page, selectedItem?.id,
        if (page == MediaBrowserPage.READER) (requestedChapterIndex ?: chapterIndex)?.let { chapters.getOrNull(it)?.id } else null)

    private fun retainList(state: MediaBrowserState): MediaBrowserState = when (state.page) {
        MediaBrowserPage.CATALOG -> state.copy(catalogue = state.listSnapshot())
        MediaBrowserPage.SEARCH -> state.copy(searchResults = state.listSnapshot())
        else -> state
    }

    private fun listRequest(query: String, filters: Map<String, PluginFilterValue>, page: Int,
        destination: MediaBrowserPage = state.value.page): MediaListRequest {
        val surface = filterSurface(destination)
        val provider = resolvePluginFilters(session.pluginConfiguration.forFilterSurface(surface), filters,
            PluginFilterScope.PROVIDER).immutableValues()
        return MediaListRequest(MediaListIdentity(query, provider, surface), page)
    }

    private fun requestList(request: MediaListRequest, begin: (MediaBrowserState) -> MediaBrowserState = { it }) {
        replace(begin = { current ->
            begin(current).copy(query = request.identity.query, listRequest = request, listNeedsReload = false,
                emptyFilterFields = if (request.page == 1) emptySet() else current.emptyFilterFields)
        }) {
            fetchSearch(request)
            if (request.page == 1 && state.value.itemsIdentity == request.identity) warmFilterOptions()
        }
    }

    private fun searchCatalogue(query: String) {
        val normalized = query.trim().take(200)
        val current = state.value
        val catalogue = if (current.page == MediaBrowserPage.CATALOG) current.listSnapshot() else current.catalogue
        requestList(listRequest(normalized, catalogue.filters, 1, MediaBrowserPage.CATALOG), begin = {
            retainList(it).showList(MediaBrowserPage.CATALOG, catalogue)
        })
    }

    private fun openSearch() {
        if (state.value.page != MediaBrowserPage.CATALOG) return
        replace(busy = false, clearError = false, begin = { current ->
            retainList(current).showList(MediaBrowserPage.SEARCH, current.searchResults)
        }) {}
        loadInvalidatedList()
    }

    private fun submitSearch(query: String) {
        if (state.value.page != MediaBrowserPage.SEARCH) return
        val normalized = query.trim().take(200)
        val current = state.value
        mutableState.update { it.copy(searchDraft = normalized) }
        // Refresh/Retry have separate intents: confirming the same committed identity never replaces it.
        if (current.searchSubmitted && normalized == current.query && !current.listNeedsReload) return
        requestList(listRequest(normalized, current.filters, 1), begin = {
            it.copy(searchSubmitted = true, searchDraft = normalized)
        })
    }

    private fun refreshList() {
        val current = state.value
        if (current.page !in listPages || current.busy || current.page == MediaBrowserPage.SEARCH && !current.searchSubmitted) return
        optionCache.invalidate(filterSurface(current.page))
        requestList(listRequest(current.query, current.filters, 1))
    }

    private fun applyFilters(values: Map<String, PluginFilterValue>) {
        val current = state.value
        if (current.page !in listPages) return
        val configuration = session.pluginConfiguration.forFilterSurface(filterSurface(current.page))
        val resolved = resolvePluginFilters(configuration, values).immutableValues()
        if (resolved == current.filters) return
        val before = resolvePluginFilters(configuration, current.filters, PluginFilterScope.PROVIDER)
        val after = resolvePluginFilters(configuration, resolved, PluginFilterScope.PROVIDER)
        if (before == after || current.page == MediaBrowserPage.SEARCH && !current.searchSubmitted) {
            mutableState.update { retainList(it.copy(filters = resolved)) }
        } else requestList(listRequest(current.query, resolved, 1), begin = { it.copy(filters = resolved) })
    }

    private fun loadMore() {
        val current = state.value
        if (current.page !in listPages || current.busy || current.error != null ||
            current.page == MediaBrowserPage.SEARCH && !current.searchSubmitted || !current.hasNextPage ||
            current.searchPage <= 0 || current.searchPage == Int.MAX_VALUE) return
        val request = listRequest(current.query, current.filters, current.searchPage + 1)
        if (current.itemsIdentity != request.identity) return
        requestList(request)
    }

    private fun openSaved(launch: MediaLibraryLaunch) {
        savedLaunch = launch
        val item = launch.work.takeIf { matchesWork(it.key, it.key.mediaId) }?.reopenItem(session)
        savedReferenceItem = item
        if (item == null) replace(busy = false, begin = {
            MediaBrowserState(it.kind, page = MediaBrowserPage.DETAILS, savedEntry = true,
                savedReferenceUnavailable = true, accountGeneration = it.accountGeneration)
        }) {}
        else openItem(item, launch)
    }

    private fun openItem(item: MediaItem, launch: MediaLibraryLaunch? = null, externalEntry: Boolean = false,
        initialChapterId: String? = null) {
        val current = state.value
        val origin = when (current.page) {
            MediaBrowserPage.SEARCH -> MediaBrowserPage.SEARCH
            MediaBrowserPage.DETAILS, MediaBrowserPage.READER -> current.listOrigin
            MediaBrowserPage.CATALOG -> MediaBrowserPage.CATALOG
        }
        replace(begin = { retainList(it).copy(page = MediaBrowserPage.DETAILS, listOrigin = origin,
            selectedItem = item, chapters = emptyList(), chapterIndex = null, requestedChapterIndex = null, content = null,
            readerTextBlocks = emptyList(), detailsLoaded = false, access = emptyList(), accessBeforeReader = emptyList(),
            savedEntry = launch != null || externalEntry, returnFromReaderToOrigin = false, savedChapterMissing = false,
            savedReferenceUnavailable = false, savedChapterListIncomplete = false, chapterListComplete = false,
            detailsResponseComplete = false, resumePositionFailure = null) }) {
            val request = operation(PluginOperationKind.DETAILS, item = item)
            val revision = credentialRevision
            val result = session.source.execute(request)
            currentCoroutineContext().ensureActive()
            if (!publishAccess(result.access, request, revision)) return@replace
            val needsAccess = result.access.any { it.status != PluginAccessStatus.READY }
            if (needsAccess && result.details == null) return@replace
            val details = result.details ?: error("The provider returned no work details.")
            require(details.id == item.id) { "The provider returned a different work." }
            val detailsComplete = !result.hasNextPage && !needsAccess
            mutableState.update { it.copy(selectedItem = details, detailsLoaded = true, detailsResponseComplete = detailsComplete) }
            if ((launch != null || externalEntry) && needsAccess) return@replace
            if (!fetchChapters(details, detailsComplete)) return@replace
            if (initialChapterId != null && state.value.access.none { it.status != PluginAccessStatus.READY }) {
                openSavedChapter(details, initialChapterId, returnToOrigin = false)
                return@replace
            }
            if (launch == null || state.value.access.any { it.status != PluginAccessStatus.READY }) return@replace
            when (val target = launch.target) {
                MediaLibraryOpenTarget.Details -> Unit
                MediaLibraryOpenTarget.Resume -> resumePosition(launch.work.key, details, returnToOrigin = true)
                is MediaLibraryOpenTarget.Chapter -> openSavedChapter(details, target.id, returnToOrigin = true)
            }
        }
    }

    private fun matchesWork(key: MediaLibraryWorkKey, itemId: MediaId): Boolean =
        key.installationKey == installationKey && key.mediaId == itemId && itemId.kind == state.value.kind &&
            itemId.pluginId == session.source.descriptor.id && key.publisherId == session.verifiedPublisherId

    private fun resumeFromDetails(key: MediaLibraryWorkKey, returnToOrigin: Boolean = false) {
        val current = state.value
        val item = current.selectedItem ?: return
        if (current.page != MediaBrowserPage.DETAILS || !current.detailsLoaded || current.busy ||
            !matchesWork(key, item.id) ||
            current.access.any { it.status != PluginAccessStatus.READY }) return
        replace(begin = { it.copy(resumePositionFailure = null, savedChapterMissing = false, savedChapterListIncomplete = false) }) {
            resumePosition(key, item, returnToOrigin)
        }
    }

    private suspend fun resumePosition(key: MediaLibraryWorkKey, item: MediaItem, returnToOrigin: Boolean) {
        val position = try { loadSavedPosition(key) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(resumePositionFailure = ResumePositionFailure(key, returnToOrigin)) }
            return
        }
        currentCoroutineContext().ensureActive()
        if (position != null) openSavedChapter(item, position.chapterId, returnToOrigin)
    }

    private suspend fun openSavedChapter(item: MediaItem, chapterId: String, returnToOrigin: Boolean) {
        val current = state.value
        if (current.page != MediaBrowserPage.DETAILS || current.selectedItem?.id != item.id) return
        val index = current.chapters.indexOfFirst { it.id == chapterId && it.itemId == item.id && mediaLibraryOpaqueId(it.id) }
        if (index < 0) {
            mutableState.update { it.copy(savedChapterMissing = it.chapterListComplete, savedChapterListIncomplete = !it.chapterListComplete) }
            return
        }
        mutableState.update { it.beginChapter(index).copy(returnFromReaderToOrigin = returnToOrigin) }
        loadChapterContent(index, item, current.chapters[index])
    }

    /** Access results remain visible; a partial list cannot establish that a chapter disappeared. */
    private suspend fun fetchChapters(item: MediaItem, detailsComplete: Boolean): Boolean {
        val request = operation(PluginOperationKind.CHAPTERS, item = item)
        val revision = credentialRevision
        val result = session.source.execute(request)
        currentCoroutineContext().ensureActive()
        if (!publishAccess(result.access, request, revision)) return false
        require(result.chapters.all { it.itemId == item.id } && result.chapters.distinctBy { it.id }.size == result.chapters.size) {
            "The chapter list does not match this work."
        }
        val complete = detailsComplete && result.access.none { it.status != PluginAccessStatus.READY } && !result.hasNextPage &&
            session.supportsCompleteChapterList(item.id.kind) && result.chapters.all { mediaLibraryOpaqueId(it.id) }
        mutableState.update { it.copy(chapters = result.chapters, chapterListComplete = complete) }
        return true
    }

    private fun MediaBrowserState.beginChapter(index: Int): MediaBrowserState {
        val wasReader = page == MediaBrowserPage.READER
        val retainContent = wasReader && content != null
        return copy(page = MediaBrowserPage.READER, requestedChapterIndex = index,
            chapterIndex = if (retainContent) chapterIndex else index,
            content = if (retainContent) content else null,
            readerTextBlocks = if (retainContent) readerTextBlocks else emptyList(), access = emptyList(),
            accessBeforeReader = if (wasReader) accessBeforeReader else access,
            returnFromReaderToOrigin = wasReader && returnFromReaderToOrigin, savedChapterMissing = false,
            savedChapterListIncomplete = false, resumePositionFailure = null)
    }

    private fun openChapter(index: Int) {
        val current = state.value
        if (current.busy && (current.savedEntry || current.page == MediaBrowserPage.READER)) return
        val chapter = current.chapters.getOrNull(index) ?: return
        replace(begin = { it.beginChapter(index) }) { loadChapterContent(index, current.selectedItem, chapter) }
    }

    private suspend fun loadChapterContent(index: Int, item: MediaItem?, chapter: MediaChapter) {
        val request = operation(PluginOperationKind.CONTENT, item = item, chapter = chapter)
        val revision = credentialRevision
        val result = session.source.execute(request)
        currentCoroutineContext().ensureActive()
        if (!publishAccess(result.access, request, revision)) return
        val content = result.content ?: if (result.access.any { it.status != PluginAccessStatus.READY })
            error("This chapter requires an action from the plugin.") else error("The provider returned no chapter content.")
        val blocks = withContext(preparationDispatcher) { readerTextBlocks(content.text.orEmpty()) }
        currentCoroutineContext().ensureActive()
        mutableState.update { it.copy(chapterIndex = index, requestedChapterIndex = null,
            content = content, readerTextBlocks = blocks) }
    }

    private fun retry() {
        val current = state.value
        if (current.busy) return
        when (current.page) {
            MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> {
                if (current.page == MediaBrowserPage.SEARCH && !current.searchSubmitted) return
                requestList(current.listRequest ?: listRequest(current.query, current.filters, 1))
            }
            MediaBrowserPage.DETAILS -> {
                val positionFailure = current.resumePositionFailure
                val launch = savedLaunch.takeIf { current.savedEntry }
                if (positionFailure != null) resumeFromDetails(positionFailure.key, positionFailure.returnToOrigin)
                else if (launch != null) openSaved(launch)
                else current.selectedItem?.let { item ->
                    if (current.detailsLoaded && current.detailsResponseComplete) {
                        replace(begin = { it.copy(savedChapterMissing = false, savedChapterListIncomplete = false) }) {
                            fetchChapters(item, current.detailsResponseComplete)
                        }
                    } else openItem(item)
                }
            }
            MediaBrowserPage.READER -> (current.requestedChapterIndex ?: current.chapterIndex)?.let(::openChapter)
        }
    }

    private fun back() {
        if (!state.value.hasNestedBack) return
        replace(busy = false, clearError = false, begin = { retainList(it).backDestination() ?: it }) {}
        loadInvalidatedList()
    }

    override suspend fun close() = withContext(NonCancellable) {
        if (closed) return@withContext
        closed = true
        closeInteraction()
        optionCache.close()
        interactionOperations.close()
        operations.close()
        val configurable = session as? ConfigurableMediaSourceSession
        val references = credentials.values.toList()
        credentials.clear()
        val revoke = references.map { reference -> suspend {
            // If the owning installation was closed first, its credential store is already gone.
            try { configurable?.revokeCredential(reference) } catch (_: PluginSessionClosedException) { }
            Unit
        } }
        closeResources(*revoke.toTypedArray(), { session.close() })
    }

    private suspend fun fetchSearch(request: MediaListRequest) {
        val operation = operation(PluginOperationKind.SEARCH, query = request.identity.query, page = request.page,
            providerFilters = request.identity.providerFilters, filterSurface = request.identity.filterSurface)
        val revision = credentialRevision
        val result = session.source.execute(operation)
        currentCoroutineContext().ensureActive()
        if (!publishAccess(result.access, operation, revision)) return
        // Access-only failures must not overwrite the successful visible list or its source page.
        if (result.access.any { it.status != PluginAccessStatus.READY } && result.items.isEmpty())
            error("Catalogue access needs attention.")
        mutableState.update { current ->
            if (current.listRequest != request) current else retainList(current.copy(searchPage = request.page,
                items = if (request.page == 1) CatalogItems.Empty.append(result.items)
                    else CatalogItems.from(current.items).append(result.items),
                hasNextPage = result.hasNextPage, itemsIdentity = request.identity))
        }
    }

    private fun replace(busy: Boolean = true, clearError: Boolean = true,
        begin: (MediaBrowserState) -> MediaBrowserState = { it }, block: suspend () -> Unit) {
        if (closed) return
        val previousPage = state.value.page
        operations.launch(
            onStart = {
                mutableState.update { current ->
                    val next = begin(current)
                    retainList(next.copy(busy = busy, error = if (clearError) null else next.error))
                }
                // Cancel the old surface before an immediate dispatcher can start the next lookup.
                if (state.value.page != previousPage) optionCache.cancelQueries()
            },
            onFailure = { failure -> mutableState.update { retainList(it.copy(error = (failure.message ?: failure.toString()).take(4000))) } },
            onFinish = { mutableState.update { retainList(it.copy(busy = false)) } },
            block = block,
        )
        if (!busy && state.value.page != previousPage && state.value.page in listPages && !state.value.listNeedsReload) {
            warmFilterOptions()
        }
    }

    private fun Map<String, PluginFilterValue>.immutableValues() = mapValues { (_, value) ->
        value.copy(choiceIds = value.choiceIds.toList())
    }.toMap()

    private companion object {
        val listPages = setOf(MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH)
    }
}
