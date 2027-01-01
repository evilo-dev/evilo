package crow.evilo.feature.reader

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginFormValue
import crow.evilo.plugin.api.PluginInteractionLocation

interface MediaSourceSession {
    val source: MediaSource
    val verifiedManifestSha256: String? get() = null
    val verifiedPublisherId: String? get() = null
    val officialPublisher: Boolean get() = false
    val libraryReferencesEnabled: Boolean get() = false
    fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest
    suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray
    suspend fun imageBytes(url: String, headers: Map<String, String>, onProgress: (crow.evilo.network.ktor.HttpTransferProgress) -> Unit): ByteArray =
        imageBytes(url, headers).also { onProgress(crow.evilo.network.ktor.HttpTransferProgress(it.size.toLong())) }
    fun externalStreamUrl(stream: MediaStream): String
    fun approveStreamRequest(stream: MediaStream): SourceRequest =
        SourceRequest(url = externalStreamUrl(stream), headers = emptyMap())
    suspend fun close()
}

enum class MediaBrowserPage { CATALOG, DETAILS, READER, SEARCH }

fun MediaBrowserPage.filterSurface(): PluginFilterSurface? = when (this) {
    MediaBrowserPage.CATALOG -> PluginFilterSurface.CATALOG
    MediaBrowserPage.SEARCH -> PluginFilterSurface.SEARCH
    else -> null
}

/** Provider query identity; host-local filter values do not change the remote result identity. */
data class MediaListIdentity(val query: String, val providerFilters: Map<String, PluginFilterValue> = emptyMap(),
    val filterSurface: PluginFilterSurface? = null)

/** Last immutable list attempt. Retry repeats its page instead of inferring append from visible rows. */
data class MediaListRequest(val identity: MediaListIdentity, val page: Int)

/** A retained remote list, independent of the details/reader destination above it. */
data class MediaListSnapshot(
    val query: String = "",
    val searchPage: Int = 0,
    val items: List<MediaItem> = emptyList(),
    val hasNextPage: Boolean = false,
    val error: String? = null,
    val filters: Map<String, PluginFilterValue> = emptyMap(),
    val listRequest: MediaListRequest? = null,
    val itemsIdentity: MediaListIdentity? = null,
    val access: List<PluginAccessState> = emptyList(),
    val needsReload: Boolean = false,
)

fun MediaBrowserPage.navigationDepth(): Int = when (this) {
    MediaBrowserPage.CATALOG -> 0
    MediaBrowserPage.SEARCH -> 1
    MediaBrowserPage.DETAILS -> 2
    MediaBrowserPage.READER -> 3
}

sealed interface MediaBrowserIntent {
    /** Legacy catalogue request; explicit work search uses SubmitSearch. */
    data class Search(val query: String) : MediaBrowserIntent
    data object OpenSearch : MediaBrowserIntent
    data class EditSearch(val query: String) : MediaBrowserIntent
    data class SubmitSearch(val query: String) : MediaBrowserIntent
    data object RefreshList : MediaBrowserIntent
    data class ApplyFilters(val values: Map<String, PluginFilterValue>) : MediaBrowserIntent
    data class OpenInteraction(val entryId: String, val location: PluginInteractionLocation,
        val requirementId: String? = null) : MediaBrowserIntent
    data class SubmitInteraction(val pageRevision: Long, val actionId: String,
        val values: Map<String, PluginFormValue>) : MediaBrowserIntent
    data object CloseInteraction : MediaBrowserIntent
    data object RetryInteractionOpen : MediaBrowserIntent
    data object LoadMore : MediaBrowserIntent
    data class OpenItem(val item: MediaItem) : MediaBrowserIntent
    data class OpenExternalItem(val item: MediaItem, val initialChapterId: String? = null) : MediaBrowserIntent
    data class OpenSaved(val launch: crow.evilo.feature.library.MediaLibraryLaunch) : MediaBrowserIntent
    data class OpenChapter(val index: Int) : MediaBrowserIntent
    data class ResumeWork(val key: MediaLibraryWorkKey) : MediaBrowserIntent
    data object Retry : MediaBrowserIntent
    data object Back : MediaBrowserIntent
}

data class ResumePositionFailure(val key: MediaLibraryWorkKey, val returnToOrigin: Boolean)

data class MediaBrowserState(
    val kind: MediaKind,
    val busy: Boolean = false,
    val page: MediaBrowserPage = MediaBrowserPage.CATALOG,
    val query: String = "",
    val searchPage: Int = 0,
    val items: List<MediaItem> = emptyList(),
    val hasNextPage: Boolean = false,
    val selectedItem: MediaItem? = null,
    val chapters: List<MediaChapter> = emptyList(),
    val chapterIndex: Int? = null,
    val content: MediaContent? = null,
    val readerTextBlocks: List<ReaderTextBlock> = emptyList(),
    val error: String? = null,
    val detailsLoaded: Boolean = false,
    val listOrigin: MediaBrowserPage = MediaBrowserPage.CATALOG,
    val catalogue: MediaListSnapshot = MediaListSnapshot(),
    val searchResults: MediaListSnapshot = MediaListSnapshot(),
    val searchDraft: String = "",
    val searchSubmitted: Boolean = false,
    val filters: Map<String, PluginFilterValue> = emptyMap(),
    val access: List<PluginAccessState> = emptyList(),
    val listRequest: MediaListRequest? = null,
    val itemsIdentity: MediaListIdentity? = null,
    /** Host-owned session grant IDs only; account IDs, references and token bytes never enter UI state. */
    val authorizedRequirements: Set<String> = emptySet(),
    /** Changes when old-account rows and session image entries must be discarded. */
    val accountGeneration: Long = 0L,
    /** Unfiltered choices confirmed empty for the current surface and applied filters only. */
    val emptyFilterFields: Set<String> = emptySet(),
    val listNeedsReload: Boolean = false,
    /** Pending/failed chapter target; chapterIndex continues to identify the displayed content. */
    val requestedChapterIndex: Int? = null,
    /** Access notices from details; a chapter access response belongs only to the reader. */
    val accessBeforeReader: List<PluginAccessState> = emptyList(),
    val savedEntry: Boolean = false,
    val returnFromReaderToOrigin: Boolean = false,
    val savedChapterMissing: Boolean = false,
    val savedReferenceUnavailable: Boolean = false,
    val savedChapterListIncomplete: Boolean = false,
    val chapterListComplete: Boolean = false,
    val detailsResponseComplete: Boolean = false,
    val resumePositionFailure: ResumePositionFailure? = null,
) {
    fun listSnapshot() = MediaListSnapshot(query, searchPage, items, hasNextPage, error, filters,
        listRequest, itemsIdentity, access, listNeedsReload)

    fun showList(destination: MediaBrowserPage, snapshot: MediaListSnapshot): MediaBrowserState = copy(
        page = destination, query = snapshot.query, searchPage = snapshot.searchPage, items = snapshot.items,
        emptyFilterFields = emptySet(),
        hasNextPage = snapshot.hasNextPage, error = snapshot.error, busy = false, filters = snapshot.filters,
        listRequest = snapshot.listRequest, itemsIdentity = snapshot.itemsIdentity, access = snapshot.access,
        listNeedsReload = snapshot.needsReload,
        selectedItem = null, chapters = emptyList(), chapterIndex = null, requestedChapterIndex = null, content = null,
        readerTextBlocks = emptyList(), detailsLoaded = false, accessBeforeReader = emptyList(),
        savedEntry = false, returnFromReaderToOrigin = false, savedChapterMissing = false, savedReferenceUnavailable = false,
        savedChapterListIncomplete = false, chapterListComplete = false, detailsResponseComplete = false, resumePositionFailure = null,
    )

    val hasNestedBack: Boolean get() = when (page) {
        MediaBrowserPage.CATALOG -> false
        MediaBrowserPage.SEARCH -> true
        MediaBrowserPage.DETAILS -> !savedEntry
        MediaBrowserPage.READER -> !returnFromReaderToOrigin
    }

    /** Null means that Back belongs to the caller's origin, not another media page. */
    fun backDestination(): MediaBrowserState? = when (page) {
        MediaBrowserPage.CATALOG -> null
        MediaBrowserPage.SEARCH -> showList(MediaBrowserPage.CATALOG, catalogue)
        MediaBrowserPage.DETAILS -> if (savedEntry) null else
            showList(listOrigin, if (listOrigin == MediaBrowserPage.SEARCH) searchResults else catalogue)
        MediaBrowserPage.READER -> if (returnFromReaderToOrigin) null else
            copy(page = MediaBrowserPage.DETAILS, chapterIndex = null, requestedChapterIndex = null, content = null,
                readerTextBlocks = emptyList(), busy = false, error = null, access = accessBeforeReader, accessBeforeReader = emptyList())
    }
}
