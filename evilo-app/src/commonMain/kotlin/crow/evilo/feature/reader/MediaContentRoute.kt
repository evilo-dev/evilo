package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import crow.evilo.app.SessionImages
import crow.evilo.feature.library.installationKey
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaContent
import crow.evilo.model.MediaKind
import org.koin.compose.koinInject

@Composable
internal fun MediaContentRoute(state: MediaBrowserState, session: MediaSourceSession, images: SessionImages,
    settings: ReaderSettings, onChapter: (Int) -> Unit, onBack: () -> Unit, onClose: () -> Unit,
    onSettings: () -> Unit, onPluginDetails: (() -> Unit)?, onRetry: () -> Unit,
    installationKey: String = "", onAccess: () -> Unit = {}, guideSession: ReaderGuideSession? = null,
    guideEnabled: Boolean = true, onAccessInteraction: (String, String) -> Unit = { _, _ -> },
    libraryWork: MediaLibraryWorkSnapshot? = null,
    downloadedChapterIds: Set<String> = emptySet(),
    library: MediaLibraryStore? = null, translationOptions: TranslationOptions? = null) {
    val index = state.chapterIndex ?: return
    val chapter = state.chapters.getOrNull(index) ?: return
    val matchedWork = libraryWork?.takeIf {
        it.key.mediaId == state.selectedItem?.id && it.key.mediaId == chapter.itemId && it.key.mediaId.kind == state.kind &&
            it.key.installationKey == installationKey && it.key.publisherId == session.verifiedPublisherId
    }
    val experienceStore = koinInject<ReaderExperienceStore>()
    if (usesVideoPlayer(state.kind, state.content)) {
        AnimePlayerScreen(
            experienceStore = experienceStore,
            libraryWork = matchedWork?.takeIf { state.kind == MediaKind.ANIME || state.kind == MediaKind.FILM },
            state = state,
            session = session,
            settings = settings,
            onChapter = onChapter,
            onBack = onBack,
            onRetry = onRetry,
            onAccess = onAccess,
            onAccessInteraction = onAccessInteraction,
            library = library,
        )
        return
    }
    ReaderScreen(state, session, images, settings, onChapter, onBack, onClose,
        onSettings, onPluginDetails, onRetry, installationKey, onAccess, guideSession,
        guideEnabled, onAccessInteraction, matchedWork, experienceStore,
        downloadedChapterIds = downloadedChapterIds, library = library, translationOptions = translationOptions)
}

internal fun usesVideoPlayer(kind: MediaKind, content: MediaContent?): Boolean =
    kind == MediaKind.ANIME || kind == MediaKind.FILM ||
        (content != null && content.streams.isNotEmpty() && content.text.isNullOrEmpty() && content.images.isEmpty())
