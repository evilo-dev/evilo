package crow.evilo.feature.library

import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.isMediaMetadataText
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginBlock
import crow.evilo.plugin.catalog.PluginBlockCode
import crow.evilo.plugin.catalog.PluginCatalogRepository

/** Declares a public MediaItem.url, DETAILS from id/title/url, and a complete final CHAPTERS result.
 * The host and the signed release must both advertise it. The wire fields are unchanged. */
const val HOST_MEDIA_LIBRARY_CAPABILITY = "media.library.v1"

enum class LibraryFailure {
    NO_INSTALLATION, NO_PUBLIC_REFERENCE, NEEDS_ACCESS, INCOMPLETE_CHAPTERS,
    SOURCE_CHANGED, REQUEST_FAILED, STORAGE_FAILED,
}

data class LibraryIssue(val reason: LibraryFailure? = null, val block: PluginBlock? = null)

internal data class LibraryInstallationResult(val installation: InstalledPlugin? = null, val issue: LibraryIssue? = null)

internal fun PluginCatalogRepository.resolveLibraryInstallation(key: MediaLibraryWorkKey): LibraryInstallationResult {
    val catalog = state.value
    val source = catalog.subscriptions.firstOrNull { it.id == key.sourceId }
    val installed = catalog.installed.firstOrNull { it.key == key.installationKey }
    val block = when {
        source == null -> PluginBlock(PluginBlockCode.SOURCE_MISSING, "The original plugin source is missing.")
        !source.enabled -> PluginBlock(PluginBlockCode.SOURCE_DISABLED, "The original plugin source is disabled.")
        installed == null -> return LibraryInstallationResult(issue = LibraryIssue(LibraryFailure.NO_INSTALLATION))
        expectedPublisherId(installed) != key.publisherId ->
            PluginBlock(PluginBlockCode.PUBLISHER_CHANGED, "This work belongs to a different publisher.")
        else -> installationBlock(installed, key.mediaId.kind)
    }
    return if (block == null) LibraryInstallationResult(installation = installed) else LibraryInstallationResult(issue = LibraryIssue(block = block))
}

fun MediaSourceSession.libraryWorkSnapshot(installationKey: String, item: MediaItem): MediaLibraryWorkSnapshot? {
    val publisherId = verifiedPublisherId ?: return null
    val sourceId = installationKey.substringBefore(':')
    val descriptor = source.descriptor
    if (installationKey != "$sourceId:${item.id.pluginId}" || item.id.pluginId != descriptor.id ||
        item.id.kind !in descriptor.kinds || !MediaLibraryWorkKey.isValid(sourceId, item.id, publisherId) ||
        !isMediaMetadataText(item.title)) return null
    // A declared public reference is not an authorization grant. Any access check still belongs to the live session.
    val publicReference = when {
        negotiatedLibrary() -> MediaLibraryReopenReference.parse(item.url)
        item.accessRequirements.isEmpty() && descriptor.configuration.access.none { it.required } && reviewedCopyManga(item.id.kind) ->
            copyMangaItem(item)?.let { MediaLibraryReopenReference.parse(item.url.substringBefore('?')) }
        else -> null
    }
    return MediaLibraryWorkSnapshot(MediaLibraryWorkKey(sourceId, item.id, publisherId), item.title,
        item.authors.asSequence().filter { isMediaMetadataText(it) }.distinct().take(16).toList(), publicReference,
        pluginName = descriptor.name.takeIf { isMediaMetadataText(it) })
}

internal fun MediaLibraryWorkSnapshot.reopenItem(session: MediaSourceSession): MediaItem? {
    val reference = reopenReference?.value ?: return null
    val descriptor = session.source.descriptor
    if (key.publisherId != session.verifiedPublisherId || key.mediaId.pluginId != descriptor.id ||
        key.mediaId.kind !in descriptor.kinds) return null
    val item = MediaItem(key.mediaId, title, reference, authors = authors)
    if (session.negotiatedLibrary()) return item
    if (!session.reviewedCopyManga(key.mediaId.kind)) return null
    // Restore only the fixed, public platform parameter from the reviewed route, never a saved query.
    return copyMangaItem(item.copy(url = "$reference?platform=1"))
}

internal fun MediaSourceSession.supportsCompleteChapterList(kind: MediaKind): Boolean =
    kind in source.descriptor.kinds && (negotiatedLibrary() || reviewedCopyManga(kind))

private fun MediaSourceSession.negotiatedLibrary(): Boolean = libraryReferencesEnabled && source.descriptor.protocol.let {
    HOST_MEDIA_LIBRARY_CAPABILITY in it.requiredCapabilities || HOST_MEDIA_LIBRARY_CAPABILITY in it.optionalCapabilities
}

// CopyManga package-v1.0.1 pins source a83c5a9ce9b580f9e29873e76e030f4516d53fe7.
// That source requests each chapter group and follows its pagination before the final result.
private const val COPY_MANGA_1_0_1_MANIFEST = "0f3b006e6e5740ea79fc5ff7baac86859f3e10f7998ca1c0e279fffd856036cd"
private fun MediaSourceSession.reviewedCopyManga(kind: MediaKind): Boolean =
    officialPublisher && kind == MediaKind.MANGA && source.descriptor.id == "crow.evilo.source.copymanga" &&
        verifiedManifestSha256 == COPY_MANGA_1_0_1_MANIFEST

private val copyMangaOrigins = setOf("https://mapi.hotmangasd.com", "https://mapi.hotmangasg.com", "https://mapi.hotmangasf.com",
    "https://mapi.elfgjfghkk.club", "https://mapi.fgjfghkkcenter.club", "https://mapi.fgjfghkk.club")
private val copyMangaPathId = Regex("[A-Za-z0-9_-]+")

private fun copyMangaItem(item: MediaItem): MediaItem? {
    if (!copyMangaPathId.matches(item.id.value)) return null
    val origin = item.url.substringBefore("/api/v3/").takeIf { it in copyMangaOrigins } ?: return null
    if (item.url != "$origin/api/v3/comic2/${item.id.value}?platform=1") return null
    return item.copy(extensions = mapOf("copymanga.content_origin" to origin))
}
