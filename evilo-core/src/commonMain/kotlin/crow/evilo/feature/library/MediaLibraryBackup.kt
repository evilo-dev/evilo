package crow.evilo.feature.library

import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import crow.evilo.appearance.currentPreset
import crow.evilo.feature.reader.CatalogCardTitleLayout
import crow.evilo.feature.reader.CatalogCoverPlaceholder
import crow.evilo.feature.reader.CatalogDisplayPreferences
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.CatalogLayout
import crow.evilo.feature.reader.DetailHeaderMode
import crow.evilo.feature.reader.ImageSettings
import crow.evilo.feature.reader.ImageSettingsStore
import crow.evilo.feature.reader.ReaderExperienceStore
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ReaderWorkOverride
import crow.evilo.feature.reader.ReaderWorkOverrideLimits
import crow.evilo.feature.reader.validCatalogDisplayInstallationKey
import crow.evilo.font.BackupFontRestoreOutcome
import crow.evilo.font.BackupFontRestorer
import crow.evilo.font.EviloFont
import crow.evilo.font.FontCatalog
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryLimits
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.isLibraryChapterReadTarget
import crow.evilo.storage.libraryNow
import crow.evilo.storage.storageKey
import kotlin.time.Clock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class BackupWorkKey(
    val sourceId: String,
    val pluginId: String,
    val kind: MediaKind,
    val mediaId: String,
    val publisherId: String,
) {
    fun toDomain(): MediaLibraryWorkKey = MediaLibraryWorkKey(sourceId, MediaId(pluginId, kind, mediaId), publisherId)

    companion object {
        fun from(key: MediaLibraryWorkKey) = BackupWorkKey(
            sourceId = key.sourceId,
            pluginId = key.mediaId.pluginId,
            kind = key.mediaId.kind,
            mediaId = key.mediaId.value,
            publisherId = key.publisherId,
        )
    }
}

@Serializable
data class BackupWorkSnapshot(
    val key: BackupWorkKey,
    val title: String,
    val authors: List<String> = emptyList(),
    val reopenUrl: String? = null,
    val pluginName: String? = null,
) {
    fun toDomain(): MediaLibraryWorkSnapshot = MediaLibraryWorkSnapshot(
        key = key.toDomain(),
        title = title,
        authors = authors,
        reopenReference = reopenUrl?.let { MediaLibraryReopenReference.parse(it) },
        pluginName = pluginName,
    )

    companion object {
        fun from(snapshot: MediaLibraryWorkSnapshot) = BackupWorkSnapshot(
            key = BackupWorkKey.from(snapshot.key),
            title = snapshot.title,
            authors = snapshot.authors,
            reopenUrl = snapshot.reopenReference?.value,
            pluginName = snapshot.pluginName,
        )
    }
}

@Serializable
data class BackupFavorite(
    val work: BackupWorkSnapshot,
    val addedAtEpochMillis: Long,
    val generation: Long = 1L,
    val categoryIds: List<Long> = emptyList(),
)

@Serializable
data class BackupCategory(
    val id: Long,
    val name: String,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long = 0L,
) {
    fun toDomain(): MediaLibraryCategory = MediaLibraryCategory(id, name.trim(), sortOrder, createdAtEpochMillis)

    companion object {
        fun from(category: MediaLibraryCategory) = BackupCategory(
            id = category.id,
            name = category.name,
            sortOrder = category.sortOrder,
            createdAtEpochMillis = category.createdAtEpochMillis,
        )
    }
}

@Serializable
data class BackupPosition(
    val key: BackupWorkKey,
    val chapterId: String,
    val textCharacter: Int = 0,
    val imageIndex: Int? = null,
    val offset: Int = 0,
    val updatedAtEpochMillis: Long,
    val videoPositionMs: Long? = null,
    val videoDurationMs: Long? = null,
    val videoCompleted: Boolean = false,
) {
    fun toDomain(): Pair<MediaLibraryWorkKey, MediaLibraryPosition> = key.toDomain() to MediaLibraryPosition(
        chapterId = chapterId,
        textCharacter = textCharacter,
        imageIndex = imageIndex,
        offset = offset,
        updatedAtEpochMillis = updatedAtEpochMillis,
        videoPositionMs = videoPositionMs,
        videoDurationMs = videoDurationMs,
        videoCompleted = videoCompleted,
    ).also { crow.evilo.storage.checkLibraryPosition(key.kind, it) }

    companion object {
        fun from(key: MediaLibraryWorkKey, position: MediaLibraryPosition) = BackupPosition(
            key = BackupWorkKey.from(key),
            chapterId = position.chapterId,
            textCharacter = position.textCharacter,
            imageIndex = position.imageIndex,
            offset = position.offset,
            updatedAtEpochMillis = position.updatedAtEpochMillis,
            videoPositionMs = position.videoPositionMs,
            videoDurationMs = position.videoDurationMs,
            videoCompleted = position.videoCompleted,
        )
    }
}

@Serializable
data class BackupHistoryEntry(
    val work: BackupWorkSnapshot,
    val readAtEpochMillis: Long,
    val position: BackupPosition,
)

@Serializable
data class BackupBookmark(
    val work: BackupWorkSnapshot,
    val chapterId: String,
    val chapterTitle: String = "",
    val addedAtEpochMillis: Long,
)

@Serializable
data class BackupChapterRead(
    val work: BackupWorkKey,
    val chapterId: String,
) {
    fun toDomain(): Pair<MediaLibraryWorkKey, String> {
        val key = work.toDomain()
        require(isLibraryChapterReadTarget(key, chapterId)) { "Invalid chapter read state." }
        return key to chapterId
    }

    companion object {
        fun from(key: MediaLibraryWorkKey, chapterId: String) = BackupChapterRead(
            work = BackupWorkKey.from(key),
            chapterId = chapterId,
        )
    }
}

@Serializable
data class BackupReadingStat(
    val day: String,
    val kind: MediaKind,
    val durationMillis: Long,
    val chaptersCompleted: Int = 0,
    val sessionsCount: Int = 0,
    val updatedAtEpochMillis: Long = 0L,
) {
    fun toDomain(): DailyReadingStat = DailyReadingStat(
        day = day,
        kind = kind,
        durationMillis = durationMillis,
        chaptersCompleted = chaptersCompleted,
        sessionsCount = sessionsCount,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )

    companion object {
        fun from(stat: DailyReadingStat) = BackupReadingStat(
            day = stat.day,
            kind = stat.kind,
            durationMillis = stat.durationMillis,
            chaptersCompleted = stat.chaptersCompleted,
            sessionsCount = stat.sessionsCount,
            updatedAtEpochMillis = stat.updatedAtEpochMillis,
        )
    }
}

@Serializable
data class BackupAppearanceSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val preset: ThemePreset = ThemePreset.MONOCHROME,
    val customColors: CustomThemeColors = CustomThemeColors(),
    val pageTransition: PageTransitionStyle = PageTransitionStyle.SLIDE_FADE,
    val motionPace: MotionPace = MotionPace.STANDARD,
    val themeReveal: Boolean = true,
    val motion: crow.evilo.appearance.MotionSettings = crow.evilo.appearance.MotionSettings(),
    val glass: crow.evilo.appearance.GlassStyle = crow.evilo.appearance.GlassStyle.SATIN,
    val chineseScript: crow.evilo.feature.reader.ChineseScript = crow.evilo.feature.reader.ChineseScript.ORIGINAL,
) {
    fun toDomain(): AppearanceSettings {
        require(customColors.isValid()) {
            "Invalid custom theme colors: primary, secondary, and tertiary must be RGB values between 0 and 16777215."
        }
        require(motion.isValid()) { motion.validationError() ?: "Invalid motion settings." }
        return AppearanceSettings(
            mode = mode,
            preset = preset.currentPreset(),
            customColors = customColors,
            pageTransition = pageTransition,
            motionPace = motionPace,
            themeReveal = themeReveal,
            motion = motion,
            glass = glass,
            chineseScript = chineseScript,
        )
    }

    companion object {
        fun from(settings: AppearanceSettings) = BackupAppearanceSettings(
            mode = settings.mode,
            preset = settings.preset.currentPreset(),
            customColors = settings.customColors,
            pageTransition = settings.pageTransition,
            motionPace = settings.motionPace,
            themeReveal = settings.themeReveal,
            motion = settings.motion,
            glass = settings.glass,
            chineseScript = settings.chineseScript,
        )
    }
}

@Serializable
data class BackupCatalogDisplaySettings(
    val layout: CatalogLayout = CatalogLayout.GRID,
    val columns: Int = 2,
    val preloadCovers: Int = 0,
    val detailHeaderMode: DetailHeaderMode = DetailHeaderMode.FULL_WIDTH,
    val cardTitleLayout: CatalogCardTitleLayout = CatalogCardTitleLayout.OVERLAY,
    val coverRadiusDp: Int = CatalogDisplaySettings.DefaultCoverRadiusDp,
    val detailScrollMode: crow.evilo.feature.reader.DetailScrollMode = crow.evilo.feature.reader.DetailScrollMode.PAGE,
    val titleWithCover: Boolean = false,
    val coverPlaceholder: CatalogCoverPlaceholder = CatalogCoverPlaceholder.SHIMMER,
    val coverColorRgb: Int = CatalogDisplaySettings.FollowTheme,
    val animateCover: Boolean = true,
) {
    fun toDomain(): CatalogDisplaySettings {
        val value = CatalogDisplaySettings(layout, columns, preloadCovers, detailHeaderMode, cardTitleLayout,
            coverRadiusDp, detailScrollMode, titleWithCover, coverPlaceholder, coverColorRgb, animateCover)
        require(value.isValid()) { value.validationError() ?: "Invalid catalog display settings." }
        return value
    }

    companion object {
        fun from(value: CatalogDisplaySettings) = BackupCatalogDisplaySettings(
            layout = value.layout,
            columns = value.columns,
            preloadCovers = value.preloadCovers,
            detailHeaderMode = value.detailHeaderMode,
            cardTitleLayout = value.cardTitleLayout,
            coverRadiusDp = value.coverRadiusDp,
            detailScrollMode = value.detailScrollMode,
            titleWithCover = value.titleWithCover,
            coverPlaceholder = value.coverPlaceholder,
            coverColorRgb = value.coverColorRgb,
            animateCover = value.animateCover,
        )
    }
}

@Serializable
data class BackupFontSelection(
    val id: String,
    val metadata: String = "",
) {
    /** Returns the decoded revision for downloaded fonts; null means the system font. */
    fun toDomain(): EviloFont? {
        require(FontCatalog.isValidFontId(id)) { "Invalid font selection ID: ${id.take(80)}." }
        if (id == FontCatalog.SYSTEM_ID) {
            require(metadata.isEmpty()) { "System font selection must not include downloaded font metadata." }
            return null
        }
        require(metadata.isNotEmpty()) { "Downloaded font selection is missing verification metadata." }
        require(metadata.length <= MAX_BACKUP_FONT_METADATA_CHARS) { "Font selection metadata exceeds its limit." }
        val font = FontCatalog.decodeStoredFont(metadata)
            ?: throw IllegalArgumentException("Invalid downloaded font selection metadata.")
        require(font.id == id) { "Font selection metadata does not match font ID ${id.take(64)}." }
        return font
    }
}

private const val MAX_BACKUP_FONT_METADATA_CHARS = 32 * 1024

@Serializable
data class BackupCatalogDisplayOverride(
    val installationKey: String,
    val settings: BackupCatalogDisplaySettings = BackupCatalogDisplaySettings(),
)

@Serializable
data class BackupCatalogDisplayPreferences(
    val global: BackupCatalogDisplaySettings = BackupCatalogDisplaySettings(),
    val overrides: List<BackupCatalogDisplayOverride> = emptyList(),
) {
    fun toDomain(): CatalogDisplayPreferences {
        require(overrides.size <= 256) { "Too many catalog display overrides: at most 256 are supported." }
        val keys = mutableSetOf<String>()
        val result = linkedMapOf<String, CatalogDisplaySettings>()
        for (entry in overrides) {
            require(validCatalogDisplayInstallationKey(entry.installationKey)) {
                "Invalid catalog display override key: ${entry.installationKey.take(80)}."
            }
            require(keys.add(entry.installationKey)) {
                "Duplicate catalog display override key: ${entry.installationKey.take(80)}."
            }
            result[entry.installationKey] = entry.settings.toDomain()
        }
        return CatalogDisplayPreferences(global.toDomain(), result)
    }

    companion object {
        fun from(value: CatalogDisplayPreferences) = BackupCatalogDisplayPreferences(
            global = BackupCatalogDisplaySettings.from(value.global),
            overrides = value.overrides.entries.sortedBy { it.key }.map { (key, settings) ->
                BackupCatalogDisplayOverride(key, BackupCatalogDisplaySettings.from(settings))
            },
        )
    }
}

@Serializable
data class EviloBackupDocument(
    val schemaVersion: Int,
    val exportedAtEpochMillis: Long,
    val works: List<BackupWorkSnapshot>,
    val categories: List<BackupCategory>,
    val favorites: List<BackupFavorite>,
    val positions: List<BackupPosition>,
    val history: List<BackupHistoryEntry>,
    val bookmarks: List<BackupBookmark>,
    val chapterReads: List<BackupChapterRead> = emptyList(),
    val readingStats: List<BackupReadingStat>,
    val readerSettings: ReaderSettings,
    val readerWorkOverrides: List<ReaderWorkOverride>,
    val searchHistories: List<SearchHistory>,
    val appearanceSettings: BackupAppearanceSettings? = null,
    val catalogDisplayPreferences: BackupCatalogDisplayPreferences? = null,
    val fontSelection: BackupFontSelection? = null,
    val imageSettings: ImageSettings? = null,
)

internal sealed interface BackupFontSelectionTarget {
    data object System : BackupFontSelectionTarget
    data class Downloaded(val font: EviloFont) : BackupFontSelectionTarget
}

class PreparedLibraryBackup internal constructor(
    internal val data: MediaLibraryExportData,
    internal val document: EviloBackupDocument,
    internal val appearanceSettings: AppearanceSettings? = null,
    internal val catalogDisplayPreferences: CatalogDisplayPreferences? = null,
    internal val fontSelection: BackupFontSelectionTarget? = null,
    internal val imageSettings: ImageSettings? = null,
) {
    val favorites = data.favorites.size
    val history = data.history.size
    val positions = data.positions.size
    val bookmarks = data.bookmarks.size
}

data class BackupRestoreSummary(
    val library: MediaLibraryImportResult,
    val readerSettingsRestored: Boolean,
    val workOverridesRestored: Int,
    val searchHistoriesRestored: Int,
    val fontRestore: BackupFontRestoreOutcome? = null,
)

const val CURRENT_BACKUP_SCHEMA_VERSION = 10
private const val MAX_BACKUP_JSON_BYTES = 32 * 1024 * 1024

class MediaLibraryBackupService(
    private val library: MediaLibraryStore,
    private val preferences: EviloPreferencesRepository,
    private val readerSettingsStore: ReaderSettingsStore,
    private val searchHistoryStore: SearchHistoryStore,
    private val clock: Clock = Clock.System,
    private val experienceStore: ReaderExperienceStore? = null,
    private val appearanceStore: AppearanceSettingsStore? = null,
    private val catalogDisplayStore: CatalogDisplaySettingsStore? = null,
    private val fontRestorer: BackupFontRestorer? = null,
    private val imageSettingsStore: ImageSettingsStore? = null,
) {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportJson(): String {
        val exported = experienceStore?.exportLibraryData() ?: library.exportLibraryData()
        val settings = preferences.readerSettings.first().normalized()
        val overrides = ReaderWorkOverrideLimits.normalized(preferences.readerWorkOverrides.first())
        val searchHistories = SearchHistoryLimits.normalized(preferences.searchHistories.first())
        val appearance = BackupAppearanceSettings.from(preferences.appearanceSettings.first())
        val catalogDisplay = BackupCatalogDisplayPreferences.from(preferences.catalogDisplayPreferences.first())
        val imageSettings = preferences.imageSettings.first()
        val fontPrefs = preferences.currentFontPreferences()
        val fontSelection = when {
            fontPrefs.selectedFontId == FontCatalog.SYSTEM_ID -> BackupFontSelection(FontCatalog.SYSTEM_ID)
            FontCatalog.decodeStoredFont(fontPrefs.selectedFontMetadata)?.id == fontPrefs.selectedFontId ->
                BackupFontSelection(fontPrefs.selectedFontId, fontPrefs.selectedFontMetadata)
            else -> null
        }
        val document = EviloBackupDocument(
            schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
            exportedAtEpochMillis = libraryNow(clock),
            works = exported.works.map(BackupWorkSnapshot::from),
            categories = exported.categories.map(BackupCategory::from),
            favorites = exported.favorites.map { fav ->
                BackupFavorite(
                    work = BackupWorkSnapshot.from(fav.work),
                    addedAtEpochMillis = fav.addedAtEpochMillis,
                    generation = fav.generation,
                    categoryIds = exported.favoriteCategories[fav.work.key].orEmpty().sorted(),
                )
            },
            positions = exported.positions.entries.map { (k, pos) -> BackupPosition.from(k, pos) },
            history = exported.history.map { entry ->
                BackupHistoryEntry(
                    work = BackupWorkSnapshot.from(entry.work),
                    readAtEpochMillis = entry.readAtEpochMillis,
                    position = BackupPosition.from(entry.work.key, entry.position),
                )
            },
            bookmarks = exported.bookmarks.map { bm ->
                BackupBookmark(
                    work = BackupWorkSnapshot.from(bm.work),
                    chapterId = bm.chapter.id,
                    chapterTitle = bm.chapter.title,
                    addedAtEpochMillis = bm.addedAtEpochMillis,
                )
            },
            chapterReads = exported.chapterReads.entries
                .sortedBy { it.key.storageKey() }
                .flatMap { (key, chapterIds) ->
                    chapterIds.sorted().map { chapterId -> BackupChapterRead.from(key, chapterId) }
                },
            readingStats = exported.readingStats.map(BackupReadingStat::from),
            readerSettings = settings,
            readerWorkOverrides = overrides,
            searchHistories = searchHistories,
            appearanceSettings = appearance,
            catalogDisplayPreferences = catalogDisplay,
            fontSelection = fontSelection,
            imageSettings = imageSettings,
        )
        return json.encodeToString(EviloBackupDocument.serializer(), document)
    }

    suspend fun importJson(rawJson: String, mode: BackupRestoreMode): BackupRestoreSummary =
        restore(prepareImport(rawJson), mode)

    fun prepareImport(rawJson: String): PreparedLibraryBackup {
        require(rawJson.encodeToByteArray().size <= MAX_BACKUP_JSON_BYTES) {
            "Backup file exceeds the 32 MiB limit."
        }
        val document = try {
            json.decodeFromString(EviloBackupDocument.serializer(), rawJson)
        } catch (failure: SerializationException) {
            throw IllegalArgumentException(
                "Invalid backup JSON: ${failure.message?.take(300) ?: "malformed content."}",
                failure,
            )
        }
        require(document.schemaVersion in 1..CURRENT_BACKUP_SCHEMA_VERSION) {
            "Unsupported backup schema version: ${document.schemaVersion}."
        }
        require(document.readerWorkOverrides.all { override ->
            (override.textLineHeightPercent == null || override.textLineHeightPercent in 120..200) &&
                (override.pageGapDp == null || override.pageGapDp in 0..32)
        }) { "Invalid work-local reading appearance: line height must be 120–200% and page spacing 0–32 dp." }
        require(mediaLibraryEpochMillis(document.exportedAtEpochMillis)) {
            "Invalid backup export timestamp."
        }
        val appearanceSettings = document.appearanceSettings?.toDomain()
        val catalogDisplayPreferences = document.catalogDisplayPreferences?.toDomain()
        val imageSettings = document.imageSettings?.also { settings ->
            require(settings.isValid()) {
                "Invalid image settings: readerPrefetchPages must be 0, 2, or 4 and memoryCacheMiB must be 16, 32, or 64."
            }
        }
        val fontSelection = document.fontSelection?.let { selection ->
            val revision = selection.toDomain()
            if (revision == null) BackupFontSelectionTarget.System else BackupFontSelectionTarget.Downloaded(revision)
        }

        val works = document.works.map { it.toDomain() }
        val categories = document.categories.map { it.toDomain() }
        val categoryIds = categories.mapTo(mutableSetOf()) { it.id }
        require(categoryIds.size == categories.size) { "Duplicate category." }
        val favoriteCategories = mutableMapOf<MediaLibraryWorkKey, Set<Long>>()
        val favorites = document.favorites.map { fav ->
            val work = fav.work.toDomain()
            require(mediaLibraryEpochMillis(fav.addedAtEpochMillis)) { "Invalid favorite timestamp." }
            if (fav.categoryIds.isNotEmpty()) {
                require(fav.categoryIds.all { it in categoryIds }) { "Unknown favorite category." }
                favoriteCategories[work.key] = fav.categoryIds.toSet()
            }
            MediaLibraryFavorite(work, fav.addedAtEpochMillis, fav.generation.coerceAtLeast(1L))
        }
        val positions = document.positions.associate { it.toDomain() }
        val history = document.history.map { entry ->
            val work = entry.work.toDomain()
            val (posKey, pos) = entry.position.toDomain()
            require(posKey == work.key) { "History work key does not match its position." }
            require(mediaLibraryEpochMillis(entry.readAtEpochMillis)) { "Invalid history timestamp." }
            MediaLibraryHistoryEntry(work, entry.readAtEpochMillis, pos)
        }
        val bookmarks = document.bookmarks.map { bm ->
            require(mediaLibraryEpochMillis(bm.addedAtEpochMillis)) { "Invalid bookmark timestamp." }
            MediaLibraryBookmark(
                work = bm.work.toDomain(),
                chapter = MediaLibraryChapter(bm.chapterId, bm.chapterTitle),
                addedAtEpochMillis = bm.addedAtEpochMillis,
            )
        }
        val chapterReads = document.chapterReads.map { it.toDomain() }
        val chapterReadsByWork = chapterReads.groupBy({ it.first }, { it.second })
            .mapValues { (_, ids) -> ids.toSet() }
        val stats = document.readingStats.map { it.toDomain() }

        require(positions.size == document.positions.size) { "Duplicate reading position." }
        require(chapterReads.distinct().size == chapterReads.size) { "Duplicate chapter read state." }
        require(works.distinctBy { it.key }.size == works.size) { "Duplicate work." }
        require(favorites.distinctBy { it.work.key }.size == favorites.size) { "Duplicate favorite." }
        require(stats.distinctBy { it.day to it.kind }.size == stats.size) { "Duplicate reading statistic." }
        return PreparedLibraryBackup(
            MediaLibraryExportData(
                works = works,
                favorites = favorites,
                categories = categories,
                favoriteCategories = favoriteCategories,
                positions = positions,
                history = history,
                bookmarks = bookmarks,
                chapterReads = chapterReadsByWork,
                readingStats = stats,
            ),
            document,
            appearanceSettings,
            catalogDisplayPreferences,
            fontSelection,
            imageSettings,
        )
    }

    /** Finish an accepted restore before propagating caller cancellation. */
    suspend fun restore(prepared: PreparedLibraryBackup, mode: BackupRestoreMode): BackupRestoreSummary {
        val document = prepared.document
        val validSettings = document.readerSettings.normalized()
        val validOverrides = ReaderWorkOverrideLimits.normalized(document.readerWorkOverrides)
        val validHistories = SearchHistoryLimits.normalized(document.searchHistories)
        val validAppearance = prepared.appearanceSettings
        val validCatalogDisplay = prepared.catalogDisplayPreferences
        val validFontSelection = prepared.fontSelection
        val validImageSettings = prepared.imageSettings
        currentCoroutineContext().ensureActive()
        val summary = withContext(NonCancellable) {
            val importResult = if (mode == BackupRestoreMode.REPLACE && experienceStore != null) {
                experienceStore.withLibraryReplacement(timestamp = { libraryNow(clock) }) {
                    library.importLibraryData(prepared.data, mode)
                }
            } else library.importLibraryData(prepared.data, mode)
            preferences.updateLibraryBackupPreferences(
                validSettings,
                updateOverrides = { current ->
                    when {
                        mode == BackupRestoreMode.REPLACE -> validOverrides
                        validOverrides.isEmpty() -> current
                        else -> ReaderWorkOverrideLimits.normalized((validOverrides + current).distinctBy { it.work })
                    }
                },
                updateHistories = { existing ->
                    when {
                        mode == BackupRestoreMode.REPLACE -> validHistories
                        validHistories.isEmpty() -> existing
                        else -> {
                            val byScope = existing.associateBy { it.scope }.toMutableMap()
                            for (incoming in validHistories) {
                                val current = byScope[incoming.scope]?.queries.orEmpty()
                                val merged = (current + incoming.queries).distinctBy { it.lowercase() }
                                    .take(SearchHistoryLimits.QUERIES_PER_SCOPE)
                                byScope[incoming.scope] = SearchHistory(incoming.scope, merged)
                            }
                            SearchHistoryLimits.normalized(byScope.values.toList())
                        }
                    }
                },
                updateAppearance = { current -> validAppearance ?: current },
                updateImageSettings = { current -> validImageSettings ?: current },
                updateCatalogDisplay = { current ->
                    when {
                        validCatalogDisplay == null -> current
                        mode == BackupRestoreMode.REPLACE -> validCatalogDisplay
                        else -> CatalogDisplayPreferences(
                            global = validCatalogDisplay.global,
                            overrides = validCatalogDisplay.overrides + current.overrides.filterKeys {
                                it !in validCatalogDisplay.overrides
                            },
                        )
                    }
                },
            )
            val fontRestore = when (validFontSelection) {
                null -> null
                BackupFontSelectionTarget.System -> restoreFontSelection(FontCatalog.SYSTEM_ID, "")
                is BackupFontSelectionTarget.Downloaded ->
                    restoreFontSelection(validFontSelection.font.id, FontCatalog.encodeStoredFont(validFontSelection.font))
            }
            // Await one reload after all preference fields commit; dispatch would be
            // ignored during another settings write or return before state catches up.
            readerSettingsStore.initialize()
            if (mode == BackupRestoreMode.REPLACE || validHistories.isNotEmpty()) searchHistoryStore.initialize()
            if (validAppearance != null) appearanceStore?.initialize()
            if (validImageSettings != null) imageSettingsStore?.initialize()
            if (validCatalogDisplay != null) catalogDisplayStore?.initialize()
            BackupRestoreSummary(
                library = importResult,
                readerSettingsRestored = true,
                workOverridesRestored = validOverrides.size,
                searchHistoriesRestored = validHistories.size,
                fontRestore = fontRestore,
            )
        }
        currentCoroutineContext().ensureActive()
        return summary
    }

    private suspend fun restoreFontSelection(id: String, metadata: String): BackupFontRestoreOutcome {
        fontRestorer?.let { return it.restoreBackupFont(id, metadata) }
        if (id != FontCatalog.SYSTEM_ID) return BackupFontRestoreOutcome.NOT_INSTALLED
        val current = preferences.currentFontPreferences()
        if (current.selectedFontId != FontCatalog.SYSTEM_ID || current.selectedFontMetadata.isNotEmpty()) {
            preferences.selectFont(FontCatalog.SYSTEM_ID, "")
        }
        return BackupFontRestoreOutcome.RESTORED
    }
}
