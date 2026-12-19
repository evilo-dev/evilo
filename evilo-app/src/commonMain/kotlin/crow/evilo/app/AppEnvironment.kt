package crow.evilo.app

import coil3.PlatformContext
import crow.evilo.architecture.closeResources
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ImageSettingsStore
import crow.evilo.feature.reader.ReaderExperienceStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import crow.evilo.plugin.api.HOST_FILTER_CAPABILITY
import crow.evilo.plugin.api.HOST_ACCESS_CAPABILITY
import crow.evilo.plugin.api.HOST_INTERACTION_CAPABILITY
import crow.evilo.plugin.api.HOST_SCOPED_FILTER_CAPABILITY
import crow.evilo.search.SearchHistoryStore
import crow.evilo.di.eviloCoreModule
import crow.evilo.di.eviloUiModule
import crow.evilo.feature.browse.PluginHomeStore
import crow.evilo.feature.browse.PluginUpdatesStore
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.HOST_MEDIA_LIBRARY_CAPABILITY
import crow.evilo.feature.library.MediaLibraryUpdates
import crow.evilo.feature.search.AggregatedSearchStore
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.HOST_HTTP_CAPABILITY
import crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY
import crow.evilo.plugin.api.HOST_STORAGE_CAPABILITY
import crow.evilo.plugin.runtime.HOST_TRANSPORT_FAILURE_CAPABILITY
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.wasmline.loader.WasmlineTrustedKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication

internal class AppEnvironment private constructor(
    val koin: KoinApplication,
    val home: PluginHomeStore,
    val fonts: crow.evilo.font.FontSettingsStore,
    val fontLoader: AppFontLoader,
    val appearance: AppearanceSettingsStore,
    val readerSettings: ReaderSettingsStore,
    val imageSettings: ImageSettingsStore,
    val readerExperience: ReaderExperienceStore,
    val catalogDisplay: crow.evilo.feature.reader.CatalogDisplaySettingsStore,
    val searchHistory: SearchHistoryStore,
    private val connections: AppPluginController,
    private val images: EviloImages,
    private val transport: BoundedHttpTransport,
    private val libraryUpdates: MediaLibraryUpdates,
    private val aggregatedSearch: AggregatedSearchStore,
    private val pluginUpdates: PluginUpdatesStore,
    private val downloadManager: OfflineDownloadManager,
    private val storage: AppStorage,
    private val lifetime: Job,
) {
    private var closed = false

    suspend fun close() {
        if (closed) return
        closed = true
        closeResources(
            { home.close() },
            { pluginUpdates.close() },
            { aggregatedSearch.close() },
            { downloadManager.close() },
            { libraryUpdates.close() },
            { appearance.close() },
            { readerSettings.close() },
            { imageSettings.close() },
            { readerExperience.close() },
            { catalogDisplay.close() },
            { searchHistory.close() },
            { fonts.close() },
            { fontLoader.close() },
            { connections.close() },
            { images.close() },
            { transport.close() },
            { lifetime.cancelAndJoin() },
            { storage.close() },
            { koin.close() },
        )
    }

    companion object {
        suspend fun create(factory: AppStorageFactory, context: PlatformContext, parentScope: CoroutineScope,
            debugDiagnostics: Boolean = false): AppEnvironment {
            val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
            val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
            var storage: AppStorage? = null
            var application: KoinApplication? = null
            var transport: BoundedHttpTransport? = null
            var images: EviloImages? = null
            var connections: AppPluginController? = null
            var home: PluginHomeStore? = null
            var fonts: crow.evilo.font.FontSettingsStore? = null
            var fontLoader: AppFontLoader? = null
            var appearance: AppearanceSettingsStore? = null
            var readerSettings: ReaderSettingsStore? = null
            var imageSettings: ImageSettingsStore? = null
            var readerExperience: ReaderExperienceStore? = null
            var catalogDisplay: crow.evilo.feature.reader.CatalogDisplaySettingsStore? = null
            var searchHistory: SearchHistoryStore? = null
            var libraryUpdates: MediaLibraryUpdates? = null
            var aggregatedSearch: AggregatedSearchStore? = null
            var pluginUpdates: PluginUpdatesStore? = null
            var downloadManager: OfflineDownloadManager? = null
            try {
                currentCoroutineContext().ensureActive()
                val backend = factory.create(scope).also { storage = it }
                val host = HostDescriptor(GeneratedEviloConfiguration.APP_VERSION, GeneratedEviloConfiguration.APP_VERSION_CODE,
                    capabilities = setOf(HOST_MEDIA_CAPABILITY, HOST_HTTP_CAPABILITY, HOST_STORAGE_CAPABILITY,
                        HOST_FILTER_CAPABILITY, HOST_SCOPED_FILTER_CAPABILITY, HOST_ACCESS_CAPABILITY, HOST_INTERACTION_CAPABILITY,
                        HOST_MEDIA_LIBRARY_CAPABILITY, HOST_TRANSPORT_FAILURE_CAPABILITY))
                val trustedKeys = WasmlineTrustedKeys { algorithm, keyId ->
                    if (algorithm == "Ed25519" && keyId == GeneratedEviloConfiguration.PLUGIN_KEY_ID)
                        GeneratedEviloConfiguration.PLUGIN_PUBLIC_KEY_HEX.hexToByteArray() else null
                }
                val container = koinApplication {
                    modules(eviloCoreModule(host, trustedKeys, backend.preferences, backend.catalogs, scope, debugDiagnostics,
                        manifests = backend.manifests, mediaLibrary = backend.mediaLibrary,
                        offlineDownloads = backend.offlineDownloads), eviloUiModule(context, backend.fonts, scope))
                }.also { application = it }
                val http = container.koin.get<BoundedHttpTransport>().also { transport = it }
                val imageLoader = container.koin.get<EviloImages>().also { images = it }
                val controller = container.koin.get<AppPluginController>().also { connections = it }
                val homeStore = container.koin.get<PluginHomeStore>().also { home = it }
                val loader = container.koin.get<AppFontLoader>().also { fontLoader = it }
                val fontStore = container.koin.get<crow.evilo.font.FontSettingsStore>().also { fonts = it }
                val appearanceStore = container.koin.get<AppearanceSettingsStore>().also { appearance = it }
                val readerStore = container.koin.get<ReaderSettingsStore>().also { readerSettings = it }
                val imageStore = container.koin.get<ImageSettingsStore>().also { imageSettings = it }
                val experienceStore = container.koin.get<ReaderExperienceStore>().also { readerExperience = it }
                val catalogStore = container.koin.get<crow.evilo.feature.reader.CatalogDisplaySettingsStore>().also { catalogDisplay = it }
                val historyStore = container.koin.get<SearchHistoryStore>().also { searchHistory = it }
                val updates = container.koin.get<MediaLibraryUpdates>().also { libraryUpdates = it }
                val globalSearch = container.koin.get<AggregatedSearchStore>().also { aggregatedSearch = it }
                val batchUpdates = container.koin.get<PluginUpdatesStore>().also { pluginUpdates = it }
                val downloads = container.koin.get<OfflineDownloadManager>().also { downloadManager = it }
                historyStore.initialize()
                appearanceStore.initialize()
                readerStore.initialize()
                imageStore.initialize()
                experienceStore.initialize()
                imageLoader.setMemoryBudget(imageStore.state.value.settings.memoryCacheMiB)
                scope.launch { imageStore.state.collectLatest { imageLoader.setMemoryBudget(it.settings.memoryCacheMiB) } }
                catalogStore.initialize()
                fontStore.initialize()
                fontStore.startCatalogSync()
                container.koin.get<PluginCatalogRepository>().initialize()
                currentCoroutineContext().ensureActive()
                return AppEnvironment(container, homeStore, fontStore, loader, appearanceStore, readerStore, imageStore,
                    experienceStore, catalogStore, historyStore, controller, imageLoader, http, updates, globalSearch,
                    batchUpdates, downloads, backend, lifetime)
            } catch (failure: Throwable) {
                try {
                    closeResources(
                        { home?.close() }, { pluginUpdates?.close() }, { aggregatedSearch?.close() },
                        { downloadManager?.close() }, { libraryUpdates?.close() }, { appearance?.close() }, { readerSettings?.close() },
                        { imageSettings?.close() }, { readerExperience?.close() }, { catalogDisplay?.close() }, { searchHistory?.close() },
                        { fonts?.close() }, { fontLoader?.close() },
                        { connections?.close() }, { images?.close() }, { transport?.close() },
                        { lifetime.cancelAndJoin() }, { storage?.close() }, { application?.close() },
                    )
                } catch (closeFailure: Throwable) {
                    if (failure !== closeFailure) failure.addSuppressed(closeFailure)
                }
                throw failure
            }
        }
    }
}
