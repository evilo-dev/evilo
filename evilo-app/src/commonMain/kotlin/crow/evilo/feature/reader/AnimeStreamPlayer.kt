package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import crow.evilo.app.resources.*
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloTransitionInput
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

private enum class AnimeInfoTab { EPISODES, COMMENTS }

internal enum class AnimePlayerKeyAction {
    EXIT_FULLSCREEN,
    TOGGLE_PLAY_PAUSE,
    SEEK_BACKWARD,
    SEEK_FORWARD,
    TOGGLE_MUTE,
    TOGGLE_FULLSCREEN,
}

internal fun resolveAnimePlayerKeyAction(
    key: Key,
    active: Boolean,
    overlayOpen: Boolean,
    fullscreen: Boolean,
    hasModifier: Boolean = false,
    textInputFocused: Boolean = false,
): AnimePlayerKeyAction? {
    if (!active || overlayOpen || hasModifier || textInputFocused) return null
    return when (key) {
        Key.Escape -> if (fullscreen) AnimePlayerKeyAction.EXIT_FULLSCREEN else null
        Key.Spacebar, Key.K -> AnimePlayerKeyAction.TOGGLE_PLAY_PAUSE
        Key.DirectionLeft, Key.J -> AnimePlayerKeyAction.SEEK_BACKWARD
        Key.DirectionRight, Key.L -> AnimePlayerKeyAction.SEEK_FORWARD
        Key.M -> AnimePlayerKeyAction.TOGGLE_MUTE
        Key.F -> AnimePlayerKeyAction.TOGGLE_FULLSCREEN
        else -> null
    }
}

/** Shared top bar for platform video surfaces and the theatre fallback. */
@Composable
internal fun AnimeStreamTopBar(
    title: String,
    fullscreen: Boolean,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
            Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSettings, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
            Icon(EviloIcons.Settings, stringResource(Res.string.anime_player_settings), tint = Color.White)
        }
        IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
            Icon(
                imageVector = if (fullscreen) EviloIcons.FullscreenExit else EviloIcons.Fullscreen,
                contentDescription = stringResource(
                    if (fullscreen) Res.string.anime_fullscreen_exit else Res.string.anime_fullscreen_enter,
                ),
                tint = Color.White,
            )
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun AnimePlayerScreen(
    experienceStore: ReaderExperienceStore,
    libraryWork: MediaLibraryWorkSnapshot?,
    state: MediaBrowserState,
    session: MediaSourceSession,
    settings: ReaderSettings,
    onChapter: (Int) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAccess: () -> Unit = {},
    onAccessInteraction: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    library: MediaLibraryStore? = null,
) {
    val active = LocalEviloPageActive.current
    val chapterIndex = state.chapterIndex ?: return
    val chapter = state.chapters.getOrNull(chapterIndex) ?: return
    val streams = state.content?.streams.orEmpty()
    val workTitle = state.selectedItem?.title.orEmpty()

    val playback = remember(session, libraryWork?.key, chapter.itemId, chapter.id, state.accountGeneration, active) {
        VideoPlaybackSession()
    }
    var autoNext by rememberSaveable { mutableStateOf(true) }
    val selectedStreamIndex = playback.streamIndex
    val controller = playback.controller
    val activeStreamIndex = if (streams.isEmpty()) 0 else selectedStreamIndex.coerceIn(0, streams.lastIndex)
    val activeStream = streams.getOrNull(activeStreamIndex)

    val approvedRequest = remember(activeStream, session, controller) {
        activeStream?.let { approvedPlaybackRequest(it, session::approveStreamRequest) }
    }
    val externalUrl = remember(activeStream, session, controller) {
        externalPlaybackUrl(activeStream, session::externalStreamUrl)
    }

    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    val toggleControlsLabel = stringResource(Res.string.reader_toggle_controls)
    var settingsSheetOpen by remember { mutableStateOf(false) }
    var episodesSheetOpen by remember { mutableStateOf(false) }
    var episodeSearchFocused by remember { mutableStateOf(false) }
    var keepScreenOn by rememberSaveable(settings.keepScreenOn) { mutableStateOf(settings.keepScreenOn) }
    var seekFeedback by remember { mutableStateOf<Int?>(null) }
    var seekFeedbackToken by remember { mutableIntStateOf(0) }
    var activeTab by rememberSaveable(state.selectedItem?.id) { mutableStateOf(AnimeInfoTab.EPISODES) }

    val supportsComments = remember(session, state.content) {
        session.source.descriptor.extensions["evilo.comments.supported"].equals("true", ignoreCase = true) ||
            state.content?.extensions?.containsKey("evilo.comments") == true ||
            session.pluginConfiguration.entries.any { it.id.contains("comment", ignoreCase = true) }
    }
    val comments = remember(state.content?.extensions?.get("evilo.comments")) {
        parseAnimeComments(state.content?.extensions?.get("evilo.comments"))
    }
    LaunchedEffect(supportsComments) {
        if (!supportsComments && activeTab == AnimeInfoTab.COMMENTS) activeTab = AnimeInfoTab.EPISODES
    }

    val uriHandler = LocalUriHandler.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)
    val platformFailure = stringResource(Res.string.reader_platform_failed)
    val copiedNotice = stringResource(Res.string.anime_stream_url_copied)

    val resumeError = stringResource(Res.string.video_resume_error)
    LaunchedEffect(playback, active) {
        if (active && !playback.ready) {
            try {
                playback.restore(chapter.id, libraryWork?.let { experienceStore.loadLibraryPosition(it.key) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                playback.restore(chapter.id, null, writable = false)
                toasts.show(resumeError, title = errorTitle, error = true)
            }
        }
    }
    fun saveProgress(force: Boolean = true) {
        if (libraryWork == null) return
        val now = Clock.System.now().toEpochMilliseconds()
        if (!playback.takeProgress(controller, now, force)) return
        experienceStore.recordVideo(libraryWork, chapter.id, now,
            controller.positionMs, controller.durationMs, controller.ended)
    }
    val selectStream: (Int) -> Unit = {
        if (it in streams.indices && it != activeStreamIndex) {
            if (controller.isPlaying) controller.onSamplePosition?.invoke()
            saveProgress()
            experienceStore.flushLibraryWrites()
            playback.select(it)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(controller, lifecycle, active) {
        fun pauseAndFlush() {
            controller.pause()
            saveProgress()
            experienceStore.flushLibraryWrites()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) pauseAndFlush()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            pauseAndFlush()
        }
    }
    LaunchedEffect(controller, active) {
        if (active && libraryWork != null) snapshotFlow {
            Triple(controller.positionMs, controller.playWhenReady, controller.seekRevision)
        }.collect { (_, playWhenReady, _) ->
            saveProgress(force = false)
            if (!playWhenReady) experienceStore.flushLibraryWrites()
        }
    }

    val openExternal: () -> Unit = {
        try {
            uriHandler.openUri(externalUrl ?: error("Stream URL is unavailable."))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            toasts.show(
                (failure.message ?: failure.toString()).take(2000),
                title = errorTitle,
                error = true,
            )
        }
    }

    val copyStreamUrl: () -> Unit = {
        val url = externalUrl
        if (!url.isNullOrBlank()) {
            clipboard.setText(AnnotatedString(url))
            toasts.show(copiedNotice)
        }
    }

    // Auto-hide controls after 3.5s while playing.
    val playing = controller.isPlaying && controller.playWhenReady
    LaunchedEffect(controlsVisible, playing, settingsSheetOpen, episodesSheetOpen) {
        if (controlsVisible && playing && !settingsSheetOpen && !episodesSheetOpen) {
            delay(3500L)
            controlsVisible = false
        }
    }

    // Brief seek badge feedback.
    LaunchedEffect(seekFeedbackToken) {
        if (seekFeedback != null) {
            delay(750L)
            seekFeedback = null
        }
    }

    // Apply orientation & keep-screen-on via ReaderPlatformEffects.
    val platformEffects = rememberReaderPlatformEffects()
    val effectivePlatformSettings = remember(settings, fullscreen, keepScreenOn) {
        settings.copy(
            keepScreenOn = keepScreenOn,
            orientation = if (fullscreen) ReaderOrientation.LANDSCAPE else settings.orientation,
        )
    }
    ReaderPlatformLease(platformEffects, effectivePlatformSettings, active = active) {
        toasts.show(platformFailure, error = true)
    }

    // Hide system bars in fullscreen mode.
    val systemBars = rememberReaderSystemBarsEffects()
    ReaderSystemBarsEffect(
        effects = systemBars,
        active = active,
        visible = !fullscreen || controlsVisible,
    ) {
        toasts.show(platformFailure, error = true)
    }

    // Back exits fullscreen first.
    if (!LocalInspectionMode.current) {
        BackHandler(enabled = active && fullscreen) { fullscreen = false }
    }

    val colors = MaterialTheme.colorScheme
    val projection = remember(state.chapters) { chapterGroups(state.chapters) }
    val markReadScope = rememberCoroutineScope()
    val episodeReadFailure = stringResource(Res.string.episode_watched_change_error)
    val readState = rememberChapterReadState(
        library = library,
        work = libraryWork?.key,
        scope = markReadScope,
        onFailure = { toasts.show(episodeReadFailure, error = true) },
    )
    LaunchedEffect(controller, controller.ended) {
        if (playback.consumeEnd(controller)) {
            val completedChapterId = chapter.id
            markReadScope.launch {
                recordChapterCompleted(library, libraryWork?.key, completedChapterId) {
                    toasts.show(episodeReadFailure, error = true)
                }
            }
            saveProgress()
            experienceStore.flushLibraryWrites()
            if (active && autoNext && !state.busy && state.error == null && !settingsSheetOpen &&
                !episodesSheetOpen && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                projection.nextEpisode(chapterIndex)?.let(onChapter)
            }
        }
    }
    var selectedGroup by remember(state.selectedItem?.id, chapterIndex) {
        mutableStateOf(projection.groupFor(chapterIndex))
    }
    val effectiveGroup = effectiveChapterGroup(projection.groups, selectedGroup)
    val groupEntries = remember(projection, effectiveGroup) { projection.entriesFor(effectiveGroup) }

    val triggerSeekFeedback: (Int) -> Unit = { seconds ->
        controller.seekBy(seconds * 1000L)
        seekFeedback = seconds
        seekFeedbackToken++
    }

    val handleBack: () -> Unit = {
        if (fullscreen) fullscreen = false else onBack()
    }

    androidx.compose.runtime.SideEffect {
        controller.controlsVisible = controlsVisible
        controller.overlayObscured = settingsSheetOpen || episodesSheetOpen || state.access.isNotEmpty() || !active
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val action = resolveAnimePlayerKeyAction(
                    key = event.key,
                    active = active,
                    overlayOpen = settingsSheetOpen || episodesSheetOpen,
                    fullscreen = fullscreen,
                    hasModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
                    textInputFocused = episodeSearchFocused,
                ) ?: return@onPreviewKeyEvent false
                if (!controller.inlineSupported && action != AnimePlayerKeyAction.EXIT_FULLSCREEN &&
                    action != AnimePlayerKeyAction.TOGGLE_FULLSCREEN) return@onPreviewKeyEvent false
                when (action) {
                    AnimePlayerKeyAction.EXIT_FULLSCREEN -> fullscreen = false
                    AnimePlayerKeyAction.TOGGLE_PLAY_PAUSE -> {
                        controller.togglePlayPause()
                        controlsVisible = true
                    }
                    AnimePlayerKeyAction.SEEK_BACKWARD -> {
                        triggerSeekFeedback(-10)
                        controlsVisible = true
                    }
                    AnimePlayerKeyAction.SEEK_FORWARD -> {
                        triggerSeekFeedback(10)
                        controlsVisible = true
                    }
                    AnimePlayerKeyAction.TOGGLE_MUTE -> {
                        controller.setMuted(!controller.muted)
                        controlsVisible = true
                    }
                    AnimePlayerKeyAction.TOGGLE_FULLSCREEN -> {
                        fullscreen = !fullscreen
                        controlsVisible = true
                    }
                }
                true
            },
        color = if (fullscreen) Color.Black else colors.background,
        contentColor = if (fullscreen) Color.White else colors.onBackground,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Black status-bar safe area above video in portrait mode so it looks native.
            if (!fullscreen) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .windowInsetsPadding(WindowInsets.statusBars),
                )
            }

            // When the platform renders a browser-native video surface above the canvas,
            // keep Back / Settings / Fullscreen in a dedicated top bar outside the video bounds.
            if (controller.inlineSupported && controller.usesNativeControls) {
                AnimeStreamTopBar(
                    title = chapter.title,
                    fullscreen = fullscreen,
                    onBack = handleBack,
                    onSettings = { settingsSheetOpen = true },
                    onToggleFullscreen = { fullscreen = !fullscreen },
                    modifier = Modifier
                        .background(Color.Black)
                        .then(
                            if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            else Modifier,
                        ),
                )
            }

            // Video Player Viewport
            val playerModifier = if (fullscreen) {
                if (controller.inlineSupported && controller.usesNativeControls) Modifier.fillMaxWidth().weight(1f)
                else Modifier.fillMaxSize()
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            }

            Box(
                modifier = playerModifier.background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.content == null && state.error != null -> {
                        EviloRetryState(
                            title = stringResource(Res.string.source_content_failed),
                            description = stringResource(Res.string.source_load_failed_hint),
                            onRetry = onRetry,
                            modifier = Modifier.padding(EviloSpacing.Large),
                        )
                    }
                    state.content == null || state.busy || !playback.ready || !active -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                    activeStream == null -> {
                        AnimeTheatreFallback(
                            episodeTitle = chapter.title,
                            streamTitle = null,
                            message = stringResource(Res.string.anime_no_stream),
                            onOpenExternal = null,
                            onCopyUrl = null,
                        )
                    }
                    else -> {
                        val renderedInline = if (approvedRequest != null && controller.errorMessage == null) {
                            key(controller) {
                                PlatformInlineVideoSurface(
                                    url = approvedRequest.url,
                                    headers = approvedRequest.headers,
                                    title = chapter.title,
                                    controller = controller,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            false
                        }
                        controller.inlineSupported = renderedInline

                        if (!renderedInline) {
                            AnimeTheatreFallback(
                                episodeTitle = chapter.title,
                                streamTitle = activeStream.title,
                                onRetry = if (controller.errorMessage != null || approvedRequest == null)
                                    ({ playback.retry() }) else null,
                                message = controller.errorMessage ?: controller.fallbackHint ?: stringResource(
                                    if (approvedRequest == null) Res.string.video_unapproved
                                    else Res.string.source_external_player_description
                                ),
                                onOpenExternal = if (externalUrl != null) openExternal else null,
                                onCopyUrl = if (externalUrl != null) copyStreamUrl else null,
                            )
                        }

                        // Gesture capture layer (single tap toggles overlay, double-tap left/right seeks -10s/+10s).
                        if (renderedInline && !controller.usesNativeControls) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .toggleReaderChromeSemantics(active, toggleControlsLabel) {
                                        controlsVisible = !controlsVisible
                                        true
                                    }
                                    .pointerInput(controller) {
                                        detectTapGestures(
                                            onTap = { controlsVisible = !controlsVisible },
                                            onDoubleTap = { offset ->
                                                val half = size.width / 2f
                                                if (offset.x < half) triggerSeekFeedback(-10)
                                                else triggerSeekFeedback(10)
                                            },
                                        )
                                    },
                            ) {
                                // Double-tap seek feedback badge
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = seekFeedback != null,
                                    enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.85f),
                                    exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.85f),
                                    modifier = Modifier
                                        .align(
                                            if ((seekFeedback ?: 0) < 0) Alignment.CenterStart else Alignment.CenterEnd,
                                        )
                                        .padding(horizontal = 36.dp),
                                ) {
                                    val delta = seekFeedback ?: 0
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.72f),
                                        contentColor = Color.White,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (delta < 0) EviloIcons.Replay10 else EviloIcons.Forward10,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = if (delta < 0) "${delta}s" else "+${delta}s",
                                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                            )
                                        }
                                    }
                                }

                                // Buffering spinner when overlay is hidden
                                if (controller.isBuffering && controller.playWhenReady && !controlsVisible) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        modifier = Modifier.align(Alignment.Center).size(40.dp),
                                    )
                                }

                                // Rich Custom Player Overlay
                                AnimePlayerOverlay(
                                    visible = controlsVisible,
                                    fullscreen = fullscreen,
                                    episodeTitle = chapter.title,
                                    streams = streams,
                                    activeStreamIndex = activeStreamIndex,
                                    controller = controller,
                                    onBack = handleBack,
                                    onSelectStream = selectStream,
                                    onOpenSettings = { settingsSheetOpen = true },
                                    onOpenEpisodes = { episodesSheetOpen = true },
                                    onOpenExternal = if (externalUrl != null) openExternal else null,
                                    onToggleFullscreen = { fullscreen = !fullscreen },
                                    onSeekBy = triggerSeekFeedback,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else if (!renderedInline) {
                            // Minimal top bar over theatre fallback so user can always go back or open settings.
                            AnimeStreamTopBar(
                                title = chapter.title,
                                fullscreen = fullscreen,
                                onBack = handleBack,
                                onSettings = { settingsSheetOpen = true },
                                onToggleFullscreen = { fullscreen = !fullscreen },
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                                        ),
                                    )
                                    .then(
                                        if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                        else Modifier,
                                    ),
                            )
                        }
                    }
                }

                if (state.access.isNotEmpty()) {
                    PluginAccessNotice(
                        state = state,
                        configuration = session.pluginConfiguration,
                        onAccess = onAccess,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = EviloLayout.PageStateMaxWidth)
                            .padding(EviloSpacing.Large),
                        onInteraction = onAccessInteraction,
                    )
                }
            }

            // Below-Player Content Area (Portrait / Normal Mode only)
            if (!fullscreen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(colors.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                ) {
                    // Header: Work title + Current episode subtitle + Episode count pill
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            Text(
                                text = workTitle.ifBlank { chapter.title },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = colors.secondaryContainer,
                                contentColor = colors.onSecondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(Res.string.anime_episodes_count, state.chapters.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Dynamic Tabs: Episodes always; Comments ONLY when supported by plugin
                    if (supportsComments) {
                        val tabs = listOf(AnimeInfoTab.EPISODES, AnimeInfoTab.COMMENTS)
                        PrimaryTabRow(
                            selectedTabIndex = tabs.indexOf(activeTab).coerceAtLeast(0),
                            containerColor = colors.background,
                        ) {
                            Tab(
                                selected = activeTab == AnimeInfoTab.EPISODES,
                                onClick = { activeTab = AnimeInfoTab.EPISODES },
                                text = { Text(stringResource(Res.string.anime_tab_episodes)) },
                                icon = { Icon(EviloIcons.Episodes, null, Modifier.size(18.dp)) },
                            )
                            Tab(
                                selected = activeTab == AnimeInfoTab.COMMENTS,
                                onClick = { activeTab = AnimeInfoTab.COMMENTS },
                                text = { Text(stringResource(Res.string.anime_tab_comments)) },
                                icon = { Icon(EviloIcons.Comment, null, Modifier.size(18.dp)) },
                            )
                        }
                    } else {
                        HorizontalDivider(color = colors.outlineVariant)
                    }

                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            fadeIn(EviloMotion.componentSpec()).togetherWith(fadeOut(EviloMotion.exitSpec()))
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        label = "anime-info-tab",
                    ) { tab ->
                        when (tab) {
                            AnimeInfoTab.EPISODES -> AnimeEpisodesPanel(
                                projection = projection,
                                effectiveGroup = effectiveGroup,
                                entries = groupEntries,
                                currentChapterIndex = chapterIndex,
                                busy = state.busy,
                                streams = streams,
                                activeStreamIndex = activeStreamIndex,
                                onSelectGroup = { selectedGroup = it },
                                onSelectEpisode = onChapter,
                                onSelectStream = selectStream,
                                modifier = Modifier.fillMaxSize().eviloTransitionInput(active && tab == activeTab),
                                readState = readState,
                                onSearchFocusChange = { episodeSearchFocused = it && tab == activeTab },
                            )
                            AnimeInfoTab.COMMENTS -> AnimeCommentsPanel(
                                comments = comments,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (settingsSheetOpen && active) {
        AnimePlayerSettingsSheet(
            controller = controller,
            streams = streams,
            activeStreamIndex = activeStreamIndex,
            keepScreenOn = keepScreenOn,
            hasExternalUrl = externalUrl != null,
            onSelectStream = selectStream,
            onKeepScreenOnChange = { keepScreenOn = it },
            autoNext = autoNext,
            onAutoNextChange = { autoNext = it },
            onOpenExternal = {
                settingsSheetOpen = false
                openExternal()
            },
            onDismiss = { settingsSheetOpen = false },
        )
    }

    if (episodesSheetOpen && active) {
        ReaderChapterPicker(
            state = state,
            onSelect = {
                episodesSheetOpen = false
                onChapter(it)
            },
            onDismiss = { episodesSheetOpen = false },
            library = library,
            work = libraryWork?.key,
        )
    }
}
