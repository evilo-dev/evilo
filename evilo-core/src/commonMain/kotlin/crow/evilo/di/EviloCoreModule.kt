package crow.evilo.di

import androidx.datastore.core.DataStore
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.search.SearchHistoryStore
import crow.evilo.app.AppPluginController
import crow.evilo.app.PluginSessionFactory
import crow.evilo.feature.browse.PluginHomeStore
import crow.evilo.feature.browse.PluginUpdatesStore
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.downloads.OfflineDownloadStore
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryUpdates
import crow.evilo.feature.reader.ReaderExperienceStore
import crow.evilo.font.BackupFontRestorer
import crow.evilo.feature.search.AggregatedSearchStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.feature.reader.MediaBrowserController
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.createEviloHttpClient
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryPluginManifestCache
import crow.evilo.storage.PluginCatalogStore
import crow.evilo.storage.PluginManifestCache
import crow.wasmline.loader.WasmlineTrustedKeys
import kotlinx.coroutines.CoroutineScope
import org.koin.dsl.module

fun eviloCoreModule(
    host: HostDescriptor,
    trustedKeys: WasmlineTrustedKeys,
    preferences: DataStore<EviloPreferences>,
    catalogs: PluginCatalogStore,
    appScope: CoroutineScope,
    debugDiagnostics: Boolean = false,
    manifests: PluginManifestCache = MemoryPluginManifestCache(),
    mediaLibrary: MediaLibraryStore = MemoryMediaLibraryStore(),
    offlineDownloads: OfflineDownloadStore = MemoryOfflineDownloadStore(),
) = module {
    single { host }
    single { trustedKeys }
    single<DataStore<EviloPreferences>> { preferences }
    single<PluginCatalogStore> { catalogs }
    single<PluginManifestCache> { manifests }
    single<MediaLibraryStore> { mediaLibrary }
    single<OfflineDownloadStore> { offlineDownloads }
    single { EviloPreferencesRepository(get()) }
    single { AppearanceSettingsStore(get<EviloPreferencesRepository>(), appScope) }
    single { ReaderSettingsStore(get<EviloPreferencesRepository>(), appScope) }
    single { crow.evilo.feature.reader.ImageSettingsStore(get<EviloPreferencesRepository>(), appScope) }
    single {
        val repository = get<EviloPreferencesRepository>()
        ReaderExperienceStore(repository, appScope, guideRepository = repository, library = get<MediaLibraryStore>())
    }
    single { crow.evilo.feature.reader.CatalogDisplaySettingsStore(get<EviloPreferencesRepository>(), appScope) }
    single { SearchHistoryStore(get<EviloPreferencesRepository>(), appScope) }
    single { createEviloHttpClient() }
    single { BoundedHttpTransport(get(), debugLogging = debugDiagnostics) }
    single { PluginCatalogRepository(get(), get(), get(), get(), officialKeys = get()) }
    single { PluginSessionFactory(get(), get(), get(), get(), get(), debugDiagnostics) }
    single { AppPluginController(get(), get<PluginSessionFactory>(), appScope, debugDiagnostics) }
    single { PluginHomeStore(get(), get(), appScope) }
    single { PluginUpdatesStore(get(), get(), appScope) }
    single { AggregatedSearchStore(get(), get<PluginSessionFactory>(), appScope) }
    single { OfflineDownloadManager(get(), appScope) }
    single {
        MediaLibraryBackupService(get(), get(), get(), get(), experienceStore = get<ReaderExperienceStore>(),
            appearanceStore = get(), catalogDisplayStore = get(), fontRestorer = getOrNull<BackupFontRestorer>(),
            imageSettingsStore = get())
    }
    single { MediaLibraryUpdates(get(), get(), get<PluginSessionFactory>(), appScope) }
    factory { (session: MediaSourceSession, kind: MediaKind, installationKey: String) ->
        val reader = get<ReaderExperienceStore>()
        MediaBrowserController(session, kind, appScope, loadSavedPosition = reader::loadLibraryPosition,
            installationKey = installationKey)
    }
}
