package crow.evilo.feature.library

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaKind
import crow.evilo.model.isMediaMetadataText

enum class MyLibrarySection { HISTORY, UPDATES, FAVORITES }

sealed interface MediaLibraryOpenTarget {
    data object Details : MediaLibraryOpenTarget
    data object Resume : MediaLibraryOpenTarget
    data class Chapter(val id: String) : MediaLibraryOpenTarget
}

data class MediaLibraryLaunch(val work: MediaLibraryWorkSnapshot, val target: MediaLibraryOpenTarget) {
    val kind: MediaKind get() = work.key.mediaId.kind
}

val MediaLibraryWorkKey.installationKey: String get() = "$sourceId:${mediaId.pluginId}"

fun MediaChapter.libraryBookmarkFor(work: MediaLibraryWorkKey): MediaLibraryChapter? {
    if (itemId != work.mediaId || (itemId.kind != MediaKind.MANGA && itemId.kind != MediaKind.NOVEL) ||
        !mediaLibraryOpaqueId(id)) return null
    return MediaLibraryChapter(id, title.takeIf(::isMediaMetadataText).orEmpty())
}
