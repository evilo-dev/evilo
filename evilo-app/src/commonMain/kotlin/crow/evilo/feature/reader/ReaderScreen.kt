package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import crow.evilo.app.resources.*
import crow.evilo.app.SessionImages
import crow.evilo.feature.library.installationKey
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.font.FontSettingsStore
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloAsyncImage
import crow.evilo.ui.EviloBarTransition
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.eviloImeVisible
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.ImagePresentation
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

private enum class ReaderTtsState { OFF, SPEAKING, PAUSED }
private data class ReaderTtsKey(val chapterId: String, val pageIndex: Int, val ratePercent: Int)

/**
 * Immersive image content stays full-bleed under the top cutout while side and bottom
 * cutouts remain protected. Reflowed text keeps the full cutout-safe padding, and
 * non-immersive platforms use the complete safe drawing area.
 */
internal fun readerContentViewportInsets(
    displayCutout: WindowInsets,
    safeDrawing: WindowInsets,
    immersive: Boolean,
    textContent: Boolean = false,
): WindowInsets = when {
    !immersive -> safeDrawing
    textContent -> displayCutout
    else -> displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
}

private data class ReaderLibraryResume(val position: MediaLibraryPosition? = null, val failed: Boolean = false)
private data class ReaderContinuousAnchor(val unit: Int, val offset: Int, val horizontal: Boolean)
private enum class ReaderImageReadiness { DECODED, UNAVAILABLE }
private class ReaderImageLoad(unavailable: Boolean) {
    var decoded by mutableStateOf(false)
    var drawn by mutableStateOf(false)
    var unavailable by mutableStateOf(unavailable)
    val visibleContent: Boolean get() = !unavailable && decoded && drawn
    val readiness: ReaderImageReadiness? get() = when {
        visibleContent -> ReaderImageReadiness.DECODED
        unavailable -> ReaderImageReadiness.UNAVAILABLE
        else -> null
    }
}

internal fun resolveReaderPageKeyDelta(
    key: Key,
    direction: ReaderDirection,
    active: Boolean,
    overlayOpen: Boolean,
    unitCount: Int,
    shiftPressed: Boolean = false,
    hasModifier: Boolean = false,
): Int {
    if (!active || overlayOpen || unitCount <= 0 || hasModifier) return 0
    return when (key) {
        Key.DirectionDown, Key.PageDown -> 1
        Key.DirectionUp, Key.PageUp -> -1
        Key.Spacebar -> if (shiftPressed) -1 else 1
        Key.DirectionRight -> if (direction == ReaderDirection.RIGHT_TO_LEFT) -1 else 1
        Key.DirectionLeft -> if (direction == ReaderDirection.RIGHT_TO_LEFT) 1 else -1
        else -> 0
    }
}

/** Do not lay out an old chapter (or save its position) while a replacement is being converted. */
@Composable
private fun displayChapter(text: String): String? {
    val script = crow.evilo.ui.LocalChineseScript.current
    if (script == ChineseScript.ORIGINAL || text.length > MAX_NOVEL_CHARACTERS) return text
    if (text.length < 8192) return remember(script, text) { script.display(text) }
    return key(script, text) {
        produceState<String?>(null) { value = script.displayChapterText(text) }.value
    }
}

/** Visible pages, bounded thumbnails and optional lookahead use approved session requests. */
@Composable
internal fun ReaderScreen(state: MediaBrowserState, session: MediaSourceSession, images: SessionImages,
    settings: ReaderSettings, onChapter: (Int) -> Unit, onBack: () -> Unit, onClose: () -> Unit,
    onSettings: () -> Unit, onPluginDetails: (() -> Unit)?, onRetry: () -> Unit,
    installationKey: String = "", onAccess: () -> Unit = {}, guideSession: ReaderGuideSession? = null,
    guideEnabled: Boolean = true, onAccessInteraction: (String, String) -> Unit = { _, _ -> },
    verifiedWork: MediaLibraryWorkSnapshot?, experienceStore: ReaderExperienceStore,
    downloadedChapterIds: Set<String> = emptySet(),
    library: MediaLibraryStore? = null, translationOptions: TranslationOptions? = null) {
    val index = state.chapterIndex ?: return
    val chapter = state.chapters.getOrNull(index) ?: return
    val imageSettingsStore = koinInject<ImageSettingsStore>()
    val imageSettings by imageSettingsStore.state.collectAsState()
    val experience by experienceStore.state.collectAsState()
    val fontState by koinInject<FontSettingsStore>().state.collectAsState()
    val work = remember(installationKey, state.selectedItem?.id) { readerWorkKey(installationKey, state) }
    val verifiedKey = verifiedWork?.key
    val localGuideSession = remember(experienceStore) { ReaderGuideSession() }
    val guide = guideSession ?: localGuideSession
    var guideSaveAttempted by remember { mutableStateOf(false) }
    var guideSaveNoticeShown by remember { mutableStateOf(false) }
    var chapterPicker by remember { mutableStateOf(false) }
    var pageJumpOpen by remember(work, verifiedKey, chapter.id) { mutableStateOf(false) }
    ReaderPageSurface(settings.background) {
        val scheme = MaterialTheme.colorScheme
        val imeVisible = eviloImeVisible()
        var chrome by rememberReaderChrome(chapter.id)
        val active = LocalEviloPageActive.current
        val chapterContent = state.content
        val novel = state.kind == MediaKind.NOVEL && !chapterContent?.text.isNullOrEmpty()
        val originalText = chapterContent?.text.orEmpty()
        val script = crow.evilo.ui.LocalChineseScript.current
        val canTranslate = novel && translationOptions != null &&
            (LocalTranslationService.current != null || LocalDeviceTranslation.current != null) &&
            remember(originalText) { originalText.isNotBlank() }
        var translationOpen by remember(translationOptions, chapter.id, originalText) { mutableStateOf(false) }
        var translation by remember(translationOptions, chapter.id, originalText) { mutableStateOf<TranslatedChapter?>(null) }
        var showTranslation by remember(translationOptions, chapter.id, originalText) { mutableStateOf(false) }
        val displayedTranslation = translation?.takeIf { showTranslation }
        val rendered = if (novel) displayChapter(displayedTranslation?.text ?: originalText) else originalText
        val chapterText = rendered.orEmpty()
        val novelSearchAvailable = novel && chapterText.isNotEmpty()
        val novelSearch = remember(chapter.id, chapterText, novelSearchAvailable) {
            NovelReaderSearchSession(if (novelSearchAvailable) chapterText else "")
        }
        val closeNovelSearch: () -> Unit = { novelSearch.close() }
        val openNovelSearch: () -> Unit = {
            if (novelSearchAvailable) {
                novelSearch.openSearch()
                chrome = true
            }
        }
        val stepNovelSearch: (Int) -> Unit = { delta -> novelSearch.step(delta) }
        var libraryResume by remember(experienceStore, verifiedKey, chapter.id) {
            mutableStateOf<ReaderLibraryResume?>(if (verifiedKey == null) ReaderLibraryResume() else null)
        }
        var resumeRetry by remember(verifiedKey, chapter.id) { mutableIntStateOf(0) }
        LaunchedEffect(experienceStore, verifiedKey, chapter.id, active, chapterContent != null, resumeRetry) {
            if (!active || verifiedKey == null || chapterContent == null || libraryResume != null) return@LaunchedEffect
            libraryResume = try {
                ReaderLibraryResume(experienceStore.loadLibraryPosition(verifiedKey)?.takeIf { it.chapterId == chapter.id })
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { ReaderLibraryResume(failed = true) }
        }
        val readingVisible = active && guideEnabled && !chapterPicker && !pageJumpOpen && !translationOpen && !imeVisible &&
            chapterContent != null && !state.busy && state.error == null &&
            state.access.none { it.status != PluginAccessStatus.READY } && libraryResume?.failed == false
        val latestReadingWork by rememberUpdatedState(verifiedWork.takeIf { readingVisible && libraryResume?.failed == false })
        val mangaProgress = remember(experienceStore, verifiedWork, chapter.id) {
            MangaProgressRecorder { viewport, observedAt ->
                experienceStore.recordReading(verifiedWork, chapter.id, observedAt,
                    imageIndex = viewport.imageIndex, offset = viewport.offset)
            }
        }
        if (active && verifiedKey != null) {
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(experienceStore, mangaProgress, lifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                        mangaProgress.flush()
                        experienceStore.flushLibraryWrites()
                    }
                }
                lifecycle.addObserver(observer)
                onDispose {
                    lifecycle.removeObserver(observer)
                    mangaProgress.flush()
                    experienceStore.flushLibraryWrites()
                }
            }
        }
        val resume = libraryResume?.position
        val viewportReady = libraryResume != null && rendered != null
        val baseUnitCount = readerUnitCount(state)
        var wideViewport by remember { mutableStateOf<Boolean?>(null) }
        val displayGroups = remember(chapterContent, state.readerTextBlocks, settings.layout, settings.spread, wideViewport) {
            readerDisplayGroups(state, settings, wideViewport == true)
        }
        val attempts = remember(chapter.id, images) { mutableStateMapOf<Int, Int>() }
        val zoomedPages = remember(chapter.id, images) { mutableStateMapOf<Int, Boolean>() }
        val imageReadiness = remember(verifiedKey, chapter.id, chapterContent, images) {
            if (verifiedKey?.mediaId?.kind == MediaKind.MANGA) mutableStateMapOf<Int, ReaderImageLoad>() else null
        }
        val reloadPage: (Int) -> Unit = { image ->
            imageReadiness?.remove(image)
            attempts[image] = (attempts[image] ?: 0) + 1
        }
        var restored by remember(work, verifiedKey, chapter.id, resumeRetry) { mutableStateOf(false) }
        var zoomRevision by remember(chapter.id) { mutableIntStateOf(0) }
        // Only original coordinates leave this screen. A translated page can have a different length.
        var sourceAnchor by remember(translationOptions, chapter.id, originalText, resumeRetry) { mutableStateOf<NovelReaderAnchor?>(null) }
        // Preserve the exact source point while switching without scrolling, even for a much shorter translation.
        val anchor = remember(translationOptions, chapter.id, originalText, resumeRetry, resume, displayedTranslation, script) {
            sourceAnchor ?: NovelReaderAnchor(textCharacter = resume?.textCharacter ?: 0)
        }
        val displayAnchor = if (displayedTranslation == null) anchor else anchor.copy(
            textCharacter = displayedTranslation.displayOffset(anchor.textCharacter))
        fun sourceCharacter(index: Int): Int {
            val offset = if (index == displayAnchor.textCharacter) anchor.textCharacter
                else displayedTranslation?.sourceOffset(index) ?: index
            return readerTextAnchor(originalText, offset)
        }
        var novelPosition by remember(chapterContent, verifiedKey, chapter.id, resumeRetry, displayedTranslation, script) {
            mutableStateOf(NovelReaderPosition(0, 0, NovelReaderAnchor()))
        }
        var novelSeek by remember(verifiedKey, chapter.id, resumeRetry, displayedTranslation, script) { mutableStateOf<Int?>(null) }
        val unitCount = if (novel) novelPosition.pageCount else baseUnitCount
        val position = remember(work, verifiedKey, chapter.id) { mutableIntStateOf(0) }
        var continuousAnchor by remember(work, verifiedKey, chapter.id) { mutableStateOf<ReaderContinuousAnchor?>(null) }
        var lastNovelRead by remember(verifiedKey, chapter.id) { mutableStateOf<Int?>(null) }
        LaunchedEffect(novelPosition) { if (novel) position.intValue = novelPosition.pageIndex }
        val toasts = LocalEviloToastState.current
        val systemBars = rememberReaderSystemBarsEffects()
        val platformFailure = stringResource(Res.string.reader_platform_failed)
        ReaderSystemBarsEffect(systemBars, active, visible = chrome || imeVisible || chapterPicker || !guideEnabled) {
            toasts.show(platformFailure, error = true)
        }
        val viewportInsets = if (systemBars.immersive) WindowInsets.displayCutout else WindowInsets.safeDrawing
        val contentInsets = readerContentViewportInsets(
            displayCutout = WindowInsets.displayCutout,
            safeDrawing = WindowInsets.safeDrawing,
            immersive = systemBars.immersive,
            textContent = novel,
        )
        val controlsInsets = readerControlsWindowInsets()
        val guideSaveFailure = stringResource(Res.string.reader_guide_save_failed)
        val guideEligible = active && guideEnabled && !imeVisible && !chapterPicker && !pageJumpOpen && !translationOpen &&
            chapterContent != null && experience.initialized && unitCount > 0 && state.access.isEmpty()
        if (active) ReaderGuideLifecycle(guide, ReaderGuideNavigation(settings.layout, settings.direction), guideEligible,
            needsFirstUse = experience.guide.needsGuide() && !experience.storageError, onDismiss = {
                if (experience.guide.needsGuide() && !experience.storageError && !guideSaveAttempted) {
                    guideSaveAttempted = true
                    experienceStore.completeGuide()
                }
            })
        LaunchedEffect(active, experience.storageError, experience.guide, guideSaveAttempted) {
            if (active && experience.storageError && experience.guide.needsGuide() && guideSaveAttempted && !guideSaveNoticeShown) {
                guideSaveNoticeShown = true
                toasts.show(guideSaveFailure, error = true)
            }
        }
        if (chapterPicker && active) ReaderChapterPicker(state, onSelect = { chapterPicker = false; onChapter(it) },
            onDismiss = { chapterPicker = false }, downloadedChapterIds = downloadedChapterIds,
            library = library, work = verifiedWork?.key)
        val speechEngine = rememberReaderSpeechEngine()
        var ttsState by remember { mutableStateOf(ReaderTtsState.OFF) }
        var ttsSpokenKey by remember { mutableStateOf<ReaderTtsKey?>(null) }
        val ttsUnsupportedText = stringResource(Res.string.tts_unsupported)
        val ttsErrorText = stringResource(Res.string.tts_error)
        val list = rememberLazyListState()
        val pager = rememberPagerState { if (novel) unitCount else displayGroups.size }
        val scope = rememberCoroutineScope()
        val bookmarkTarget = chapterBookmarkTarget(state, verifiedWork, chapter)
        val bookmarkFailure = stringResource(Res.string.my_chapter_bookmark_change_error)
        val bookmarkState = rememberChapterBookmarkState(
            library = library,
            work = bookmarkTarget?.first,
            chapter = bookmarkTarget?.second,
            chapterTitle = chapter.title,
            scope = scope,
            onFailure = { toasts.show(bookmarkFailure, error = true) },
        )
        val paged = settings.layout == ReaderLayout.PAGED
        val horizontal = readerUsesHorizontalAxis(settings)
        val latestPaged by rememberUpdatedState(paged)
        val goTo: (Int) -> Unit = { target ->
            if (active && viewportReady && unitCount > 0) scope.launch {
                val page = target.coerceIn(0, unitCount - 1)
                zoomRevision++
                zoomedPages.clear()
                if (novel) {
                    if (page != novelPosition.pageIndex) novelSeek = page
                } else if (latestPaged) {
                    pager.scrollToPage(displayGroups.displayIndex(page))
                    position.intValue = page
                } else list.scrollToItem(page)
            }
        }
        val latestTtsState by rememberUpdatedState(ttsState)
        val latestChapterId by rememberUpdatedState(chapter.id)
        val latestChapterIndex by rememberUpdatedState(index)
        val latestChapters by rememberUpdatedState(state.chapters)
        val latestUnitCount by rememberUpdatedState(unitCount)
        val latestNovelPageIndex by rememberUpdatedState(novelPosition.pageIndex)
        val latestGoTo by rememberUpdatedState(goTo)
        val latestOnChapter by rememberUpdatedState(onChapter)
        val stopTts: () -> Unit = {
            speechEngine.stop()
            ttsSpokenKey = null
            ttsState = ReaderTtsState.OFF
        }
        val toggleTts: () -> Unit = {
            if (!speechEngine.supported) {
                toasts.show(ttsUnsupportedText, error = true)
            } else {
                when (ttsState) {
                    ReaderTtsState.OFF -> {
                        ttsSpokenKey = null
                        ttsState = ReaderTtsState.SPEAKING
                    }
                    ReaderTtsState.SPEAKING -> {
                        speechEngine.pause()
                        ttsState = ReaderTtsState.PAUSED
                    }
                    ReaderTtsState.PAUSED -> {
                        speechEngine.resume()
                        ttsState = ReaderTtsState.SPEAKING
                    }
                }
            }
        }
        val ttsLifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(speechEngine, ttsLifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) &&
                    latestTtsState == ReaderTtsState.SPEAKING
                ) {
                    speechEngine.pause()
                    ttsState = ReaderTtsState.PAUSED
                }
            }
            ttsLifecycle.addObserver(observer)
            onDispose {
                ttsLifecycle.removeObserver(observer)
                speechEngine.stop()
            }
        }
        var speechScript by remember { mutableStateOf(script) }
        LaunchedEffect(active, novel, script) {
            if (!active || !novel || speechScript != script) {
                speechScript = script
                if (ttsState != ReaderTtsState.OFF) stopTts()
            }
        }
        LaunchedEffect(
            ttsState,
            active,
            novel,
            viewportReady,
            chapter.id,
            chapterText,
            novelPosition.pageIndex,
            novelPosition.pageCount,
            novelPosition.pageStart,
            novelPosition.pageEnd,
            settings.ttsSpeechRatePercent,
        ) {
            if (ttsState != ReaderTtsState.SPEAKING) return@LaunchedEffect
            if (!active || !novel || !viewportReady || novelPosition.pageCount <= 0) return@LaunchedEffect
            val targetKey = ReaderTtsKey(chapter.id, novelPosition.pageIndex, settings.ttsSpeechRatePercent)
            if (ttsSpokenKey == targetKey) return@LaunchedEffect
            ttsSpokenKey = targetKey
            val fullText = chapterText
            val slice = if (novelPosition.pageEnd > novelPosition.pageStart && novelPosition.pageEnd <= fullText.length) {
                fullText.substring(novelPosition.pageStart, novelPosition.pageEnd)
            } else {
                ""
            }
            val pageBeingSpoken = novelPosition.pageIndex
            val chapterBeingSpoken = chapter.id
            val advance: () -> Unit = {
                if (latestTtsState == ReaderTtsState.SPEAKING &&
                    latestChapterId == chapterBeingSpoken &&
                    latestNovelPageIndex == pageBeingSpoken
                ) {
                    if (pageBeingSpoken + 1 < latestUnitCount) {
                        latestGoTo(pageBeingSpoken + 1)
                    } else {
                        val nextChapter = chapterAdjacentIndex(latestChapters, latestChapterIndex, 1)
                        if (nextChapter != null) {
                            ttsSpokenKey = null
                            latestOnChapter(nextChapter)
                        } else {
                            stopTts()
                        }
                    }
                }
            }
            if (slice.isBlank()) {
                advance()
                return@LaunchedEffect
            }
            speechEngine.speak(
                text = slice,
                ratePercent = settings.ttsSpeechRatePercent,
                onDone = { scope.launch { advance() } },
                onError = {
                    scope.launch {
                        stopTts()
                        toasts.show(ttsErrorText, error = true)
                    }
                },
            )
        }
        val turnPage: (Int) -> Unit = { delta ->
            val target = if (!novel && paged) {
                val group = (displayGroups.displayIndex(position.intValue) + delta).coerceIn(0, (displayGroups.size - 1).coerceAtLeast(0))
                displayGroups.getOrNull(group)?.firstOrNull() ?: position.intValue
            } else position.intValue + delta
            goTo(target)
        }
        // Restore/layout changes move the viewport before it can report a read.
        val viewportPositioned = remember(verifiedKey, chapter.id, chapterContent, resumeRetry, settings.layout, settings.direction,
            settings.fit, settings.crop, settings.spread, displayGroups.hasPairs) { mutableStateOf(false) }
        LaunchedEffect(viewportPositioned, viewportReady, wideViewport != null, novel, active) {
            viewportPositioned.value = false
            if (!active || !viewportReady || novel || unitCount == 0 || paged && wideViewport == null) return@LaunchedEffect
            val initial = if (!restored) resume?.imageIndex?.let { readerSourceImageUnit(state, it) } else null
            val retained = (initial ?: position.intValue).coerceIn(0, unitCount - 1)
            val offset = when {
                paged -> 0
                initial != null -> resume?.offset ?: 0
                restored -> continuousAnchor?.takeIf { it.unit == retained && it.horizontal == horizontal }?.offset ?: 0
                else -> 0
            }
            if (paged) {
                pager.scrollToPage(displayGroups.displayIndex(retained))
            } else {
                // The placeholder can be shorter than the saved offset. Wait for the
                // target image to draw before applying the offset within that item.
                val image = if (offset > 0 && imageReadiness != null) {
                    readerUnitPosition(state, retained)?.takeIf { it.kind == ReaderUnitKind.IMAGE }?.index
                } else null
                val restoreRevision = zoomRevision
                list.scrollToItem(retained, if (image != null) 0 else offset)
                if (image != null) {
                    val measuredOffset = snapshotFlow {
                        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == retained }
                        if (item == null || list.isScrollInProgress || zoomRevision != restoreRevision) 0
                        else when (imageReadiness?.get(image)?.readiness) {
                            ReaderImageReadiness.DECODED -> offset.coerceAtMost((item.size - 1).coerceAtLeast(0))
                            ReaderImageReadiness.UNAVAILABLE -> 0
                            null -> null
                        }
                    }.filterNotNull().first()
                    if (measuredOffset > 0) list.scrollToItem(retained, measuredOffset)
                }
            }
            position.intValue = retained
            restored = true
            viewportPositioned.value = true
            snapshotFlow {
                if (paged) displayGroups.getOrNull(pager.currentPage)?.firstOrNull()?.let { it to 0 }
                else list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
            }.filterNotNull().collect { (unit, scrollOffset) ->
                if (paged) {
                    val group = displayGroups.getOrNull(displayGroups.displayIndex(unit)).orEmpty()
                    if (position.intValue !in group) position.intValue = unit
                } else {
                    position.intValue = unit
                    continuousAnchor = ReaderContinuousAnchor(unit, scrollOffset, horizontal)
                }
            }
        }
        var continuousListAtEnd by remember(chapter.id, paged, novel) { mutableStateOf(false) }
        LaunchedEffect(chapter.id, paged, novel, viewportPositioned.value, readingVisible, viewportReady, unitCount) {
            if (novel || paged || !readingVisible || !viewportReady || !viewportPositioned.value || unitCount <= 0) {
                continuousListAtEnd = false
                return@LaunchedEffect
            }
            snapshotFlow {
                val info = list.layoutInfo
                info.visibleItemsInfo.isNotEmpty() && !list.canScrollForward
            }.collect { continuousListAtEnd = it }
        }
        ChapterCompletionRecorder(
            library = library,
            work = verifiedWork?.key,
            chapterId = chapter.id,
            completed = readingVisible && viewportReady && readerChapterEndReached(
                novel = novel,
                paged = paged,
                unitCount = unitCount,
                position = position.intValue,
                displayGroups = displayGroups,
                continuousListAtEnd = continuousListAtEnd,
            ),
        )
        LaunchedEffect(viewportPositioned, imageReadiness, readingVisible, viewportReady, mangaProgress) {
            if (imageReadiness == null || !readingVisible || !viewportReady) return@LaunchedEffect
            snapshotFlow {
                if (!viewportPositioned.value) null else if (paged) {
                    val layout = pager.layoutInfo
                    val page = layout.visiblePagesInfo.firstOrNull { it.index == pager.currentPage &&
                        readerIntersectsViewport(it.offset, layout.pageSize, layout.viewportStartOffset, layout.viewportEndOffset) }
                    val group = page?.let { displayGroups.getOrNull(it.index) }.orEmpty()
                    (listOf(position.intValue).filter { it in group } + group).firstNotNullOfOrNull { unit ->
                        val image = readerUnitPosition(state, unit)?.takeIf { it.kind == ReaderUnitKind.IMAGE }?.index
                        image?.takeIf { imageReadiness[it]?.visibleContent == true }
                            ?.let { ReaderMangaViewport(it, 0) }
                    }
                } else {
                    val layout = list.layoutInfo
                    layout.visibleItemsInfo.firstNotNullOfOrNull { item ->
                        val image = readerUnitPosition(state, item.index)?.takeIf { it.kind == ReaderUnitKind.IMAGE }?.index
                        if (image != null && imageReadiness[image]?.visibleContent == true &&
                            readerIntersectsViewport(item.offset, item.size, layout.viewportStartOffset, layout.viewportEndOffset))
                            ReaderMangaViewport(image, (layout.viewportStartOffset - item.offset).coerceAtLeast(0),
                                list.isScrollInProgress) else null
                    }
                }
            }.collect { next ->
                if (next == null) mangaProgress.flush()
                else if (latestReadingWork != null) mangaProgress.observe(next, Clock.System.now().toEpochMilliseconds())
            }
        }
        DisposableEffect(mangaProgress, readingVisible, viewportPositioned) {
            onDispose { mangaProgress.flush() }
        }
        val previousPageLabel = stringResource(Res.string.reader_previous_page)
        val nextPageLabel = stringResource(Res.string.reader_next_page)
        val toggleControlsLabel = stringResource(Res.string.reader_toggle_controls)
        BoxWithConstraints(Modifier.fillMaxSize().background(scheme.background)
            .toggleReaderChromeSemantics(active, toggleControlsLabel) { chrome = !chrome; true }
            .semantics { customActions = listOf(
                androidx.compose.ui.semantics.CustomAccessibilityAction(previousPageLabel) {
                    if (active && position.intValue > 0) { turnPage(-1); true } else false
                },
                androidx.compose.ui.semantics.CustomAccessibilityAction(nextPageLabel) {
                    if (active && position.intValue + 1 < unitCount) { turnPage(1); true } else false
                }) }
            .readerVolumeKeys(active && !chapterPicker && !pageJumpOpen && !translationOpen && !novelSearch.open && guideEnabled && settings.volumeKeyNavigation) { delta -> turnPage(delta) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.Escape && pageJumpOpen) {
                    pageJumpOpen = false
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.Escape && novelSearch.open) {
                    closeNovelSearch()
                    return@onPreviewKeyEvent true
                }
                val delta = resolveReaderPageKeyDelta(
                    key = event.key,
                    direction = settings.direction,
                    active = active,
                    overlayOpen = chapterPicker || pageJumpOpen || translationOpen || !guideEnabled || imeVisible || novelSearch.open,
                    unitCount = unitCount,
                    shiftPressed = event.isShiftPressed,
                    hasModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
                )
                if (delta == 0) false else { turnPage(delta); true }
            }, contentAlignment = Alignment.Center) {
            val landscape = maxWidth > maxHeight
            val readerWidth = minOf(maxWidth, EviloLayout.ReaderMaxWidth)
            val tap: () -> Unit = { if (active) chrome = !chrome }
            // Reader direction is explicit and must not be reversed a second time by UI language.
            val entrance = mediaContentEntrance(state.content != null)
            // Content keeps the same bounds when Android bars appear, including transient swipes.
            // Immersive content reaches the top cutout edge; controls and overlays stay safe.
            BoxWithConstraints(Modifier.width(readerWidth).fillMaxSize()
                .windowInsetsPadding(contentInsets)
                .then(if (state.content != null) entrance else Modifier)) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                androidx.compose.runtime.SideEffect { wideViewport = viewportWidth >= 720.dp }
                val displayWidth = if (paged && displayGroups.hasPairs) viewportWidth / 2 else viewportWidth
                val density = LocalDensity.current
                val decodeWidth = with(density) { (if (novel) viewportWidth - settings.textMarginDp.dp * 2 else displayWidth).roundToPx() }
                val decodeHeight = with(density) { (if (novel) viewportHeight - settings.textMarginDp.dp * 2 else viewportHeight).roundToPx() }
                val currentImage = if (novel) novelPosition.anchor.trailingUnitIndex
                    ?.minus(state.content?.streams.orEmpty().size)
                    else readerUnitPosition(state, position.intValue)?.let { it.index.takeIf { _ -> it.kind == ReaderUnitKind.IMAGE } }
                val lookahead = imageSettings.settings.readerPrefetchPages
                if (active && currentImage != null && currentImage >= 0 && lookahead > 0) {
                    val count = state.content?.images.orEmpty().size
                    val requestAt: @Composable (Int) -> coil3.request.ImageRequest? = { imageIndex ->
                        state.content?.images?.getOrNull(imageIndex)?.let { page ->
                            val attempt = attempts[imageIndex] ?: 0
                            val wholePage = settings.fit == ReaderFit.PAGE || settings.crop == ReaderCrop.EDGE
                            key(imageIndex) {
                                remember(images, page, attempt, decodeWidth, decodeHeight, wholePage) {
                                    readerImageRequest(images, page.imageUrl, page.headers, attempt,
                                        decodeWidth, decodeHeight, wholePage)
                                }
                            }
                        }
                    }
                    val prefix = baseUnitCount - count
                    when {
                        novel -> ReaderPageLookahead(images, chapter.id, count, requestAt, currentImage, lookahead)
                        !paged -> lastVisibleReaderImage(list, prefix)?.let { last ->
                            ReaderPageLookahead(images, chapter.id, count, requestAt, currentImage, lookahead, last)
                        }
                        !pager.isScrollInProgress -> {
                            val last = displayGroups[displayGroups.displayIndex(prefix + currentImage)].last() - prefix
                            ReaderPageLookahead(images, chapter.id, count, requestAt, currentImage, lookahead, last)
                        }
                    }
                }
                val content: @Composable (Int, Dp) -> Unit = { unit, unitWidth ->
                    ReaderUnit(state, unit, session, images, settings, unitWidth, viewportHeight,
                        fixedViewport = paged || horizontal, onTap = tap, onPluginDetails = onPluginDetails,
                        pageFade = imageSettings.settings.pageFade, attempt = { attempts[it] ?: 0 },
                        onReload = reloadPage, zoomRevision = zoomRevision,
                        onZoomed = { image, zoomed -> if (zoomed) zoomedPages[image] = true else zoomedPages.remove(image) },
                        imageReadiness = imageReadiness)
                }
                val displayContent: @Composable (Int) -> Unit = { displayIndex ->
                    val units = displayGroups.getOrNull(displayIndex).orEmpty()
                    val ordered = if (settings.direction == ReaderDirection.RIGHT_TO_LEFT) units.reversed() else units
                    Row(Modifier.fillMaxSize()) { ordered.forEach { unit ->
                        androidx.compose.runtime.key(unit) { content(unit, viewportWidth / units.size.coerceAtLeast(1)) }
                    } }
                }
                val scrollEnabled = active && zoomedPages.isEmpty()
                when {
                    chapterContent == null -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                        MediaLoadStateTransition(state, false, "reader-load-state") { displayed ->
                            if (displayed.error != null) EviloRetryState(stringResource(Res.string.source_content_failed),
                                stringResource(Res.string.source_load_failed_hint), onRetry, Modifier.padding(EviloSpacing.Large))
                        }
                    }
                    !viewportReady -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                    chapterContent.streams.isNotEmpty() && chapterContent.text.isNullOrEmpty() && chapterContent.images.isEmpty() ->
                        AnimeStreamContent(
                            streams = chapterContent.streams,
                            episodeTitle = chapter.title,
                            session = session,
                            onTap = tap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    novel -> key(displayedTranslation, script) {
                        NovelReaderContent(chapterText, chapter.id, settings,
                            fontState.selectedFont.sha256, anchor = displayAnchor,
                            requestedPage = novelSeek, active = active,
                            userScrollEnabled = zoomedPages.isEmpty(),
                            onPosition = { next ->
                                novelPosition = next
                                sourceAnchor = next.anchor.copy(textCharacter = sourceCharacter(next.anchor.textCharacter))
                                if (novelSeek == next.pageIndex) novelSeek = null
                            }, onVisibleText = if (readingVisible && verifiedKey != null) ({ displayedIndex ->
                                val character = sourceCharacter(displayedIndex)
                                val workToSave = latestReadingWork
                                if (workToSave != null && character != lastNovelRead) {
                                    experienceStore.recordReading(workToSave, chapter.id, Clock.System.now().toEpochMilliseconds(),
                                        textCharacter = character)
                                    lastNovelRead = character
                                }
                            }) else null, onTap = tap, modifier = Modifier.fillMaxSize(),
                            searchMatches = if (novelSearch.open) novelSearch.result.matches else emptyList(),
                            searchCurrent = if (novelSearch.open) novelSearch.result.match(novelSearch.index) else null,
                            searchTarget = if (novelSearch.open) novelSearch.target else null,
                            trailingUnitCount = chapterContent.streams.size + chapterContent.images.size,
                            trailingUnit = { trailingIndex -> BoxWithConstraints(Modifier.fillMaxSize()) {
                                ReaderUnit(state, state.readerTextBlocks.size + trailingIndex, session, images, settings, maxWidth, maxHeight,
                                    fixedViewport = true, onTap = tap, onPluginDetails = onPluginDetails,
                                    pageFade = imageSettings.settings.pageFade, attempt = { attempts[it] ?: 0 },
                                    onReload = { attempts[it] = (attempts[it] ?: 0) + 1 }, zoomRevision = zoomRevision,
                                    onZoomed = { image, zoomed -> if (zoomed) zoomedPages[image] = true else zoomedPages.remove(image) })
                            } })
                    }
                    unitCount == 0 -> Text(stringResource(Res.string.source_empty_content), Modifier.padding(EviloSpacing.Large))
                    paged && horizontal -> HorizontalPager(state = pager, modifier = Modifier.width(viewportWidth).fillMaxSize(),
                        reverseLayout = readerReverseLayout(settings), beyondViewportPageCount = 0,
                        userScrollEnabled = scrollEnabled, key = { displayGroups.getOrNull(it)?.firstOrNull() ?: it }) { displayContent(it) }
                    paged -> VerticalPager(state = pager, modifier = Modifier.width(viewportWidth).fillMaxSize(),
                        beyondViewportPageCount = 0, userScrollEnabled = scrollEnabled,
                        key = { displayGroups.getOrNull(it)?.firstOrNull() ?: it }) { displayContent(it) }
                    horizontal -> LazyRow(state = list, modifier = Modifier.width(viewportWidth).fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(settings.pageGapDp.dp),
                        reverseLayout = readerReverseLayout(settings), userScrollEnabled = scrollEnabled) {
                        items(unitCount, key = { it }, contentType = { readerUnitPosition(state, it)?.kind }) { content(it, viewportWidth) }
                    }
                    else -> LazyColumn(state = list, modifier = Modifier.width(viewportWidth).fillMaxSize(), userScrollEnabled = scrollEnabled,
                        verticalArrangement = Arrangement.spacedBy(settings.pageGapDp.dp),
                        contentPadding = PaddingValues(bottom = EviloSpacing.ExtraLarge)) {
                        items(unitCount, key = { it }, contentType = { readerUnitPosition(state, it)?.kind }) { content(it, viewportWidth) }
                    }
                }
                ReaderGuideOverlay(settings, guide.visible && guideEligible,
                    Modifier.matchParentSize().windowInsetsPadding(WindowInsets.displayCutout),
                    pageNavigationAvailable = zoomedPages.isEmpty())
            }
            }
            if (state.access.isNotEmpty()) PluginAccessNotice(state, session.pluginConfiguration, onAccess,
                Modifier.align(Alignment.Center).widthIn(max = EviloLayout.PageStateMaxWidth).padding(EviloSpacing.Large),
                onInteraction = onAccessInteraction)
            if (active && (libraryResume?.failed == true || verifiedKey != null && experience.libraryWriteError)) {
                val loadFailed = libraryResume?.failed == true
                ReaderRecoveryNotice(
                    loadFailed = loadFailed,
                    onRetry = {
                        if (loadFailed) { libraryResume = null; resumeRetry++ }
                        else experienceStore.flushLibraryWrites()
                    },
                    modifier = Modifier.align(Alignment.Center).widthIn(max = EviloLayout.PageStateMaxWidth),
                )
            }
            AnimatedVisibility(
                chrome && !novelSearch.open,
                Modifier.align(Alignment.TopCenter),
                enter = fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { -it / 3 },
                exit = fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { -it / 3 },
            ) {
                ReaderToolbar(state.selectedItem?.title.orEmpty(), chapter.title, !imeVisible, onBack, onClose, onSettings,
                    onChapters = { chapterPicker = true }, insets = controlsInsets, bookmarkState = bookmarkState)
            }
            AnimatedVisibility(
                novelSearch.open,
                Modifier.align(Alignment.TopCenter),
                enter = fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { -it / 3 },
                exit = fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { -it / 3 },
            ) {
                NovelReaderSearchPanel(
                    query = novelSearch.query,
                    result = novelSearch.result,
                    currentIndex = novelSearch.index,
                    enabled = active,
                    onQueryChange = { novelSearch.updateQuery(it) },
                    onPrevious = { stepNovelSearch(-1) },
                    onNext = { stepNovelSearch(1) },
                    onClose = closeNovelSearch,
                    modifier = Modifier.windowInsetsPadding(
                        controlsInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                    ),
                )
            }
            AnimatedVisibility(
                chrome,
                Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { it / 3 },
                exit = fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { it / 3 },
            ) {
                // A reader-local gradient leaves the manga visible behind persistent controls.
                Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    scheme.surfaceContainer.copy(alpha = 0f), scheme.surfaceContainer.copy(alpha = 0.9f))))) {
                    Column(Modifier.fillMaxWidth()
                        .windowInsetsPadding(controlsInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                        EviloBarTransition(!imeVisible, alignment = Alignment.Bottom) {
                            if (state.kind == MediaKind.NOVEL) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                ) {
                                    if (novel && ttsState != ReaderTtsState.OFF) {
                                        ReaderTtsFloatingBar(
                                            speaking = ttsState == ReaderTtsState.SPEAKING,
                                            ratePercent = settings.ttsSpeechRatePercent,
                                            onPlayPause = toggleTts,
                                            onStop = stopTts,
                                        )
                                    }
                                    NovelReaderControls(
                                        state = state,
                                        chapterTitle = chapter.title,
                                        position = position,
                                        count = unitCount,
                                        enabled = active && chrome && !imeVisible,
                                        onPage = goTo,
                                        onChapter = onChapter,
                                        onChapters = { chapterPicker = true },
                                        onSettings = onSettings,
                                        ttsSupported = novel && speechEngine.supported,
                                        ttsActive = ttsState != ReaderTtsState.OFF,
                                        onToggleTts = toggleTts,
                                        searchAvailable = novelSearchAvailable,
                                        onTranslate = if (canTranslate) ({
                                            stopTts()
                                            closeNovelSearch()
                                            translationOpen = true
                                        }) else null,
                                        translated = displayedTranslation != null,
                                        searchActive = novelSearch.open,
                                        onSearch = openNovelSearch,
                                        onJump = { pageJumpOpen = true },
                                        jumpEnabled = viewportReady,
                                    )
                                }
                            } else {
                                ReaderControls(state, position, unitCount, images, readerReverseLayout(settings),
                                    active && chrome && !imeVisible, goTo, onChapter,
                                    showPreview = !landscape && !novel && imageSettings.settings.showPreview &&
                                        !(chapterContent != null && chapterContent.streams.isNotEmpty() &&
                                            chapterContent.text.isNullOrEmpty() && chapterContent.images.isEmpty()),
                                    novel = novel,
                                    attemptFor = { attempts[it] ?: 0 },
                                    onReload = { attempts[it] = (attempts[it] ?: 0) + 1 },
                                    onJump = { pageJumpOpen = true },
                                    jumpEnabled = viewportReady)
                            }
                        }
                    }
                }
            }
            if (!chrome && !imeVisible) ReaderShowControlsButton(
                onClick = { chrome = true },
                modifier = Modifier.align(Alignment.BottomEnd)
                    .windowInsetsPadding(viewportInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(EviloSpacing.Small),
            )
            if (!chrome && !imeVisible && novel && ttsState != ReaderTtsState.OFF) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(viewportInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(bottom = if (settings.showPageIndicator && unitCount > 0) 44.dp else EviloSpacing.Small),
                ) {
                    ReaderTtsFloatingBar(
                        speaking = ttsState == ReaderTtsState.SPEAKING,
                        ratePercent = settings.ttsSpeechRatePercent,
                        onPlayPause = toggleTts,
                        onStop = stopTts,
                    )
                }
            }
            if (!chrome && !imeVisible && settings.showPageIndicator && unitCount > 0) Surface(Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(viewportInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(EviloSpacing.Small),
                shape = MaterialTheme.shapes.small, color = scheme.surfaceContainer.copy(alpha = 0.72f)) {
                val pageNumber = (position.intValue + 1).coerceIn(1, unitCount)
                val percent = (pageNumber * 100) / unitCount.coerceAtLeast(1)
                EviloAnimatedText(if (novel) stringResource(Res.string.reader_novel_position, pageNumber, unitCount, percent)
                    else readerUnitLabel(state, position.intValue.coerceIn(0, unitCount - 1), unitCount),
                    Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                    style = MaterialTheme.typography.labelMedium, identity = listOf(work, chapter.id))
            }
        }
        if (translationOpen && active && canTranslate && translationOptions != null) {
            NovelTranslationDialog(translationOptions, originalText, displayedTranslation != null, translation != null,
                onDismiss = { translationOpen = false },
                onSwitch = { showTranslation = !showTranslation; translationOpen = false; chrome = false },
                onTranslated = { result ->
                    translation = result
                    showTranslation = true
                    translationOpen = false
                    chrome = false
                })
        }
        if (pageJumpOpen) {
            ReaderPageJumpDialog(
                currentPage = (position.intValue + 1).coerceIn(1, unitCount.coerceAtLeast(1)),
                pageCount = unitCount,
                onDismiss = { pageJumpOpen = false },
                onConfirm = { page ->
                    pageJumpOpen = false
                    goTo(page - 1)
                },
            )
        }
    }
}

@Composable
private fun ReaderUnit(state: MediaBrowserState, unit: Int, session: MediaSourceSession, images: SessionImages,
    settings: ReaderSettings, width: Dp, height: Dp, fixedViewport: Boolean, onTap: () -> Unit, onPluginDetails: (() -> Unit)?,
    pageFade: Boolean, attempt: (Int) -> Int, onReload: (Int) -> Unit, zoomRevision: Int,
    onZoomed: (Int, Boolean) -> Unit, imageReadiness: SnapshotStateMap<Int, ReaderImageLoad>? = null) {
    val content = state.content ?: return
    val address = remember(state.readerTextBlocks, content, unit) { readerUnitPosition(state, unit) } ?: return
    val latestTap by rememberUpdatedState(onTap)
    val tap = Modifier.pointerInput(Unit) { detectTapGestures(onTap = { latestTap() }) }
    when {
        address.kind == ReaderUnitKind.TEXT -> {
            val block = state.readerTextBlocks[address.index]
            val text = remember(content.text, block) { content.text.orEmpty().substring(block.start, block.endExclusive) }
            val modifier = if (fixedViewport) Modifier.width(width).height(height).verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
            Text(crow.evilo.ui.displayText(text), modifier.then(tap).padding(horizontal = settings.textMarginDp.dp, vertical = EviloSpacing.Small),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = settings.textSizeSp.sp,
                    lineHeight = (settings.textSizeSp * settings.textLineHeightPercent / 100f).sp), color = MaterialTheme.colorScheme.onBackground)
        }
        address.kind == ReaderUnitKind.STREAM -> {
            val stream = content.streams[address.index]
            val modifier = if (fixedViewport) Modifier.width(width).height(height) else Modifier.fillMaxWidth()
            AnimeStreamContent(
                streams = listOf(stream),
                episodeTitle = stream.title,
                session = session,
                onTap = onTap,
                modifier = modifier,
            )
        }
        else -> {
            val page = content.images[address.index]
            val wholePage = settings.fit == ReaderFit.PAGE || settings.crop == ReaderCrop.EDGE
            val chapter = state.chapters.getOrNull(state.chapterIndex ?: -1) ?: return
            val modifier = when {
                wholePage || fixedViewport -> Modifier.width(width).height(height)
                else -> Modifier.fillMaxWidth()
            }
            ReaderPageImage(page.imageUrl, page.headers, images,
                stringResource(Res.string.image_page_description, chapter.title, page.index + 1),
                modifier, width, height, wholePage, page.index + 1, onPluginDetails,
                chapter.title, attempt(address.index), onReload = { onReload(address.index) },
                onTap = onTap, pageFade = pageFade, crop = settings.crop,
                identity = listOf(chapter.id, address.index, settings.fit, settings.crop, settings.layout, settings.direction, width, height, attempt(address.index), zoomRevision),
                fixedViewport = fixedViewport, onZoomed = { onZoomed(address.index, it) },
                sourceIndex = address.index, imageReadiness = imageReadiness)
        }
    }
}

@Composable
private fun ReaderPageImage(url: String?, headers: Map<String, String>, images: SessionImages, description: String,
    modifier: Modifier, width: Dp, height: Dp, wholePage: Boolean, pageNumber: Int, onPluginDetails: (() -> Unit)?,
    chapterTitle: String, attempt: Int, onReload: () -> Unit, onTap: () -> Unit, pageFade: Boolean,
    crop: ReaderCrop, identity: Any, fixedViewport: Boolean, onZoomed: (Boolean) -> Unit,
    sourceIndex: Int, imageReadiness: SnapshotStateMap<Int, ReaderImageLoad>?) {
    val active = LocalEviloPageActive.current
    var actions by remember(images, url, headers) { mutableStateOf(false) }
    var zoomed by remember(identity) { mutableStateOf(false) }
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }
    val heightPx = with(density) { height.roundToPx() }
    val request = remember(url, headers, images, attempt, widthPx, heightPx, wholePage) {
        readerImageRequest(images, url, headers, attempt, widthPx, heightPx, wholePage)
    }
    val load = remember(imageReadiness, request, sourceIndex) {
        if (imageReadiness != null) ReaderImageLoad(unavailable = request == null) else null
    }
    val drawingRequest = remember(request, load) {
        if (request == null || load == null) request else request.newBuilder().listener(
            onStart = { load.unavailable = false; load.decoded = false; load.drawn = false },
            // Coil rethrows cancellation without publishing a painter error.
            onCancel = { load.unavailable = true },
            onError = { _, _ -> load.unavailable = true },
        ).build()
    }
    if (load != null && imageReadiness != null) DisposableEffect(load, imageReadiness, sourceIndex) {
        imageReadiness[sourceIndex] = load
        onDispose { if (imageReadiness[sourceIndex] === load) imageReadiness.remove(sourceIndex) }
    }
    val readingDraw = if (load == null) Modifier else Modifier.drawWithContent {
        drawContent()
        if (load.decoded && size.width > 0f && size.height > 0f) load.drawn = true
    }
    ReaderImageGestureSurface(identity, active, modifier, onTap, onLongPress = { actions = true },
        onZoomed = { zoomed = it; onZoomed(it) }) {
        val imageModifier = when {
            wholePage -> Modifier.fillMaxSize()
            fixedViewport -> Modifier.width(width).height(height).verticalScroll(rememberScrollState(), enabled = active && !zoomed)
            else -> Modifier.fillMaxWidth()
        }
        androidx.compose.runtime.key(load) {
            EviloAsyncImage(drawingRequest, images.loader, description, imageModifier.then(readingDraw), naturalSize = !wholePage,
                contentScale = if (crop == ReaderCrop.EDGE && wholePage) ContentScale.Crop else ContentScale.Fit,
                presentation = ImagePresentation.PAGE, onRetry = onReload, address = url, pageNumber = pageNumber,
                onPluginDetails = onPluginDetails, pageFade = pageFade,
                onDecodedImage = load?.let { entry -> { image ->
                    entry.decoded = image != null
                    if (image == null) entry.drawn = false
                } })
        }
    }
    if (actions && active) ReaderImageActionsSheet(images, request, pageNumber, chapterTitle,
        onDismiss = { actions = false }, onReload = onReload)
}

/** Floating restore-chrome action while reader controls are hidden. */
@Composable
internal fun ReaderShowControlsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(EviloLayout.MinimumTouchTarget),
    ) {
        Icon(EviloIcons.Tune, stringResource(Res.string.reader_show_controls), tint = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
internal fun ReaderTtsFloatingBar(
    speaking: Boolean,
    ratePercent: Int,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = androidx.compose.foundation.shape.CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = androidx.compose.foundation.BorderStroke(EviloLayout.BorderWidth, scheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = EviloSpacing.Medium, end = EviloSpacing.ExtraSmall, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
        ) {
            Icon(EviloIcons.VolumeUp, null, tint = scheme.primary)
            Text(
                text = stringResource(if (speaking) Res.string.tts_speaking else Res.string.tts_paused, ratePercent),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurface,
                // Reserve both touch targets before wrapping the status at large font scales.
                modifier = Modifier.weight(1f, fill = false).padding(horizontal = EviloSpacing.ExtraSmall),
            )
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(
                    if (speaking) EviloIcons.Pause else EviloIcons.Play,
                    stringResource(if (speaking) Res.string.tts_pause else Res.string.tts_play),
                )
            }
            IconButton(
                onClick = onStop,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Stop, stringResource(Res.string.tts_stop))
            }
        }
    }
}

/** Each chapter starts full-screen: controls and system bars are hidden until the reader is tapped. */
@Composable
internal fun rememberReaderChrome(chapterId: String): MutableState<Boolean> = remember(chapterId) { mutableStateOf(false) }

/** Recovery notice for failed library position restore or persistence. */
@Composable
internal fun ReaderRecoveryNotice(loadFailed: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
        Column(Modifier.padding(EviloSpacing.Medium).verticalScroll(rememberScrollState())) {
            Text(stringResource(if (loadFailed) Res.string.library_position_load_failed else Res.string.reader_resume_failed))
            androidx.compose.material3.TextButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) { Text(stringResource(Res.string.source_retry)) }
        }
    }
}
