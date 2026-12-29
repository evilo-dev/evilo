package crow.evilo.storage

import androidx.datastore.core.DataStore
import crow.evilo.model.MediaKind
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsRepository
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.ReaderSettingsRepository
import crow.evilo.feature.reader.ReaderWorkOverride
import crow.evilo.feature.reader.CatalogDisplayPreferences
import crow.evilo.feature.reader.CatalogDisplaySettingsRepository
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryLimits
import crow.evilo.search.SearchHistoryRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class EviloPreferencesRepository(private val dataStore: DataStore<EviloPreferences>) :
    AppearanceSettingsRepository, ReaderSettingsRepository, SearchHistoryRepository, CatalogDisplaySettingsRepository,
    crow.evilo.feature.reader.ImageSettingsRepository, crow.evilo.feature.reader.ReaderGuideRepository,
    crow.evilo.feature.reader.ReaderReadingProgressRepository, crow.evilo.feature.reader.ReaderWorkSettingsRepository {
    override val imageSettings = dataStore.data.map { it.imageSettings }.distinctUntilChanged()
    override suspend fun setImageSettings(settings: crow.evilo.feature.reader.ImageSettings) {
        require(settings.isValid())
        dataStore.updateData { it.copy(imageSettings = settings) }
    }
    override val readerGuide = dataStore.data.map { it.readerGuide }.distinctUntilChanged()
    override suspend fun completeReaderGuide(version: Int) {
        require(version in 1..1000)
        dataStore.updateData { it.copy(readerGuide = crow.evilo.feature.reader.ReaderGuideState(maxOf(it.readerGuide.completedVersion, version))) }
    }
    override val readerPositions = dataStore.data.map { it.readerPositions }.distinctUntilChanged()
    override suspend fun saveReaderProgress(progress: crow.evilo.feature.reader.ReaderReadingProgress) {
        dataStore.updateData { it.copy(readerPositions = crow.evilo.feature.reader.ReaderProgressLimits.save(it.readerPositions, progress)) }
    }
    override val readerWorkOverrides = dataStore.data.map { it.readerWorkOverrides }.distinctUntilChanged()
    override suspend fun setReaderWorkOverride(override: crow.evilo.feature.reader.ReaderWorkOverride) {
        dataStore.updateData { it.copy(readerWorkOverrides = crow.evilo.feature.reader.ReaderWorkOverrideLimits.save(it.readerWorkOverrides, override)) }
    }
    override suspend fun clearReaderWorkOverride(work: crow.evilo.feature.reader.ReaderWorkKey) {
        dataStore.updateData { it.copy(readerWorkOverrides = it.readerWorkOverrides.filterNot { value -> value.work == work }) }
    }

    suspend fun replaceReaderWorkOverrides(overrides: List<crow.evilo.feature.reader.ReaderWorkOverride>) {
        val normalized = crow.evilo.feature.reader.ReaderWorkOverrideLimits.normalized(overrides)
        dataStore.updateData { it.copy(readerWorkOverrides = normalized) }
    }

    override val catalogDisplayPreferences = dataStore.data.map {
        CatalogDisplayPreferences(it.catalogDisplaySettings, it.catalogDisplayOverrides)
    }.distinctUntilChanged()

    override suspend fun updateCatalogDisplayPreferences(update: (CatalogDisplayPreferences) -> CatalogDisplayPreferences): CatalogDisplayPreferences {
        val saved = dataStore.updateData { current ->
            val next = update(CatalogDisplayPreferences(current.catalogDisplaySettings, current.catalogDisplayOverrides))
            require(validCatalogDisplayPreferences(next.global, next.overrides)) { "Invalid catalog display preferences." }
            current.copy(catalogDisplaySettings = next.global, catalogDisplayOverrides = next.overrides)
        }
        return CatalogDisplayPreferences(saved.catalogDisplaySettings, saved.catalogDisplayOverrides)
    }

    override val appearanceSettings = dataStore.data.map {
        AppearanceSettings(it.themeMode, it.themePreset, it.customThemeColors, it.pageTransition,
            it.motionPace, it.themeReveal, it.motion)
    }.distinctUntilChanged()

    override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings {
        val saved = dataStore.updateData { current ->
            val next = update(AppearanceSettings(current.themeMode, current.themePreset, current.customThemeColors,
                current.pageTransition, current.motionPace, current.themeReveal, current.motion))
            require(next.isValid()) { next.validationError() ?: "Invalid appearance settings." }
            current.copy(themeMode = next.mode, themePreset = next.preset, customThemeColors = next.customColors,
                pageTransition = next.pageTransition, motionPace = next.motionPace, themeReveal = next.themeReveal, motion = next.motion)
        }
        return AppearanceSettings(saved.themeMode, saved.themePreset, saved.customThemeColors, saved.pageTransition,
            saved.motionPace, saved.themeReveal, saved.motion)
    }

    override val searchHistories = dataStore.data.map { it.searchHistories }.distinctUntilChanged()

    override suspend fun updateSearchHistories(update: (List<SearchHistory>) -> List<SearchHistory>): List<SearchHistory> {
        val saved = dataStore.updateData { current ->
            current.copy(searchHistories = SearchHistoryLimits.normalized(update(current.searchHistories)))
        }
        return saved.searchHistories
    }

    override val readerSettings = dataStore.data.map { it.readerSettings }.distinctUntilChanged()

    override suspend fun setReaderSettings(settings: ReaderSettings) {
        dataStore.updateData { it.copy(readerSettings = settings.normalized()) }
    }

    /** Commit only the preference fields contained in a library backup. */
    internal suspend fun updateLibraryBackupPreferences(
        settings: ReaderSettings,
        updateOverrides: (List<ReaderWorkOverride>) -> List<ReaderWorkOverride>,
        updateHistories: (List<SearchHistory>) -> List<SearchHistory>,
        updateAppearance: (AppearanceSettings) -> AppearanceSettings = { it },
        updateImageSettings: (crow.evilo.feature.reader.ImageSettings) -> crow.evilo.feature.reader.ImageSettings = { it },
        updateCatalogDisplay: (CatalogDisplayPreferences) -> CatalogDisplayPreferences = { it },
    ) {
        dataStore.updateData { current ->
            val appearance = updateAppearance(AppearanceSettings(current.themeMode, current.themePreset,
                current.customThemeColors, current.pageTransition, current.motionPace, current.themeReveal, current.motion))
            require(appearance.isValid()) { appearance.validationError() ?: "Invalid appearance settings." }
            val imageSettings = updateImageSettings(current.imageSettings)
            require(imageSettings.isValid()) { "Invalid image settings." }
            val catalogDisplay = updateCatalogDisplay(
                CatalogDisplayPreferences(current.catalogDisplaySettings, current.catalogDisplayOverrides))
            require(validCatalogDisplayPreferences(catalogDisplay.global, catalogDisplay.overrides)) {
                catalogDisplay.global.validationError() ?: "Invalid catalog display preferences."
            }
            current.copy(
                readerSettings = settings.normalized(),
                readerWorkOverrides = updateOverrides(current.readerWorkOverrides),
                searchHistories = updateHistories(current.searchHistories),
                themeMode = appearance.mode,
                themePreset = appearance.preset,
                customThemeColors = appearance.customColors,
                pageTransition = appearance.pageTransition,
                motionPace = appearance.motionPace,
                themeReveal = appearance.themeReveal,
                motion = appearance.motion,
                imageSettings = imageSettings,
                catalogDisplaySettings = catalogDisplay.global,
                catalogDisplayOverrides = catalogDisplay.overrides,
            )
        }
    }

    private val locks = StoreLock()
    private val pluginLocks = mutableMapOf<String, Mutex>()
    val settings = dataStore.data.map {
        EviloSettings(it.selectedKind, it.showNsfw, it.mergeDuplicatePlugins, it.preferredInstallations,
            it.selectedFontId, it.downloadedFontDigests)
    }.distinctUntilChanged()

    suspend fun currentSettings(): EviloSettings = settings.first()

    /** Read all font fields from a single DataStore snapshot. */
    suspend fun currentFontPreferences(): EviloPreferences = dataStore.data.first()

    /** Commit the validated manifest, lock and detached signatures in one transaction. */
    suspend fun saveFontCatalog(manifest: String, lock: String, manifestSignature: String, lockSignature: String) {
        dataStore.updateData { current ->
            current.copy(fontManifest = manifest, fontLock = lock,
                fontManifestSignature = manifestSignature, fontLockSignature = lockSignature).also {
                require(validFontCache(it)) { "Invalid font cache metadata." }
            }
        }
    }

    suspend fun selectKind(kind: MediaKind) {
        dataStore.updateData { it.copy(selectedKind = kind) }
    }

    suspend fun setShowNsfw(show: Boolean) {
        dataStore.updateData { it.copy(showNsfw = show) }
    }

    suspend fun setMergeDuplicatePlugins(merge: Boolean) {
        dataStore.updateData { it.copy(mergeDuplicatePlugins = merge) }
    }

    suspend fun setPreferredInstallation(pluginId: String, key: String) {
        require(validPreferredInstallations(mapOf(pluginId to key))) { "Invalid preferred plugin installation." }
        dataStore.updateData { current ->
            val values = current.preferredInstallations + (pluginId to key)
            require(validPreferredInstallations(values)) { "Too many preferred plugin installations." }
            current.copy(preferredInstallations = values)
        }
    }

    suspend fun pinDefaultInstallations(values: Map<String, String>, installedPluginIds: Set<String>? = null) {
        require(validPreferredInstallations(values)) { "Invalid default plugin installations." }
        dataStore.updateData { current ->
            val next = values + current.preferredInstallations.filterKeys { installedPluginIds == null || it in installedPluginIds }
            require(validPreferredInstallations(next)) { "Too many preferred plugin installations." }
            current.copy(preferredInstallations = next)
        }
    }

    suspend fun retainPreferredInstallations(pluginIds: Set<String>) {
        dataStore.updateData { current ->
            current.copy(preferredInstallations = current.preferredInstallations.filterKeys { it in pluginIds })
        }
    }

    suspend fun selectFont(id: String, metadata: String = "") {
        require(validFontPreferences(id, emptyMap()) && metadata.length <= 32 * 1024) { "Invalid font selection." }
        dataStore.updateData { it.copy(selectedFontId = id, selectedFontMetadata = metadata) }
    }

    suspend fun recordDownloadedFont(id: String, digest: String, metadata: String = "") {
        dataStore.updateData { current ->
            val next = current.downloadedFontDigests + (id to digest)
            require(validFontPreferences(current.selectedFontId, next)) { "Invalid font digest." }
            current.copy(downloadedFontDigests = next,
                downloadedFontMetadata = current.downloadedFontMetadata + (id to metadata)).also {
                require(validFontCache(it)) { "Invalid downloaded font metadata." }
            }
        }
    }

    fun pluginSession(pluginId: String, storageKey: String = pluginId): PluginStorageSession =
        PluginStorageSession(pluginId, dataStore, mutex(storageKey), storageKey)

    suspend fun erasePluginData(pluginId: String) = mutex(pluginId).withLock {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            dataStore.updateData { current ->
                val previous = current.pluginValues[pluginId] ?: return@updateData current
                check(previous.revision < Long.MAX_VALUE) { "Plugin storage revision overflow." }
                current.copy(pluginValues = current.pluginValues + (pluginId to PluginValues(previous.revision + 1)))
            }
        }
        Unit
    }

    private fun mutex(pluginId: String): Mutex = locks.withLock {
        require(pluginId.isNotBlank()) { "A signed plugin ID is required for storage." }
        pluginLocks.getOrPut(pluginId) { Mutex() }
    }
}

/** Synchronous guest callbacks stage values; the enclosing host operation commits them asynchronously. */
class PluginStorageSession internal constructor(
    private val pluginId: String,
    private val dataStore: DataStore<EviloPreferences>,
    private val operations: Mutex,
    private val storageKey: String = pluginId,
) : KeyValueStore {
    private val namespace = "plugin.$pluginId"
    private val lock = StoreLock()
    private var active = false
    private var staged = MemoryKeyValueStore()

    suspend fun <T> transaction(shouldCommit: (T) -> Boolean = { true }, block: suspend () -> T): T = operations.withLock {
        val initial = dataStore.data.first().pluginValues[storageKey] ?: PluginValues()
        lock.withLock {
            check(!active) { "A plugin storage transaction is already active." }
            staged = MemoryKeyValueStore(mapOf(namespace to initial.entries))
            active = true
        }
        try {
            val result = block()
            currentCoroutineContext().ensureActive()
            if (!shouldCommit(result)) return@withLock result
            val entries = lock.withLock { staged.snapshot(namespace) }
            if (entries != initial.entries) {
                // Once commit starts, retain the operation mutex until DataStore acknowledges the write.
                withContext(NonCancellable) {
                    dataStore.updateData { current ->
                        val previous = current.pluginValues[storageKey] ?: PluginValues()
                        check(previous == initial) { "Plugin data changed in another app instance; retry the operation." }
                        check(previous.revision < Long.MAX_VALUE) { "Plugin storage revision overflow." }
                        current.copy(pluginValues = current.pluginValues + (storageKey to PluginValues(previous.revision + 1, entries)))
                    }
                }
            }
            result
        } finally {
            lock.withLock {
                active = false
                staged = MemoryKeyValueStore()
            }
        }
    }

    // Runtime disposal has no guest KV calls and must still run when DataStore cannot be read.
    internal suspend fun dispose(block: suspend () -> Unit) = operations.withLock { block() }

    override fun read(namespace: String, key: String): String? = access(namespace) { staged.read(namespace, key) }
    override fun write(namespace: String, key: String, value: String) = access(namespace) { staged.write(namespace, key, value) }
    override fun remove(namespace: String, key: String): Boolean = access(namespace) { staged.remove(namespace, key) }
    override fun keys(namespace: String, prefix: String): List<String> = access(namespace) { staged.keys(namespace, prefix) }
    override fun clear(namespace: String) = access(namespace) { staged.clear(namespace) }
    override fun updateNamespace(namespace: String, update: (Map<String, String>) -> Map<String, String>) =
        access(namespace) { staged.updateNamespace(namespace, update) }

    override fun edit(changes: List<StoreEdit>) = lock.withLock {
        changes.forEach { approve(it.namespace) }
        staged.edit(changes)
    }

    private fun <T> access(namespace: String, block: () -> T): T = lock.withLock {
        approve(namespace)
        block()
    }

    private fun approve(namespace: String) {
        check(active) { "Plugin storage is only available during a host operation." }
        require(namespace == this.namespace) { "A plugin cannot access another storage namespace." }
    }
}
