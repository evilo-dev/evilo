package crow.evilo.storage

import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.async.executeSQL
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.InstalledPlugin

@Entity(tableName = "catalog_sources")
data class CatalogSourceEntity(
    @PrimaryKey val id: String,
    val url: String,
    val allowHttp: Boolean,
    val enabled: Boolean,
)

@Entity(tableName = "catalog_cache")
data class CatalogCacheEntity(@PrimaryKey val sourceId: String, val catalogJson: String)

@Entity(tableName = "plugin_installations", primaryKeys = ["sourceId", "pluginId"], indices = [Index(value = ["pluginId"])])
data class PluginInstallationEntity(val sourceId: String, val pluginId: String, val versionCode: String, val installationJson: String)

@Entity(tableName = "plugin_update_floors")
data class PluginUpdateFloorEntity(@PrimaryKey val key: String, val versionCode: String)

@Entity(tableName = "plugin_data_deletions")
data class PluginDataDeletionEntity(@PrimaryKey val pluginId: String)

@Dao
abstract class RoomPluginCatalogStore : PluginCatalogStore {
    @Query("SELECT * FROM catalog_sources ORDER BY id")
    abstract suspend fun sources(): List<CatalogSourceEntity>

    @Query("SELECT * FROM catalog_cache")
    abstract suspend fun caches(): List<CatalogCacheEntity>

    @Query("SELECT * FROM plugin_installations ORDER BY sourceId, pluginId")
    abstract suspend fun installations(): List<PluginInstallationEntity>

    @Query("SELECT * FROM plugin_update_floors")
    abstract suspend fun floors(): List<PluginUpdateFloorEntity>

    @Query("SELECT * FROM plugin_data_deletions")
    abstract suspend fun dataDeletions(): List<PluginDataDeletionEntity>

    @Query("DELETE FROM catalog_sources")
    abstract suspend fun clearSources()

    @Query("DELETE FROM catalog_cache WHERE sourceId IN (:ids)")
    abstract suspend fun removeCaches(ids: List<String>)

    @Query("DELETE FROM plugin_installations")
    abstract suspend fun clearInstallations()

    @Query("DELETE FROM plugin_update_floors")
    abstract suspend fun clearFloors()

    @Query("DELETE FROM plugin_data_deletions WHERE pluginId IN (:ids)")
    abstract suspend fun finishDataDeletions(ids: List<String>)

    @Upsert
    abstract suspend fun saveSources(values: List<CatalogSourceEntity>)

    @Upsert
    abstract suspend fun saveCaches(values: List<CatalogCacheEntity>)

    @Upsert
    abstract suspend fun saveInstallations(values: List<PluginInstallationEntity>)

    @Upsert
    abstract suspend fun saveFloors(values: List<PluginUpdateFloorEntity>)

    @Upsert
    abstract suspend fun saveDataDeletions(values: List<PluginDataDeletionEntity>)

    @Transaction
    override suspend fun read(): CatalogRecords = CatalogRecords(
        subscriptions = sources().map { CatalogSubscription(it.id, it.url, it.allowHttp, it.enabled) },
        cachedCatalogs = caches().associate { it.sourceId to it.catalogJson },
        installed = installations().map { entity ->
            PluginJson.decodeFromString<InstalledPlugin>(entity.installationJson).also {
                require(it.sourceId == entity.sourceId && it.plugin.id == entity.pluginId && it.release.versionCode.toString() == entity.versionCode) {
                    "Stored plugin installation columns do not match their metadata."
                }
            }
        },
        updateFloors = floors().associate { it.key to it.versionCode.toLong() },
        pendingDataDeletes = dataDeletions().mapTo(mutableSetOf()) { it.pluginId },
    )

    @Transaction
    override suspend fun write(change: CatalogWrite) {
        change.subscriptions?.let { values ->
            clearSources()
            saveSources(values.map { CatalogSourceEntity(it.id, it.url, it.allowHttp, it.enabled) })
        }
        if (change.removeCachedCatalogs.isNotEmpty()) removeCaches(change.removeCachedCatalogs.toList())
        if (change.cachedCatalogs.isNotEmpty()) saveCaches(change.cachedCatalogs.map { CatalogCacheEntity(it.key, it.value) })
        change.installed?.let { values ->
            clearInstallations()
            // SQLite's Web driver transports numbers as doubles; preserve catalog Long values as decimal text.
            saveInstallations(values.map { PluginInstallationEntity(it.sourceId, it.plugin.id, it.release.versionCode.toString(), PluginJson.encodeToString(it)) })
        }
        change.updateFloors?.let { values ->
            clearFloors()
            saveFloors(values.map { PluginUpdateFloorEntity(it.key, it.value.toString()) })
        }
        if (change.pendingDataDeletes.isNotEmpty()) saveDataDeletions(change.pendingDataDeletes.map { PluginDataDeletionEntity(it) })
        if (change.completedDataDeletes.isNotEmpty()) finishDataDeletions(change.completedDataDeletes.toList())
    }
}

@Database(
    entities = [CatalogSourceEntity::class, CatalogCacheEntity::class, PluginInstallationEntity::class,
        PluginUpdateFloorEntity::class, PluginDataDeletionEntity::class, PluginManifestCacheEntity::class,
        MediaLibraryWorkEntity::class, MediaLibraryCoverEntity::class, MediaLibraryFavoriteEntity::class, MediaLibraryPositionEntity::class,
        MediaLibraryHistoryEntity::class, MediaLibraryChapterEntity::class, MediaLibraryStateEntity::class,
        MediaLibraryBookmarkEntity::class, MediaLibraryCategoryEntity::class,
        MediaLibraryFavoriteCategoryEntity::class, MediaLibraryReadingStatEntity::class,
        MediaLibraryChapterReadEntity::class,
        OfflineWorkEntity::class, OfflineChapterEntity::class, OfflineChapterPageEntity::class,
        OfflinePausedDownloadEntity::class],
    version = 9,
    exportSchema = true,
)
@ConstructedBy(EviloDatabaseConstructor::class)
abstract class EviloDatabase : RoomDatabase() {
    abstract fun catalogs(): RoomPluginCatalogStore
    abstract fun manifests(): RoomPluginManifestCache
    abstract fun library(): RoomMediaLibraryStore
    abstract fun downloads(): RoomOfflineDownloadStore

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("CREATE TABLE IF NOT EXISTS `plugin_manifest_cache` (`manifestSha256` TEXT NOT NULL, `bytes` BLOB NOT NULL, `sizeBytes` INTEGER NOT NULL, `lastUsedEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`manifestSha256`))")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_works` (`workKey` TEXT NOT NULL, `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL, `authorsJson` TEXT NOT NULL, `reopenUrl` TEXT,
                        `snapshotAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`workKey`))
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_favorites` (`workKey` TEXT NOT NULL,
                        `addedAtEpochMillis` INTEGER NOT NULL, `generation` INTEGER NOT NULL, `hasBaseline` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_favorites_addedAtEpochMillis_workKey`
                    ON `media_library_favorites` (`addedAtEpochMillis` DESC, `workKey` ASC)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_positions` (`workKey` TEXT NOT NULL, `chapterId` TEXT NOT NULL,
                        `textCharacter` INTEGER NOT NULL, `imageIndex` INTEGER, `scrollOffset` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`workKey`))
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_history` (`workKey` TEXT NOT NULL,
                        `readAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`workKey`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_history_readAtEpochMillis_workKey`
                    ON `media_library_history` (`readAtEpochMillis` DESC, `workKey` ASC)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_chapters` (`workKey` TEXT NOT NULL, `chapterId` TEXT NOT NULL,
                        `title` TEXT, `discoveredAtEpochMillis` INTEGER, PRIMARY KEY(`workKey`, `chapterId`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_chapters_discoveredAtEpochMillis_workKey_chapterId`
                    ON `media_library_chapters` (`discoveredAtEpochMillis` DESC, `workKey` ASC, `chapterId` ASC)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_state` (`key` TEXT NOT NULL, `value` INTEGER NOT NULL,
                        PRIMARY KEY(`key`))
                """)
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_bookmarks` (`workKey` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL, `chapterTitle` TEXT NOT NULL, `addedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`, `chapterId`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_bookmarks_addedAtEpochMillis_workKey_chapterId`
                    ON `media_library_bookmarks` (`addedAtEpochMillis` DESC, `workKey` ASC, `chapterId` ASC)
                """)
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("ALTER TABLE `media_library_positions` ADD COLUMN `videoPositionMs` INTEGER")
                connection.executeSQL("ALTER TABLE `media_library_positions` ADD COLUMN `videoDurationMs` INTEGER")
                connection.executeSQL("ALTER TABLE `media_library_positions` ADD COLUMN `videoCompleted` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL)
                """)
                connection.executeSQL("""
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_library_categories_name`
                    ON `media_library_categories` (`name`)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_favorite_categories` (
                        `workKey` TEXT NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`, `categoryId`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_favorite_categories_categoryId_workKey`
                    ON `media_library_favorite_categories` (`categoryId`, `workKey`)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_reading_stats` (
                        `day` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `durationMillis` INTEGER NOT NULL,
                        `chaptersCompleted` INTEGER NOT NULL,
                        `sessionsCount` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`day`, `kind`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_media_library_reading_stats_day_kind`
                    ON `media_library_reading_stats` (`day` DESC, `kind` ASC)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `offline_works` (
                        `workKey` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `pluginId` TEXT NOT NULL,
                        `pluginName` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `authorsJson` TEXT NOT NULL,
                        `coverBytes` BLOB,
                        `itemJson` TEXT NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`))
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `offline_chapters` (
                        `workKey` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `chapterJson` TEXT NOT NULL,
                        `textContent` TEXT,
                        `pageCount` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `downloadedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`, `chapterId`))
                """)
                connection.executeSQL("""
                    CREATE INDEX IF NOT EXISTS `index_offline_chapters_workKey_chapterIndex`
                    ON `offline_chapters` (`workKey`, `chapterIndex`)
                """)
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `offline_chapter_pages` (
                        `workKey` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `imageUrl` TEXT NOT NULL,
                        `bytes` BLOB NOT NULL,
                        PRIMARY KEY(`workKey`, `chapterId`, `pageIndex`))
                """)
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_chapter_reads` (
                        `workKey` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        PRIMARY KEY(`workKey`, `chapterId`))
                """)
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `offline_paused_downloads` (
                        `workKey` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `pluginName` TEXT NOT NULL,
                        `itemJson` TEXT NOT NULL,
                        `chapterJson` TEXT NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `completedPages` INTEGER NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        PRIMARY KEY(`workKey`, `chapterId`))
                """)
            }
        }

        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.executeSQL("ALTER TABLE `media_library_works` ADD COLUMN `pluginName` TEXT")
                connection.executeSQL("""
                    CREATE TABLE IF NOT EXISTS `media_library_covers` (
                        `workKey` TEXT NOT NULL PRIMARY KEY,
                        `bytes` BLOB NOT NULL,
                        `savedAt` INTEGER NOT NULL)
                """)
                // Existing offline covers stay in their original table. Do not duplicate BLOBs on upgrade.
                connection.executeSQL("""
                    UPDATE media_library_works SET pluginName = (
                        SELECT pluginName FROM offline_works WHERE offline_works.workKey = media_library_works.workKey
                    ) WHERE workKey IN (SELECT workKey FROM offline_works)
                """)
            }
        }

    }
}

@Suppress("KotlinNoActualForExpect")
expect object EviloDatabaseConstructor : RoomDatabaseConstructor<EviloDatabase> {
    override fun initialize(): EviloDatabase
}
