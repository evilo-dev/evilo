package crow.evilo.storage

import crow.evilo.feature.library.MediaLibraryChapter
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.mediaLibraryEpochMillis
import crow.evilo.feature.library.mediaLibraryOpaqueId
import crow.evilo.feature.reader.ReaderReadingProgress
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import kotlin.time.Clock

// The first four components cannot contain ':'. A provider ID can contain it and is kept verbatim.
internal fun MediaLibraryWorkKey.storageKey(): String = "$sourceId:${mediaId.pluginId}:${mediaId.kind.name}:$publisherId:${mediaId.value}"

internal fun libraryWorkKey(value: String): MediaLibraryWorkKey {
    val (source, plugin, kind, publisher, id) = value.split(':', limit = 5)
    return MediaLibraryWorkKey(source, MediaId(plugin, MediaKind.valueOf(kind), id), publisher)
}

internal fun libraryNow(clock: Clock): Long = clock.now().toEpochMilliseconds().also {
    check(mediaLibraryEpochMillis(it)) { "Library clock is outside the supported timestamp range." }
}

internal fun checkLibraryPage(limit: Int, offset: Int) {
    require(limit in 1..500 && offset >= 0) { "Invalid library page." }
}

internal fun MediaKind.usesVideoLibraryPosition(): Boolean = when (this) {
    MediaKind.MANGA, MediaKind.NOVEL -> false
    MediaKind.ANIME, MediaKind.FILM -> true
}

internal fun checkLibraryPosition(kind: MediaKind, position: MediaLibraryPosition) {
    if (kind.usesVideoLibraryPosition()) {
        require(position.videoPositionMs != null) { "Video works require a video playback position." }
    } else {
        require(position.videoPositionMs == null) { "Reading works cannot store a video playback position." }
    }
}

internal fun checkLibraryReading(key: MediaLibraryWorkKey, position: MediaLibraryPosition, readAtEpochMillis: Long?) {
    checkLibraryPosition(key.mediaId.kind, position)
    require(readAtEpochMillis == null || mediaLibraryEpochMillis(readAtEpochMillis)) { "Invalid reading-event timestamp." }
}

// Bookmark-only snapshots rank below every valid reading or favorite timestamp, even for a queued read.
internal const val BOOKMARK_ONLY_SNAPSHOT_AT = -1L

internal fun MediaKind.supportsLibraryBookmarks(): Boolean = this == MediaKind.MANGA || this == MediaKind.NOVEL

internal fun isLibraryBookmarkTarget(key: MediaLibraryWorkKey, chapterId: String): Boolean =
    key.mediaId.kind.supportsLibraryBookmarks() && mediaLibraryOpaqueId(chapterId)

/** Explicit chapter read state applies to every media kind; unread is the absence of a record. */
internal fun isLibraryChapterReadTarget(key: MediaLibraryWorkKey, chapterId: String): Boolean =
    mediaLibraryOpaqueId(chapterId)

internal fun checkedLibraryChapters(chapters: List<MediaLibraryChapter>): List<MediaLibraryChapter> {
    require(chapters.size <= 20_000) { "Too many chapters in a complete list." }
    val snapshot = chapters.toList()
    val ids = HashSet<String>(snapshot.size)
    require(snapshot.all { ids.add(it.id) }) { "Duplicate chapter IDs in a complete list." }
    return snapshot
}

internal fun MediaLibraryWorkSnapshot.freeze(): MediaLibraryWorkSnapshot = copy(authors = buildList { addAll(authors) })

/** Prefer newer metadata; at equal timestamps a removed URL cannot be restored by queued work. */
internal fun MediaLibraryWorkSnapshot.latestReference(previous: MediaLibraryWorkSnapshot): MediaLibraryWorkSnapshot =
    if (previous.reopenReference == null && reopenReference != null) copy(reopenReference = null) else this

internal data class MediaLibraryLegacyPosition(
    val completionKey: String,
    val workKey: MediaLibraryWorkKey,
    val position: MediaLibraryPosition,
)

internal fun libraryLegacyPositions(
    positions: List<ReaderReadingProgress>,
    confirmedPublisher: (ReaderReadingProgress) -> String?,
): List<MediaLibraryLegacyPosition> = positions.sortedByDescending { it.updatedAtEpochMillis }.mapNotNull { legacy ->
    if (!legacy.isValid() || !mediaLibraryOpaqueId(legacy.chapterId) ||
        !mediaLibraryEpochMillis(legacy.updatedAtEpochMillis)) return@mapNotNull null
    val separator = legacy.work.mediaId.indexOf(':')
    if (separator < 0) return@mapNotNull null
    val kind = when (legacy.work.mediaId.substring(0, separator)) {
        MediaKind.MANGA.name -> MediaKind.MANGA
        MediaKind.NOVEL.name -> MediaKind.NOVEL
        else -> return@mapNotNull null
    }
    val value = legacy.work.mediaId.substring(separator + 1)
    if (value.isBlank()) return@mapNotNull null
    val id = MediaId(legacy.work.pluginId, kind, value)
    val publisher = confirmedPublisher(legacy) ?: return@mapNotNull null
    if (!MediaLibraryWorkKey.isValid(legacy.work.sourceId, id, publisher)) return@mapNotNull null
    MediaLibraryLegacyPosition(
        "legacy:${legacy.work.sourceId}:${id.pluginId}:${kind.name}:${id.value}",
        MediaLibraryWorkKey(legacy.work.sourceId, id, publisher),
        MediaLibraryPosition(legacy.chapterId, legacy.textCharacter, legacy.imageIndex, legacy.offset, legacy.updatedAtEpochMillis),
    )
}
