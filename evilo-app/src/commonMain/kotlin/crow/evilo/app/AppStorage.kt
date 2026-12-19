package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Storage
import androidx.datastore.core.okio.OkioSerializer
import crow.evilo.architecture.closeResources
import crow.evilo.storage.EviloDatabase
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.storage.MemoryPluginManifestCache
import crow.evilo.storage.PluginCatalogStore
import crow.evilo.storage.PluginManifestCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource

internal fun interface AppStorageFactory {
    suspend fun create(scope: CoroutineScope): AppStorage
}

@Composable
internal expect fun rememberAppStorageFactory(): AppStorageFactory

internal class AppStorage(
    val preferences: DataStore<EviloPreferences>,
    val catalogs: PluginCatalogStore,
    val manifests: PluginManifestCache,
    private val lifetime: Job? = null,
    private val closeBackend: suspend () -> Unit = {},
    val fonts: crow.evilo.font.FontFiles = PreviewFontFiles(),
    val mediaLibrary: crow.evilo.feature.library.MediaLibraryStore = crow.evilo.storage.MemoryMediaLibraryStore(),
    val offlineDownloads: crow.evilo.feature.downloads.OfflineDownloadStore = crow.evilo.storage.MemoryOfflineDownloadStore(),
) {
    private val closeOperations = Mutex()
    private var closed = false

    suspend fun close() = withContext(NonCancellable) {
        closeOperations.withLock {
            if (!closed) {
                closed = true
                closeResources({ lifetime?.cancelAndJoin() }, { closeBackend() })
            }
        }
    }

    companion object {
        fun preview() = AppStorage(MemoryDataStore(EviloPreferencesCodec.fresh()), MemoryPluginCatalogStore(), MemoryPluginManifestCache())
    }
}

internal suspend fun createAppStorage(
    storage: Storage<EviloPreferences>,
    database: EviloDatabase,
    parentScope: CoroutineScope,
    access: Mutex? = null,
    fonts: crow.evilo.font.FontFiles = PreviewFontFiles(),
    afterDatabaseClose: suspend () -> Unit = {},
): AppStorage {
    val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    var acquired = false
    try {
        // Activity recreation can mount the replacement before the old composition finishes closing.
        access?.lock()
        acquired = access != null
        val preferences = DataStoreFactory.create(storage = storage, scope = CoroutineScope(Dispatchers.Default + lifetime))
        return AppStorage(preferences, database.catalogs(), database.manifests(), lifetime, closeBackend = {
            closeResources({ database.close() }, { afterDatabaseClose() }, { if (acquired) access?.unlock() })
        }, fonts = fonts, mediaLibrary = database.library(), offlineDownloads = database.downloads())
    } catch (failure: Throwable) {
        try { closeResources({ lifetime.cancelAndJoin() }, { database.close() }, { afterDatabaseClose() },
            { if (acquired) access?.unlock() }) }
        catch (closeFailure: Throwable) { if (failure !== closeFailure) failure.addSuppressed(closeFailure) }
        throw failure
    }
}

internal object EviloPreferencesSerializer : OkioSerializer<EviloPreferences> {
    override val defaultValue = EviloPreferencesCodec.fresh()

    override suspend fun readFrom(source: BufferedSource): EviloPreferences {
        val buffer = Buffer()
        while (buffer.size <= EviloPreferencesCodec.MAX_BYTES) {
            val count = source.read(buffer, minOf(8192L, EviloPreferencesCodec.MAX_BYTES + 1L - buffer.size))
            if (count == -1L) break
        }
        return EviloPreferencesCodec.decode(buffer.readByteArray())
    }

    override suspend fun writeTo(t: EviloPreferences, sink: BufferedSink) {
        sink.write(EviloPreferencesCodec.encode(t))
    }
}
