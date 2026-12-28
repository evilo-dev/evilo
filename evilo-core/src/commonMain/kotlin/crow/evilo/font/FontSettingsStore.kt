package crow.evilo.font

import crow.evilo.architecture.MviStore
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.storage.EviloPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.toByteString

data class FontSettingsState(
    val catalog: List<EviloFont> = FontCatalog.fonts,
    val releaseUrl: String = FontCatalog.RELEASE_URL,
    val initialized: Boolean = false,
    val selectedId: String = FontCatalog.SYSTEM_ID,
    val selectedFont: EviloFont = FontCatalog.find(FontCatalog.SYSTEM_ID)!!,
    /** Verified downloaded revisions; an older usable revision can have an update available. */
    val readyFonts: Map<String, EviloFont> = emptyMap(),
    val readyIds: Set<String> = setOf(FontCatalog.SYSTEM_ID),
    val updateIds: Set<String> = emptySet(),
    val unavailableIds: Set<String> = emptySet(),
    val refreshing: Boolean = false,
    val catalogError: String? = null,
    val catalogDownloadFailure: crow.evilo.network.ktor.FontDownloadException? = null,
    val downloadFailures: Map<String, crow.evilo.network.ktor.FontDownloadException> = emptyMap(),
    val catalogSource: FontCatalogSource = FontCatalogSource.BUNDLED,
    val downloadingId: String? = null,
    val progress: Float = 0f,
    val applyingId: String? = null,
    val errors: Map<String, String> = emptyMap(),
    val storageError: String? = null,
)

enum class FontCatalogSource { BUNDLED, CACHED, REMOTE }

sealed interface FontSettingsIntent {
    data object Refresh : FontSettingsIntent
    data class Download(val id: String) : FontSettingsIntent
    data class CancelDownload(val id: String) : FontSettingsIntent
    data class Apply(val id: String) : FontSettingsIntent
}

/** Environment-owned catalog and one bounded download. Neither refresh nor download applies a font. */
class FontSettingsStore(
    private val preferences: EviloPreferencesRepository,
    private val files: FontFiles,
    private val loader: FontLoader,
    private val transport: BoundedHttpTransport,
    parentScope: CoroutineScope,
    private val initialCatalog: FontCatalog.Snapshot = FontCatalog.bundled,
    private val verifyCatalogSignature: (String, ByteArray, String) -> Boolean = FontCatalog::verifySignature,
) : MviStore<FontSettingsState, FontSettingsIntent>, BackupFontRestorer {
    private val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + lifetime)
    private val mutable = MutableStateFlow(FontSettingsState(catalog = initialCatalog.fonts, releaseUrl = initialCatalog.releaseUrl))
    override val state = mutable.asStateFlow()
    private val operations = Mutex()
    private var catalog = initialCatalog
    private var download: Job? = null
    private var downloadId: String? = null
    private var catalogSync: Job? = null

    suspend fun initialize() = operations.withLock {
        try {
            val saved = preferences.currentFontPreferences()
            if (saved.fontManifest.isNotEmpty() || saved.fontLock.isNotEmpty()) {
                val verified = verifyCatalogSignature("fonts.json", saved.fontManifest.encodeToByteArray(), saved.fontManifestSignature) &&
                    verifyCatalogSignature("fonts.lock.json", saved.fontLock.encodeToByteArray(), saved.fontLockSignature)
                val cached = if (verified) FontCatalog.parseManifest(saved.fontManifest, saved.fontLock) else null
                if (cached != null) {
                    catalog = cached
                    mutable.update { it.copy(catalogSource = FontCatalogSource.CACHED) }
                } else mutable.update { it.copy(catalogError = "The cached font catalog is invalid or lacks valid repository signatures. Using the bundled catalog.") }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { mutable.update { it.copy(storageError = detail(failure)) } }
        restore()
    }

    /** Coalesce startup, page entry and explicit refresh rather than queueing network requests. */
    fun startCatalogSync() {
        if (!lifetime.isActive || catalogSync?.isActive == true) return
        catalogSync = scope.launch { syncCatalog() }
    }

    private suspend fun syncCatalog() {
        mutable.update { it.copy(refreshing = true, catalogError = null, catalogDownloadFailure = null) }
        try {
            val documents = withTimeout(60_000) {
                suspend fun get(url: String, limit: Int) = transport.download(url, limit, FontCatalog::approvesManifestUrl,
                    operation = when (url) {
                        FontCatalog.MANIFEST_URL -> crow.evilo.network.ktor.FontDownloadOperation.MANIFEST
                        FontCatalog.LOCK_URL -> crow.evilo.network.ktor.FontDownloadOperation.LOCK
                        FontCatalog.MANIFEST_SIGNATURE_URL -> crow.evilo.network.ktor.FontDownloadOperation.MANIFEST_SIGNATURE
                        else -> crow.evilo.network.ktor.FontDownloadOperation.LOCK_SIGNATURE
                    }) { }
                val manifest = get(FontCatalog.MANIFEST_URL, FontCatalog.MAX_MANIFEST_BYTES)
                val manifestSignature = get(FontCatalog.MANIFEST_SIGNATURE_URL, FontCatalog.MAX_SIGNATURE_BYTES).decodeToString(throwOnInvalidSequence = true)
                check(verifyCatalogSignature("fonts.json", manifest, manifestSignature)) { "Font manifest signature verification failed." }
                val lock = get(FontCatalog.LOCK_URL, FontCatalog.MAX_LOCK_BYTES)
                val lockSignature = get(FontCatalog.LOCK_SIGNATURE_URL, FontCatalog.MAX_SIGNATURE_BYTES).decodeToString(throwOnInvalidSequence = true)
                check(verifyCatalogSignature("fonts.lock.json", lock, lockSignature)) { "Font lock signature verification failed." }
                listOf(manifest.decodeToString(throwOnInvalidSequence = true), lock.decodeToString(throwOnInvalidSequence = true), manifestSignature, lockSignature)
            }
            val next = FontCatalog.parseManifest(documents[0], documents[1])
                ?: error("The font manifest and lock do not form a supported catalog. Retry after the repository finishes publishing.")
            operations.withLock {
                currentCoroutineContext().ensureActive()
                // The visible catalog changes only after the complete pair was durably committed.
                withContext(NonCancellable) {
                    preferences.saveFontCatalog(documents[0], documents[1], documents[2], documents[3])
                    catalog = next
                    mutable.update { it.copy(catalogSource = FontCatalogSource.REMOTE) }
                    restore()
                }
            }
        } catch (_: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            mutable.update { it.copy(catalogError = "Font catalog refresh timed out after 60 seconds. The previous catalog is retained.") }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { mutable.update { it.copy(catalogError = detail(failure),
            catalogDownloadFailure = failure as? crow.evilo.network.ktor.FontDownloadException) } }
        finally { mutable.update { it.copy(refreshing = false) } }
    }

    private suspend fun restore() {
        try {
            val saved = preferences.currentFontPreferences()
            val ready = mutableMapOf<String, EviloFont>()
            val failures = mutable.value.errors.toMutableMap()
            // Legacy unsigned caches may describe already downloaded bytes, never the visible remote catalog.
            // Their metadata is usable only when the file still matches the previously recorded digest.
            val historical = FontCatalog.parseManifest(saved.fontManifest, saved.fontLock)?.fonts.orEmpty()
            val candidates = saved.downloadedFontDigests.mapNotNull { (id, digest) ->
                val metadata = FontCatalog.decodeStoredFont(saved.downloadedFontMetadata[id].orEmpty())
                val font = metadata?.takeIf { it.id == id && it.sha256 == digest }
                    ?: (mutable.value.readyFonts.values + historical + FontCatalog.fonts + catalog.fonts)
                        .firstOrNull { it.id == id && it.sha256 == digest }
                if (font == null) failures[id] = "The downloaded revision has no matching metadata. Download the current font again."
                font
            }
            for (font in candidates) {
                try {
                    val bytes = files.read(font) ?: error("Downloaded font file is missing. Download it again.")
                    check(bytes.toByteString().sha256().hex() == saved.downloadedFontDigests[font.id]) {
                        "Downloaded font file changed. Download it again."
                    }
                    verify(font, bytes)
                    loader.prepare(font, bytes)
                    ready[font.id] = font
                    failures.remove(font.id)
                    if (saved.downloadedFontMetadata[font.id].isNullOrEmpty()) {
                        preferences.recordDownloadedFont(font.id, font.sha256, FontCatalog.encodeStoredFont(font))
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { failures[font.id] = detail(failure) }
            }
            var selected = FontCatalog.find(FontCatalog.SYSTEM_ID)!!
            if (saved.selectedFontId != FontCatalog.SYSTEM_ID) {
                val pinned = FontCatalog.decodeStoredFont(saved.selectedFontMetadata)?.takeIf { it.id == saved.selectedFontId }
                    ?: ready[saved.selectedFontId]
                if (pinned != null) {
                    try {
                        // The applied revision can differ from the latest downloaded revision of the same ID.
                        if (ready[pinned.id]?.let { FontCatalog.sameRevision(it, pinned) } != true) {
                            val bytes = files.read(pinned) ?: error("Applied font file is missing. Download it again.")
                            verify(pinned, bytes)
                            loader.prepare(pinned, bytes)
                        }
                        loader.activate(pinned)
                        selected = pinned
                        if (ready[pinned.id] == null) ready[pinned.id] = pinned
                        if (saved.selectedFontMetadata.isEmpty()) preferences.selectFont(pinned.id, FontCatalog.encodeStoredFont(pinned))
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { failures[pinned.id] = detail(failure) }
                }
            }
            // Removed entries remain usable and visible, but cannot initiate a repository download.
            val retained = (ready.values + listOf(selected)).filter { font -> catalog.fonts.none { it.id == font.id } }.distinctBy { it.id }
            val visible = catalog.fonts + retained
            val updates = catalog.fonts.filter { current -> ready[current.id]?.let { !FontCatalog.sameRevision(it, current) } == true }.map { it.id }.toSet()
            mutable.update { it.copy(catalog = visible, releaseUrl = catalog.releaseUrl, initialized = true,
                selectedId = selected.id, selectedFont = selected, readyFonts = ready,
                readyIds = ready.keys + FontCatalog.SYSTEM_ID, updateIds = updates,
                unavailableIds = retained.map { font -> font.id }.toSet(), errors = failures, storageError = null) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { mutable.update { it.copy(initialized = true, storageError = detail(failure)) } }
    }

    /**
     * Apply a backup-selected font only when this device already holds the exact verified revision.
     * Missing or mismatched revisions keep the current font, preferences and files untouched.
     */
    override suspend fun restoreBackupFont(id: String, metadata: String): BackupFontRestoreOutcome = operations.withLock {
        try {
            currentCoroutineContext().ensureActive()
            val font: EviloFont
            val storedMetadata: String
            if (id == FontCatalog.SYSTEM_ID) {
                if (metadata.isNotEmpty()) return@withLock BackupFontRestoreOutcome.FAILED
                font = FontCatalog.find(FontCatalog.SYSTEM_ID)!!
                storedMetadata = ""
            } else {
                val pinned = FontCatalog.decodeStoredFont(metadata)?.takeIf { it.id == id }
                    ?: return@withLock BackupFontRestoreOutcome.FAILED
                val ready = mutable.value.readyFonts[id] ?: return@withLock BackupFontRestoreOutcome.NOT_INSTALLED
                if (!FontCatalog.sameRevision(ready, pinned)) return@withLock BackupFontRestoreOutcome.VERSION_MISMATCH
                font = ready
                storedMetadata = FontCatalog.encodeStoredFont(ready)
            }
            val current = preferences.currentFontPreferences()
            withContext(NonCancellable) {
                if (current.selectedFontId != font.id || current.selectedFontMetadata != storedMetadata) {
                    preferences.selectFont(font.id, storedMetadata)
                }
                loader.activate(font)
                mutable.update { it.copy(selectedId = font.id, selectedFont = font,
                    errors = it.errors - font.id, storageError = null) }
            }
            BackupFontRestoreOutcome.RESTORED
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            mutable.update { it.copy(errors = it.errors + (id to detail(failure))) }
            BackupFontRestoreOutcome.FAILED
        }
    }

    override fun dispatch(intent: FontSettingsIntent) {
        if (!lifetime.isActive) return
        when (intent) {
            FontSettingsIntent.Refresh -> {
                scope.launch { operations.withLock { restore() } }
                startCatalogSync()
            }
            is FontSettingsIntent.CancelDownload -> if (downloadId == intent.id) download?.cancel()
            is FontSettingsIntent.Apply -> scope.launch {
                operations.withLock {
                    val font = if (intent.id == FontCatalog.SYSTEM_ID) FontCatalog.find(intent.id) else mutable.value.readyFonts[intent.id]
                    if (font == null) return@withLock
                    mutable.update { it.copy(applyingId = font.id) }
                    try {
                        currentCoroutineContext().ensureActive()
                        withContext(NonCancellable) {
                            preferences.selectFont(font.id, if (font.isSystem) "" else FontCatalog.encodeStoredFont(font))
                            loader.activate(font)
                            mutable.update { it.copy(selectedId = font.id, selectedFont = font, errors = it.errors - font.id, storageError = null) }
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { mutable.update { it.copy(errors = it.errors + (font.id to detail(failure))) } }
                    finally { mutable.update { it.copy(applyingId = null) } }
                }
            }
            is FontSettingsIntent.Download -> startDownload(intent.id)
        }
    }

    private fun startDownload(id: String) {
        // Freeze the primary file, URLs, size, weight and digest before any suspension.
        val font = mutable.value.catalog.firstOrNull { it.id == id } ?: return
        if (font.isSystem || id in mutable.value.unavailableIds || download != null ||
            (id in mutable.value.readyIds && id !in mutable.value.updateIds)) return
        if (font.downloadUrls.isEmpty() || !FontCatalog.validStoredFont(font)) return
        downloadId = id
        mutable.update { it.copy(downloadingId = id, progress = 0f, downloadFailures = it.downloadFailures - id) }
        download = scope.launch(start = CoroutineStart.LAZY) {
            var stage = "download"
            try {
                // A previous attempt may have saved the complete revision before DataStore
                // rejected its metadata. Retry that commit without requiring another transfer.
                var bytes: ByteArray? = try {
                    files.read(font)?.also { verify(font, it) }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
                val savedFile = bytes != null
                var lastFailure: Exception? = null
                for (url in if (savedFile) emptyList() else font.downloadUrls) {
                    mutable.update { it.copy(progress = 0f) }
                    try {
                        val response = withTimeout(120_000) {
                            transport.download(url, FontCatalog.MAX_FONT_BYTES, { candidate -> FontCatalog.approvesAssetTransport(candidate) }) { received ->
                                mutable.update { it.copy(progress = (received.toFloat() / font.size).coerceIn(0f, 1f)) }
                            }
                        }
                        // Invalid bytes from one mirror must not suppress subsequent mirrors.
                        verify(font, response)
                        bytes = response
                        break
                    } catch (_: TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        // The whole mirror deadline does not identify a particular redirect hop.
                        lastFailure = IllegalStateException("Font mirror download timed out after 120 seconds. Retry; the previous font is retained.")
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { lastFailure = failure }
                }
                val data = bytes ?: throw (lastFailure ?: IllegalStateException("No mirror could download the font."))
                stage = "platform decode"
                loader.prepare(font, data)
                currentCoroutineContext().ensureActive()
                operations.withLock {
                    withContext(NonCancellable) {
                        // Revision-specific files preserve the applied bytes even if metadata commit fails.
                        stage = "file write"
                        if (!savedFile) files.write(font, data)
                        stage = "preferences commit"
                        preferences.recordDownloadedFont(font.id, font.sha256, FontCatalog.encodeStoredFont(font))
                        val current = catalog.fonts.firstOrNull { it.id == font.id }
                        mutable.update { it.copy(readyFonts = it.readyFonts + (font.id to font), readyIds = it.readyIds + font.id,
                            catalog = if (it.catalog.none { entry -> entry.id == font.id }) it.catalog + font else it.catalog,
                            unavailableIds = if (current == null) it.unavailableIds + font.id else it.unavailableIds - font.id,
                            updateIds = if (current != null && !FontCatalog.sameRevision(font, current)) it.updateIds + font.id else it.updateIds - font.id,
                            errors = it.errors - font.id) }
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { mutable.update { it.copy(errors = it.errors + (font.id to
                if (failure is crow.evilo.network.ktor.FontDownloadException) detail(failure)
                else when (stage) {
                    "platform decode" -> "Font platform decode failed. Retry; if it repeats, report this stage. The previous font is retained."
                    "file write" -> "Font file write failed. Check available storage and retry; the previous font is retained."
                    "preferences commit" -> "Font preferences commit failed. Retry to register the verified saved file; the previous font is retained."
                    else -> detail(failure)
                }),
                downloadFailures = if (failure is crow.evilo.network.ktor.FontDownloadException) it.downloadFailures + (font.id to failure) else it.downloadFailures - font.id) } }
            finally {
                mutable.update { it.copy(downloadingId = null, progress = 0f) }
                downloadId = null
                download = null
            }
        }
        download?.start()
    }

    override suspend fun close() { lifetime.cancelAndJoin() }

    private fun verify(font: EviloFont, bytes: ByteArray) {
        check(bytes.size >= 4 && bytes.size.toLong() == font.size) { "Font size mismatch: expected ${font.size}, received ${bytes.size} bytes." }
        check(font.sha256.isNotEmpty() && bytes.toByteString().sha256().hex() == font.sha256) { "Font checksum mismatch. Download it again." }
        val tag = bytes.take(4).map { it.toInt() and 255 }
        check(tag == listOf(0, 1, 0, 0) || bytes.copyOfRange(0, 4).decodeToString() in listOf("OTTO", "true", "ttcf")) {
            "The response is not a TrueType or OpenType font."
        }
    }

    private fun detail(failure: Exception): String {
        // Transport engines often embed credential-bearing URLs in exception messages.
        if (failure is crow.evilo.network.ktor.FontDownloadException) return failure.message.orEmpty()
        if (failure is crow.evilo.network.ktor.HttpTransportException) return "Font network request failed. Retry; the previous font and catalog are retained."
        return (failure.message ?: "Font operation failed. Retry.").take(4000).let {
            if ("://" in it) "Font operation failed. Retry; the previous font and catalog are retained." else it
        }
    }
}
