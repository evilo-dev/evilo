package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import kotlin.time.Clock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloSheetAppearance
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal enum class VideoScaleMode { FIT, FILL, ZOOM }

@Stable
internal class AnimeVideoController(val startPositionMs: Long = 0L, val startPlaying: Boolean = true) {
    var ended by mutableStateOf(false)
        private set

    fun markEnded() {
        if (ended || errorMessage != null) return
        ended = true
        isPlaying = false
        isBuffering = false
        if (durationMs > 0) positionMs = durationMs
    }

    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(true)
    var positionMs by mutableLongStateOf(startPositionMs)
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var playbackSpeed by mutableFloatStateOf(1f)
        internal set
    private var _muted by mutableStateOf(false)
    val muted: Boolean get() = _muted
    private var _scaleMode by mutableStateOf(VideoScaleMode.FIT)
    val scaleMode: VideoScaleMode get() = _scaleMode
    var errorMessage by mutableStateOf<String?>(null)
    var inlineSupported by mutableStateOf(false)

    internal var onPlay: (() -> Unit)? = null
    internal var onPause: (() -> Unit)? = null
    internal var onSeekTo: ((Long) -> Unit)? = null
    internal var onSetSpeed: ((Float) -> Unit)? = null
    internal var onSetMuted: ((Boolean) -> Unit)? = null
    internal var onSetScaleMode: ((VideoScaleMode) -> Unit)? = null

    fun play() {
        if (ended) seekTo(0L)
        onPlay?.invoke()
    }

    fun pause() {
        onPause?.invoke()
    }

    fun togglePlayPause() {
        if (isPlaying) pause() else play()
    }

    fun seekTo(ms: Long) {
        ended = false
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        onSeekTo?.invoke(target)
    }

    fun seekBy(deltaMs: Long) {
        seekTo(positionMs + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4f)
        playbackSpeed = clamped
        onSetSpeed?.invoke(clamped)
    }

    fun setMuted(muted: Boolean) {
        _muted = muted
        onSetMuted?.invoke(muted)
    }

    fun setScaleMode(mode: VideoScaleMode) {
        _scaleMode = mode
        onSetScaleMode?.invoke(mode)
    }

    fun resetForSource() {
        isPlaying = false
        isBuffering = true
        ended = false
        positionMs = startPositionMs
        durationMs = 0L
        bufferedMs = 0L
        errorMessage = null
    }
}

/**
 * Platform-specific inline video player surface.
 * Returns true when an inline player is rendered on this platform; false falls back to the
 * sleek 16:9 theatre placeholder with external-player launch and stream URL copy.
 */
@Composable
internal expect fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier = Modifier,
): Boolean

private enum class AnimeInfoTab { EPISODES, COMMENTS }

private data class AnimeCommentItem(
    val author: String,
    val content: String,
    val date: String,
)

private val AnimeCommentsJson = Json { ignoreUnknownKeys = true; isLenient = true }

private fun parseAnimeComments(raw: String?): List<AnimeCommentItem> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val element = AnimeCommentsJson.parseToJsonElement(raw)
        val array = element as? JsonArray ?: return emptyList()
        array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val content = obj["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (content.isEmpty()) return@mapNotNull null
            val author = obj["author"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "Anonymous" }
            val date = obj["date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            AnimeCommentItem(author = author, content = content, date = date)
        }
    }.getOrDefault(emptyList())
}

internal fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0L) "$hours:$mm:$ss" else "$mm:$ss"
}

// Only the session can authorize handing a URL to another application or the clipboard.
internal fun externalPlaybackUrl(stream: MediaStream?, authorize: (MediaStream) -> String): String? {
    if (stream == null || stream.headers.isNotEmpty()) return null
    return try {
        authorize(stream).takeIf { it.isNotBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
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
        activeStream?.let { runCatching { session.approveStreamRequest(it) }.getOrNull() }
    }
    val externalUrl = remember(activeStream, session) {
        externalPlaybackUrl(activeStream, session::externalStreamUrl)
    }

    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var settingsSheetOpen by remember { mutableStateOf(false) }
    var episodesSheetOpen by remember { mutableStateOf(false) }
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
    fun saveProgress() {
        if (libraryWork == null || !playback.takeProgress(controller)) return
        experienceStore.recordVideo(libraryWork, chapter.id, Clock.System.now().toEpochMilliseconds(),
            controller.positionMs, controller.durationMs, controller.ended)
    }
    val selectStream: (Int) -> Unit = {
        if (it in streams.indices && it != activeStreamIndex) {
            saveProgress()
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
            Triple(controller.positionMs, controller.isPlaying, controller.isBuffering)
        }.collect { (_, playing, _) ->
            saveProgress()
            if (!playing) experienceStore.flushLibraryWrites()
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
    LaunchedEffect(controlsVisible, controller.isPlaying, settingsSheetOpen, episodesSheetOpen) {
        if (controlsVisible && controller.isPlaying && !settingsSheetOpen && !episodesSheetOpen) {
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
        PredictiveBackHandler(enabled = active && fullscreen) { progress ->
            progress.collect { }
            fullscreen = false
        }
    }

    val colors = MaterialTheme.colorScheme
    val projection = remember(state.chapters) { chapterGroups(state.chapters) }
    LaunchedEffect(controller, controller.ended) {
        if (playback.consumeEnd(controller)) {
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

    Surface(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!active || event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.Escape -> if (fullscreen) { fullscreen = false; true } else false
                    Key.Spacebar -> { controller.togglePlayPause(); controlsVisible = true; true }
                    Key.DirectionLeft -> { triggerSeekFeedback(-10); true }
                    Key.DirectionRight -> { triggerSeekFeedback(10); true }
                    else -> false
                }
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

            // Video Player Viewport
            val playerModifier = if (fullscreen) {
                Modifier.fillMaxSize()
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
                                message = controller.errorMessage ?: stringResource(
                                    if (approvedRequest == null) Res.string.video_unapproved
                                    else Res.string.source_external_player_description
                                ),
                                onOpenExternal = if (externalUrl != null) openExternal else null,
                                onCopyUrl = if (externalUrl != null) copyStreamUrl else null,
                            )
                        }

                        // Gesture capture layer (single tap toggles overlay, double-tap left/right seeks -10s/+10s).
                        if (renderedInline) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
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
                                if (controller.isBuffering && !controlsVisible) {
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
                        } else {
                            // Minimal top bar over theatre fallback so user can always go back or open settings.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                                        ),
                                    )
                                    .then(
                                        if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                        else Modifier,
                                    )
                                    .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = handleBack) {
                                    Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
                                }
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { settingsSheetOpen = true }) {
                                    Icon(EviloIcons.Settings, stringResource(Res.string.anime_player_settings), tint = Color.White)
                                }
                                IconButton(onClick = { fullscreen = !fullscreen }) {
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
                                fontWeight = FontWeight.SemiBold,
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
                                modifier = Modifier.fillMaxSize(),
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
        )
    }
}

@Composable
private fun AnimePlayerOverlay(
    visible: Boolean,
    fullscreen: Boolean,
    episodeTitle: String,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    controller: AnimeVideoController,
    onBack: () -> Unit,
    onSelectStream: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenExternal: (() -> Unit)?,
    onToggleFullscreen: () -> Unit,
    onSeekBy: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(EviloMotion.componentSpec()),
        exit = fadeOut(EviloMotion.exitSpec()),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f)),
        ) {
            // Top Bar
            val topInsets = if (fullscreen) {
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            } else {
                Modifier
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent),
                        ),
                    )
                    .then(topInsets)
                    .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
            ) {
                IconButton(onClick = onBack) {
                    Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
                }
                Text(
                    text = episodeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (streams.size > 1) {
                    val activeStream = streams.getOrNull(activeStreamIndex)
                    Surface(
                        onClick = { onSelectStream((activeStreamIndex + 1) % streams.size) },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                    ) {
                        Text(
                            text = activeStream?.title ?: stringResource(Res.string.anime_stream_line),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                if (fullscreen) {
                    IconButton(onClick = onOpenEpisodes) {
                        Icon(EviloIcons.Episodes, stringResource(Res.string.anime_tab_episodes), tint = Color.White)
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(EviloIcons.Settings, stringResource(Res.string.anime_player_settings), tint = Color.White)
                }
                if (onOpenExternal != null) {
                    IconButton(onClick = onOpenExternal) {
                        Icon(EviloIcons.Link, stringResource(Res.string.anime_external_player), tint = Color.White)
                    }
                }
            }

            // Center Controls: Rewind 10s, Play/Pause pill, Forward 10s
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Surface(
                    onClick = { onSeekBy(-10) },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = EviloIcons.Replay10,
                            contentDescription = stringResource(Res.string.anime_replay_10s),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Surface(
                    onClick = { controller.togglePlayPause() },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (controller.isBuffering) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (controller.isPlaying) EviloIcons.Pause else EviloIcons.Play,
                                contentDescription = stringResource(
                                    if (controller.isPlaying) Res.string.anime_pause else Res.string.anime_play,
                                ),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Surface(
                    onClick = { onSeekBy(10) },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = EviloIcons.Forward10,
                            contentDescription = stringResource(Res.string.anime_forward_10s),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Bottom Bar: Time + MD3 Expressive Scrubber + Mute + Fullscreen
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .then(
                        if (fullscreen) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    Text(
                        text = formatVideoTime(controller.positionMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color.White,
                    )
                    AnimeVideoScrubber(
                        positionMs = controller.positionMs,
                        bufferedMs = controller.bufferedMs,
                        durationMs = controller.durationMs,
                        onSeekTo = { controller.seekTo(it) },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatVideoTime(controller.durationMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    IconButton(
                        onClick = { controller.setMuted(!controller.muted) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (controller.muted) EviloIcons.VolumeOff else EviloIcons.VolumeUp,
                            contentDescription = stringResource(
                                if (controller.muted) Res.string.anime_unmute else Res.string.anime_mute,
                            ),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (fullscreen) EviloIcons.FullscreenExit else EviloIcons.Fullscreen,
                            contentDescription = stringResource(
                                if (fullscreen) Res.string.anime_fullscreen_exit else Res.string.anime_fullscreen_enter,
                            ),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * MD3 Expressive video scrubber: thick rounded track, buffered progress indicator,
 * vertical pill thumb that morphs while dragging, floating time tooltip on drag, zero jump frames.
 */
@Composable
private fun AnimeVideoScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableIntStateOf(1) }

    val activeFraction = if (dragging) dragFraction else (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 8.dp else 5.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-track-h",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (dragging) 22.dp else 16.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-thumb-h",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (dragging) 6.dp else 4.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "scrubber-thumb-w",
    )

    val activeColor = MaterialTheme.colorScheme.primary
    val bufferedColor = Color.White.copy(alpha = 0.45f)
    val inactiveColor = Color.White.copy(alpha = 0.22f)
    val density = LocalDensity.current
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestDuration by rememberUpdatedState(durationMs)

    Box(
        modifier = modifier
            .height(36.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dur = latestDuration
                    if (dur > 0L) {
                        val frac = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        latestOnSeekTo((frac * dur).roundToLong())
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val dur = latestDuration
                        val target = (dragFraction * dur).roundToLong()
                        dragging = false
                        if (dur > 0L) latestOnSeekTo(target)
                    },
                    onDragCancel = {
                        dragging = false
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Floating time tooltip while dragging
        if (dragging && durationMs > 0L) {
            val previewMs = (dragFraction * durationMs).roundToLong()
            val tooltipX = (dragFraction * trackWidthPx).roundToInt()
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.85f),
                contentColor = Color.White,
                modifier = Modifier
                    .offset {
                        val approxHalfWidth = with(density) { 28.dp.roundToPx() }
                        IntOffset(
                            x = (tooltipX - approxHalfWidth).coerceIn(0, (trackWidthPx - approxHalfWidth * 2).coerceAtLeast(0)),
                            y = with(density) { (-34).dp.roundToPx() },
                        )
                    },
            ) {
                Text(
                    text = formatVideoTime(previewMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            val cy = size.height / 2f
            val th = trackHeight.toPx()
            val radius = CornerRadius(th / 2f, th / 2f)

            // Inactive background track
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, cy - th / 2f),
                size = Size(size.width, th),
                cornerRadius = radius,
            )
            // Buffered track
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = bufferedColor,
                    topLeft = Offset(0f, cy - th / 2f),
                    size = Size(size.width * bufferedFraction, th),
                    cornerRadius = radius,
                )
            }
            // Active played track
            val playedWidth = (size.width * activeFraction).coerceIn(0f, size.width)
            if (playedWidth > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, cy - th / 2f),
                    size = Size(playedWidth, th),
                    cornerRadius = radius,
                )
            }
            // Vertical pill thumb
            val tw = thumbWidth.toPx()
            val tHeight = thumbHeight.toPx()
            val thumbX = playedWidth.coerceIn(tw / 2f, (size.width - tw / 2f).coerceAtLeast(tw / 2f))
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbX - tw / 2f, cy - tHeight / 2f),
                size = Size(tw, tHeight),
                cornerRadius = CornerRadius(tw / 2f, tw / 2f),
            )
        }
    }
}

@Composable
private fun AnimeTheatreFallback(
    episodeTitle: String,
    streamTitle: String?,
    message: String,
    onOpenExternal: (() -> Unit)?,
    onCopyUrl: (() -> Unit)?,
    onRetry: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        modifier = Modifier.padding(horizontal = EviloSpacing.Large, vertical = EviloSpacing.Medium),
    ) {
        Surface(
            shape = CircleShape,
            color = colors.primaryContainer.copy(alpha = 0.9f),
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = EviloIcons.Play,
                    contentDescription = episodeTitle,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = streamTitle?.takeIf { it.isNotBlank() } ?: episodeTitle,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null || onOpenExternal != null || onCopyUrl != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                if (onRetry != null) {
                    Button(onClick = onRetry) { Text(stringResource(Res.string.app_retry)) }
                }
                if (onOpenExternal != null) {
                    Button(onClick = onOpenExternal) {
                        Icon(EviloIcons.Play, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.anime_external_player))
                    }
                }
                if (onCopyUrl != null) {
                    OutlinedButton(onClick = onCopyUrl) {
                        Text(stringResource(Res.string.anime_copy_stream_url), color = Color.White)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimeEpisodesPanel(
    projection: ChapterGroups,
    effectiveGroup: ChapterGroupId?,
    entries: List<ChapterEntry>,
    currentChapterIndex: Int,
    busy: Boolean,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    onSelectGroup: (ChapterGroupId) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    onSelectStream: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
    ) {
        if (streams.size > 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EviloSpacing.Large)
                    .padding(top = EviloSpacing.Medium),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Text(
                    text = stringResource(Res.string.anime_stream_line),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    streams.forEachIndexed { idx, stream ->
                        val selected = idx == activeStreamIndex
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectStream(idx) },
                            label = { Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (selected) {
                                { Icon(EviloIcons.Check, null, Modifier.size(16.dp)) }
                            } else null,
                        )
                    }
                }
            }
        }

        if (projection.groups.size > 1) {
            ChapterGroupSelector(
                groups = projection.groups,
                selectedGroup = effectiveGroup,
                onSelect = onSelectGroup,
                enabled = !busy,
                modifier = Modifier.padding(top = if (streams.size > 1) 0.dp else EviloSpacing.Medium),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EviloSpacing.Large)
                .padding(
                    top = if (projection.groups.size > 1 || streams.size > 1) 0.dp else EviloSpacing.Medium,
                    bottom = EviloSpacing.ExtraLarge,
                ),
        ) {
            val columns = when {
                maxWidth >= 840.dp -> 6
                maxWidth >= 600.dp -> 5
                maxWidth >= 420.dp -> 4
                else -> 3
            }
            val spacing = EviloSpacing.Small
            val rows = remember(entries, columns) { entries.chunked(columns) }
            Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                rows.forEach { rowEntries ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                    ) {
                        rowEntries.forEach { entry ->
                            val selected = entry.sourceIndex == currentChapterIndex
                            val bg by animateColorAsState(
                                targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-bg",
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-fg",
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
                                animationSpec = EviloMotion.componentSpec(),
                                label = "episode-border",
                            )
                            val label = if (effectiveGroup == null) entry.chapter.title else entry.displayTitle
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .border(EviloLayout.BorderWidth, borderColor, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !busy && !selected) { onSelectEpisode(entry.sourceIndex) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        repeat(columns - rowEntries.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeCommentsPanel(
    comments: List<AnimeCommentItem>,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    if (comments.isEmpty()) {
        Box(
            modifier = modifier.padding(EviloSpacing.Large),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            ) {
                Icon(
                    imageVector = EviloIcons.Comment,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = stringResource(Res.string.anime_comments_empty),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(Res.string.anime_comments_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            items(comments) { comment ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(EviloSpacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = comment.author,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (comment.date.isNotBlank()) {
                                Text(
                                    text = comment.date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = comment.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AnimePlayerSettingsSheet(
    controller: AnimeVideoController,
    streams: List<MediaStream>,
    activeStreamIndex: Int,
    keepScreenOn: Boolean,
    hasExternalUrl: Boolean,
    onSelectStream: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    autoNext: Boolean,
    onAutoNextChange: (Boolean) -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val scaleOptions = listOf(
        VideoScaleMode.FIT to Res.string.anime_scale_fit,
        VideoScaleMode.FILL to Res.string.anime_scale_fill,
        VideoScaleMode.ZOOM to Res.string.anime_scale_zoom,
    )
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = EviloSheetAppearance.containerColor,
            contentColor = EviloSheetAppearance.contentColor,
            scrimColor = EviloSheetAppearance.scrimColor,
            dragHandle = { EviloSheetAppearance.DragHandle() },
            tonalElevation = 0.dp,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            ) {
                Text(
                    text = stringResource(Res.string.anime_player_settings),
                    style = MaterialTheme.typography.titleLarge,
                )

                // Playback Speed
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = EviloSheetAppearance.groupColor,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Text(
                            text = stringResource(Res.string.anime_playback_speed),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            speeds.forEach { speed ->
                                val selected = kotlin.math.abs(controller.playbackSpeed - speed) < 0.01f
                                FilterChip(
                                    selected = selected,
                                    onClick = { controller.setSpeed(speed) },
                                    label = { Text("${speed}x") },
                                    leadingIcon = if (selected) {
                                        { Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }
                                    } else null,
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )

                        // Video Scale
                        Text(
                            text = stringResource(Res.string.anime_video_scale),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            scaleOptions.forEachIndexed { idx, (mode, labelRes) ->
                                SegmentedButton(
                                    selected = controller.scaleMode == mode,
                                    onClick = { controller.setScaleMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, scaleOptions.size),
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(labelRes), textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }

                // Stream/Line selector if > 1
                if (streams.size > 1) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = EviloSheetAppearance.groupColor,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        ) {
                            Text(
                                text = stringResource(Res.string.anime_stream_line),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                streams.forEachIndexed { idx, stream ->
                                    val selected = idx == activeStreamIndex
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectStream(idx) },
                                        label = { Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = if (selected) {
                                            { Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }
                                        } else null,
                                    )
                                }
                            }
                        }
                    }
                }

                // Keep screen on + External Player
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = EviloSheetAppearance.groupColor,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = EviloLayout.MinimumTouchTarget)
                                .toggleable(
                                    value = keepScreenOn,
                                    role = Role.Switch,
                                    onValueChange = onKeepScreenOnChange,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = stringResource(Res.string.reader_keep_screen_on),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = keepScreenOn, onCheckedChange = null)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = EviloLayout.MinimumTouchTarget)
                                .toggleable(
                                    value = autoNext,
                                    role = Role.Switch,
                                    onValueChange = onAutoNextChange,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Text(
                                text = stringResource(Res.string.video_auto_next),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = autoNext, onCheckedChange = null)
                        }
                        if (hasExternalUrl) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = EviloSpacing.ExtraSmall),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            FilledTonalButton(
                                onClick = onOpenExternal,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(EviloIcons.Link, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(Res.string.anime_external_player))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact inline stream player for mixed chapters that embed a stream unit alongside text/images.
 */
@Composable
internal fun AnimeStreamContent(
    streams: List<MediaStream>,
    episodeTitle: String,
    session: MediaSourceSession,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (streams.isEmpty()) return
    var selectedIndex by remember(streams) { mutableIntStateOf(0) }
    val activeIndex = selectedIndex.coerceIn(0, streams.lastIndex)
    val activeStream = streams[activeIndex]
    val approvedRequest = remember(activeStream, session) {
        runCatching { session.approveStreamRequest(activeStream) }.getOrNull()
    }
    val externalUrl = remember(activeStream, session, approvedRequest) {
        runCatching { session.externalStreamUrl(activeStream) }.getOrNull() ?: approvedRequest?.url
    }
    val controller = remember(activeStream.url) { AnimeVideoController() }
    val uriHandler = LocalUriHandler.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = null, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val renderedInline = if (approvedRequest != null && controller.errorMessage == null) {
                PlatformInlineVideoSurface(
                    url = approvedRequest.url,
                    headers = approvedRequest.headers,
                    title = episodeTitle,
                    controller = controller,
                    modifier = Modifier.fillMaxSize(),
                )
            } else false

            if (!renderedInline) {
                AnimeTheatreFallback(
                    episodeTitle = episodeTitle,
                    streamTitle = activeStream.title,
                    message = controller.errorMessage ?: stringResource(Res.string.source_external_player_description),
                    onOpenExternal = if (externalUrl != null) ({
                        try {
                            uriHandler.openUri(externalUrl)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            toasts.show((failure.message ?: failure.toString()).take(2000), title = errorTitle, error = true)
                        }
                    }) else null,
                    onCopyUrl = null,
                )
            }
        }
    }
}
