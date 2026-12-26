package crow.evilo.feature.browse

import crow.evilo.app.PluginConnectionState
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginRepositoryState
import crow.evilo.plugin.catalog.PluginBlock

enum class HomeDestination { BROWSE, HISTORY, UPDATES, FAVORITES }
enum class HomeMoreDestination { SETTINGS, PLUGINS, DOWNLOADS, UPDATES, SOURCES }

/** Ordered slots are presentation; each destination keeps its identity across media types. */
data class HomeNavigation(
    val destinations: List<HomeDestination>,
    val default: HomeDestination = HomeDestination.BROWSE,
    val chapterBookmarks: Boolean = false,
) {
    init { require(default in destinations && destinations.distinct().size == destinations.size) }

    fun resolve(destination: HomeDestination): HomeDestination = destination.takeIf { it in destinations } ?: default
}

private val videoNavigation = HomeNavigation(
    listOf(HomeDestination.BROWSE, HomeDestination.HISTORY, HomeDestination.UPDATES, HomeDestination.FAVORITES),
)
private val readingNavigation = videoNavigation.copy(chapterBookmarks = true)

val MediaKind.homeNavigation: HomeNavigation get() = when (this) {
    MediaKind.MANGA, MediaKind.NOVEL -> readingNavigation
    MediaKind.ANIME, MediaKind.FILM -> videoNavigation
}

enum class CatalogFilter { ALL, INSTALLED }
data class BrowseFilters(val query: String = "", val sourceId: String? = null)

data class PluginReleaseChoice(val release: PluginRelease, val blocked: String?, val block: PluginBlock? = null,
    val officialSigner: Boolean = release.signing == null, val sharedPluginData: Boolean = false)

data class PluginEntry(
    val key: String,
    val listing: CatalogListing?,
    val installation: InstalledPlugin?,
    val releases: List<PluginReleaseChoice>,
    val recommended: PluginRelease?,
    val openBlockReason: String?,
    val openBlock: PluginBlock? = null,
) {
    val plugin get() = listing?.plugin ?: checkNotNull(installation).plugin
    val allowHttp get() = listing?.snapshot?.subscription?.allowHttp ?: checkNotNull(installation).allowHttp
    val sourceId get() = listing?.snapshot?.subscription?.id ?: checkNotNull(installation).sourceId
}

enum class SettingsSection { ROOT, BROWSE, PLUGINS, IMAGES, APPEARANCE, THEMING, SECURITY, ABOUT, FONTS, DATA, MOTION }

sealed interface HomePage {
    data object Sources : HomePage
    data object AddSource : HomePage
    data class SourceCatalog(val id: String) : HomePage
    data class SourceSettings(val id: String) : HomePage
    data class PluginDetail(val key: String, val rememberSourceOnOpen: Boolean = true) : HomePage
    data class ChooseSource(val pluginId: String) : HomePage
    data class PluginBrowser(
        val key: String,
        val rememberSourceOnOpen: Boolean = true,
        val targetKind: MediaKind = MediaKind.MANGA,
        val saved: MediaLibraryLaunch? = null,
        val initialItem: MediaItem? = null,
    ) : HomePage
    data object InstalledPlugins : HomePage
    data object PluginUpdates : HomePage
    data class GlobalSearch(val kind: MediaKind) : HomePage
    data object Downloads : HomePage
    data class OfflineBrowser(val workKey: MediaLibraryWorkKey, val initialChapterId: String? = null) : HomePage
    data object Statistics : HomePage
    data class Settings(val section: SettingsSection = SettingsSection.ROOT) : HomePage
    data object SettingsSearch : HomePage
    data object Libraries : HomePage
    data object Safety : HomePage
    data object About : HomePage
}

sealed interface HomeOverlay {
    data object ContentKinds : HomeOverlay
    data object More : HomeOverlay
    data object BrowseSources : HomeOverlay
    data class RemoveSource(val id: String) : HomeOverlay
    data class ReleaseReview(val key: String, val release: PluginRelease, val openAfterInstall: Boolean = false,
        val targetKind: MediaKind? = null) : HomeOverlay
    data class Uninstall(val key: String) : HomeOverlay
}

/** The menus anchored to the floating capsule; they share one panel and can swap in place. */
val HomeOverlay?.isCapsuleMenu: Boolean
    get() = this == HomeOverlay.ContentKinds || this == HomeOverlay.More

data class HomeNotice(val installationKey: String)

/** Transient destination information; never written to application preferences. */
data class SettingsSearchTarget(val section: SettingsSection, val itemId: String, val query: String,
    val destination: HomePage = HomePage.Settings(section))

data class PluginHomeState(
    val catalog: PluginRepositoryState = PluginRepositoryState(),
    val connection: PluginConnectionState = PluginConnectionState(),
    val entries: Map<String, PluginEntry> = emptyMap(),
    val destination: HomeDestination = HomeDestination.BROWSE,
    val browseFilters: Map<MediaKind, BrowseFilters> = emptyMap(),
    val sourceQueries: Map<String, String> = emptyMap(),
    val sourceFilters: Map<String, CatalogFilter> = emptyMap(),
    val installedQuery: String = "",
    val pages: List<HomePage> = emptyList(),
    val browse: BrowseProjection = BrowseProjection(),
    val kindCounts: Map<MediaKind, Int> = emptyMap(),
    val searchLabels: BrowseSearchLabels = BrowseSearchLabels(),
    val browseByKind: Map<MediaKind, BrowseProjection> = emptyMap(),
    /** Optimistic presentation only; repository-selected kind remains authoritative. */
    val pendingKind: MediaKind? = null,
    val selectingKind: Boolean = false,
    val overlay: HomeOverlay? = null,
    val changing: Boolean = false,
    val actionError: String? = null,
    val notice: HomeNotice? = null,
    val settingsSearchTarget: SettingsSearchTarget? = null,
    /** Search draft/results belong to the search route, not the settings landing grid. */
    val settingsSearchQuery: String = "",
    val settingsSearchSubmittedQuery: String = "",
    val libraryIssue: LibraryIssue? = null,
) {
    val displayedKind get() = pendingKind ?: catalog.selectedKind
    val rootDestination get() = displayedKind.homeNavigation.resolve(destination)
    val query get() = browseFilters[displayedKind]?.query.orEmpty()
    val browseSourceId get() = browseFilters[displayedKind]?.sourceId
    val busy get() = connection.busy || catalog.refreshing || changing || selectingKind
    val error get() = actionError ?: connection.error ?: catalog.error
    val page get() = pages.lastOrNull()
    val canMutate get() = !connection.busy && !changing && !selectingKind
}

sealed interface PluginHomeIntent {
    data class Navigate(val destination: HomeDestination) : PluginHomeIntent
    data class Search(val query: String) : PluginHomeIntent
    data class SetSearchLabels(val labels: BrowseSearchLabels) : PluginHomeIntent
    data object Back : PluginHomeIntent
    data object ShowBrowseSources : PluginHomeIntent
    data class SelectBrowseSource(val id: String?) : PluginHomeIntent
    data class SearchSource(val id: String, val query: String) : PluginHomeIntent
    data class FilterSource(val id: String, val filter: CatalogFilter) : PluginHomeIntent
    data class SearchInstalled(val query: String) : PluginHomeIntent
    data object Refresh : PluginHomeIntent

    /** Startup refresh: only the sources that own an installed plugin, so a large
     *  subscription list does not turn application start into hundreds of requests. */
    data object RefreshInstalled : PluginHomeIntent
    data class RefreshSource(val id: String) : PluginHomeIntent
    data object ShowSources : PluginHomeIntent
    data object ShowSafety : PluginHomeIntent
    data object ShowAbout : PluginHomeIntent
    data object ShowAddSource : PluginHomeIntent
    data class ShowSourceCatalog(val id: String) : PluginHomeIntent
    data class ShowSourceSettings(val id: String) : PluginHomeIntent
    data class ShowSettings(val section: SettingsSection = SettingsSection.ROOT) : PluginHomeIntent
    data object ShowSettingsSearch : PluginHomeIntent
    data class SearchSettings(val query: String) : PluginHomeIntent
    data class SubmitSettingsSearch(val query: String) : PluginHomeIntent
    data object ShowLibraries : PluginHomeIntent
    data class NavigateSettingsSearch(val section: SettingsSection, val itemId: String, val query: String,
        val destination: HomePage = HomePage.Settings(section)) : PluginHomeIntent
    data object ShowInstalled : PluginHomeIntent
    data object ShowPluginUpdates : PluginHomeIntent
    data class ShowGlobalSearch(val kind: MediaKind? = null) : PluginHomeIntent
    data object ShowDownloads : PluginHomeIntent
    data object ShowStatistics : PluginHomeIntent
    data class OpenPluginItem(val key: String, val kind: MediaKind, val item: MediaItem) : PluginHomeIntent
    data class OpenOfflineWork(val workKey: MediaLibraryWorkKey, val initialChapterId: String? = null) : PluginHomeIntent
    data object ShowContentKinds : PluginHomeIntent
    data object ShowMore : PluginHomeIntent
    data class SelectKind(val kind: MediaKind) : PluginHomeIntent
    data class SelectMore(val destination: HomeMoreDestination) : PluginHomeIntent
    data class DismissExpectedOverlay(val expected: HomeOverlay) : PluginHomeIntent
    data class ShowNsfw(val show: Boolean) : PluginHomeIntent
    data class MergeDuplicatePlugins(val merge: Boolean) : PluginHomeIntent
    data class AddSource(val url: String, val allowHttp: Boolean) : PluginHomeIntent
    data class EnableSource(val id: String, val enabled: Boolean) : PluginHomeIntent
    data class RequestSourceRemoval(val id: String) : PluginHomeIntent
    data class ConfirmSourceRemoval(val id: String) : PluginHomeIntent
    data class OpenPlugin(val key: String, val rememberSource: Boolean = true, val targetKind: MediaKind? = null) : PluginHomeIntent
    data class OpenSavedWork(val launch: MediaLibraryLaunch) : PluginHomeIntent
    data class RecoverSavedWork(val sourceId: String, val installationKey: String,
        val issue: LibraryIssue) : PluginHomeIntent
    data class ChoosePluginSource(val pluginId: String) : PluginHomeIntent
    data class SelectPreferredInstallation(val key: String) : PluginHomeIntent
    data class ManagePlugin(val key: String, val rememberSourceOnOpen: Boolean = true) : PluginHomeIntent
    data class ReviewRelease(val key: String, val versionCode: Long, val openAfterInstall: Boolean = false) : PluginHomeIntent
    data class ApproveInstall(val review: HomeOverlay.ReleaseReview, val publisherApproved: Boolean = false) : PluginHomeIntent
    data class RequestUninstall(val key: String) : PluginHomeIntent
    data class ConfirmUninstall(val key: String) : PluginHomeIntent
    data object DismissOverlay : PluginHomeIntent
    data object ClosePlugin : PluginHomeIntent
    data object DismissError : PluginHomeIntent
    data class DismissTransientError(val expectedActionError: String? = null, val expectedConnectionError: String? = null) : PluginHomeIntent
    data object DismissNotice : PluginHomeIntent
}
