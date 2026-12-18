package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.lazy.rememberLazyListState
import crow.evilo.ui.eviloVerticalEdgeFade
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import crow.evilo.ui.eviloImeVisible
import crow.evilo.ui.eviloOrdinaryAppBarSpace
import crow.evilo.ui.rememberEviloBackAction
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.EviloImages
import crow.evilo.app.SessionImages
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.PluginLoadTiming
import crow.evilo.feature.browse.PluginLoadDiagnosticsDialog
import crow.evilo.feature.browse.libraryIssueLabel
import crow.evilo.feature.browse.libraryRecoveryLabel
import crow.evilo.feature.library.LibraryFailure
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryPosition
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.libraryBookmarkFor
import crow.evilo.feature.library.libraryWorkSnapshot
import crow.evilo.architecture.closeResources
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.forFilterSurface
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloAppBarTitle
import crow.evilo.ui.EviloAsyncImage
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloEllipsisText
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.LocalEviloAnimatedVisibilityScope
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.EviloPredictiveBackHandler
import crow.evilo.ui.rememberEviloBackTransition
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.app.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun MediaBrowserRoute(session: MediaSourceSession?, kind: MediaKind, onClose: () -> Unit, modifier: Modifier = Modifier,
    onReopen: () -> Unit = onClose, onPluginDetails: (() -> Unit)? = null, loadTimings: List<PluginLoadTiming> = emptyList(),
    pluginName: String = "", pluginVersion: String = "", connecting: Boolean = false, connectionError: String? = null,
    installationKey: String = "", chromeKey: String? = null, saved: MediaLibraryLaunch? = null,
    libraryIssue: LibraryIssue? = null, onLibraryRecovery: (LibraryIssue) -> Unit = {}) {
    val imageLoader = koinInject<EviloImages>()
    val sessionOwner = koinInject<crow.evilo.app.AppPluginController>()
    val browserSession = remember(session, sessionOwner) {
        try { session?.let(sessionOwner::retainSession) }
        catch (_: PluginSessionClosedException) { null }
    }
    val readerSettingsStore = koinInject<ReaderSettingsStore>()
    val readerSettings by readerSettingsStore.state.collectAsState()
    val catalogDisplayStore = koinInject<CatalogDisplaySettingsStore>()
    val catalogDisplay by catalogDisplayStore.state.collectAsState()
    var catalogSettingsOpen by rememberSaveable(installationKey) { mutableStateOf(false) }
    var settingsOpen by remember(session) { mutableStateOf(false) }
    val coverStatusBar = remember(session) { MutableStateFlow(false) }
    val imeVisible = eviloImeVisible()
    val controller = if (browserSession != null) {
        val parameters = remember(browserSession, kind, installationKey) { parametersOf(browserSession, kind, installationKey) }
        koinInject<MediaBrowserController>(parameters = { parameters })
    } else null
    val stateFlow = remember(controller, kind) { controller?.state ?: MutableStateFlow(MediaBrowserState(kind, busy = connecting)) }
    val observed by key(controller, kind) { stateFlow.collectAsState() }
    val accountGeneration = observed.accountGeneration
    val images = remember(browserSession, imageLoader, accountGeneration) { browserSession?.let(imageLoader::sessionImages) }
    var previewTarget by remember(session, kind, accountGeneration) { mutableStateOf<MediaCoverPreviewTarget?>(null) }
    var previewOpen by remember(session, kind, accountGeneration) { mutableStateOf(false) }
    val previewTransition = updateTransition(previewOpen, label = "cover-preview")
    val previewRetained = mediaCoverPreviewRetained(previewTransition.currentState, previewTransition.targetState, previewTransition.isRunning)
    val rawState = mediaRouteState(observed, kind, sessionReady = browserSession != null, connecting = connecting, connectionError = connectionError)
    val state = rememberMediaLoadingPresentation(rawState, (controller ?: kind) to accountGeneration)
    val savedPending = saved != null && !observed.savedEntry
    val savedIssue = libraryIssue ?: when {
        saved == null -> null
        observed.savedReferenceUnavailable -> LibraryIssue(LibraryFailure.NO_PUBLIC_REFERENCE)
        savedPending && controller == null && (!connecting || connectionError != null) -> LibraryIssue(LibraryFailure.REQUEST_FAILED)
        else -> null
    }
    val interactionFlow = remember(controller) { controller?.interaction ?: MutableStateFlow(PluginInteractionState()) }
    val pluginInteraction by key(controller) { interactionFlow.collectAsState() }
    val interactionScreen = pluginInteraction.screen
    val interactionOpen = interactionScreen != null
    val configuration = (browserSession ?: session)?.pluginConfiguration ?: PluginConfiguration()
    val descriptorExtensions = (browserSession ?: session)?.source?.descriptor?.extensions.orEmpty()
    val legacyAccessAvailable = configuration.actions.any { it.kind == PluginAccessActionKind.SESSION_TOKEN }
    val readerWork = remember(installationKey, state.selectedItem?.id) { readerWorkKey(installationKey, state) }
    val effectiveReaderSettings = readerSettings.forWork(readerWork)
    val experienceStore = koinInject<ReaderExperienceStore>()
    val library = koinInject<MediaLibraryStore>()
    val guideSession = remember(experienceStore) { ReaderGuideSession() }
    var accessOpen by remember(session) { mutableStateOf(false) }
    val connectedFlow = remember(images) { images?.connected ?: MutableStateFlow(false) }
    // A replacement scope must start from its own current value, not the previous
    // nullable scope's false retained by collectAsState across a flow replacement.
    val connected by key(images) { connectedFlow.collectAsState() }
    val themeOwner = LocalReaderThemeOwner.current
    val themeRegistration = remember(installationKey, session, kind, stateFlow, connectedFlow) {
        session?.let { ReaderThemeRegistration(installationKey, it, kind, stateFlow, connectedFlow, coverStatusBar) }
    }
    DisposableEffect(themeOwner, themeRegistration) {
        if (themeRegistration != null) themeOwner?.register(themeRegistration)
        onDispose { if (themeRegistration != null) themeOwner?.unregister(themeRegistration) }
    }
    val savedPages = key(session, accountGeneration) { rememberSaveableStateHolder() }
    // A session or account replacement cannot inherit a transition holding the old media.
    val backTransition = key(session, kind, accountGeneration) { rememberEviloBackTransition(state, ::mediaPageKey) }
    val parentBackOwner = crow.evilo.ui.LocalEviloBrowserBackOwner.current
    val browserBackKey = chromeKey ?: installationKey
    val ownsBack = parentBackOwner?.canHandle(browserBackKey) != false
    val focus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val routeActive = LocalEviloPageActive.current
    val pageActive = routeActive && ownsBack && !crow.evilo.ui.LocalEviloThemeReveal.current.running
    val preferredHeaderMode = catalogDisplay.preferences.effective(installationKey).detailHeaderMode
    val headerMode = previewTarget?.headerMode?.takeIf { previewRetained } ?: preferredHeaderMode
    androidx.compose.runtime.SideEffect {
        coverStatusBar.value = pageActive && connected && (previewRetained ||
            state.page == MediaBrowserPage.DETAILS && !state.savedReferenceUnavailable &&
                !state.selectedItem?.coverUrl.isNullOrBlank() && headerMode == DetailHeaderMode.FULL_WIDTH)
    }
    if (accessOpen && pageActive && connected && controller != null && legacyAccessAvailable) PluginFilterSheet(
        configuration, emptyMap(), MediaCatalogSort.SOURCE, "", "",
        onApply = { _, _, _, _ -> }, onCredential = controller::grantCredential, onDismiss = { accessOpen = false },
        authorizedRequirements = state.authorizedRequirements, onRevoke = controller::revokeCredential,
        onRetryAccess = { controller.dispatch(MediaBrowserIntent.Retry) }, accessOnly = true)
    val releaseSearchFocus: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val openInteraction: (String, PluginInteractionLocation, String?) -> Unit = { entry, location, requirement ->
        if (pageActive && connected && !previewRetained && !accessOpen && !settingsOpen && !catalogSettingsOpen) {
            releaseSearchFocus()
            controller?.dispatch(MediaBrowserIntent.OpenInteraction(entry, location, requirement))
        }
    }
    val interactionSource = browserSession?.source?.descriptor?.name ?: pluginName
    val interactionOwner = stringResource(Res.string.plugin_interaction_owner, interactionSource)
    if (interactionScreen != null && controller != null && pageActive && connected) PluginInteractionSheet(
        interactionScreen, interactionOwner,
        onDismiss = { controller.dispatch(MediaBrowserIntent.CloseInteraction) },
        onRetryOpen = { controller.dispatch(MediaBrowserIntent.RetryInteractionOpen) },
        onSubmit = { revision, action, values -> controller.dispatch(MediaBrowserIntent.SubmitInteraction(revision, action, values)) },
    )
    val toasts = LocalEviloToastState.current
    val completionMessage = pluginInteraction.completionMessage?.text()
    LaunchedEffect(controller, completionMessage, pageActive, connected) {
        if (completionMessage != null && pageActive && connected) {
            toasts.show(completionMessage, title = interactionOwner)
            controller?.clearInteractionMessage()
        }
    }
    val platformFailure = stringResource(Res.string.reader_platform_failed)
    // Native window state belongs to the live browser, not animated chapter copies.
    // Theme reveals disable input but must not restore and reapply orientation.
    ReaderPlatformLease(rememberReaderPlatformEffects(), effectiveReaderSettings,
        active = LocalEviloPageActive.current && readerHasPage(rawState, connected)) {
        toasts.show(platformFailure, error = true)
    }
    val history = crow.evilo.ui.LocalEviloSearchHistory.current
    val historyScope = remember(session, installationKey) {
        // The caller supplies a source-qualified installation key, never a provider URL.
        if (session != null && installationKey.isNotBlank())
            crow.evilo.search.SearchHistoryScope.MediaSource(installationKey) else null
    }
    var errorToastId by remember { mutableStateOf<Long?>(null) }
    var showLoadDiagnostics by remember(session) { mutableStateOf(false) }
    if (showLoadDiagnostics) PluginLoadDiagnosticsDialog(loadTimings) { showLoadDiagnostics = false }
    val errorTitle = mediaFailureTitle(state.page)
    val retryLabel = stringResource(Res.string.source_retry)
    val nestedBack = connected && state.hasNestedBack && libraryIssue == null
    val overlayOpen = showLoadDiagnostics || settingsOpen || catalogSettingsOpen || accessOpen || interactionOpen || previewRetained
    val latestOverlayOpen by rememberUpdatedState(overlayOpen)
    val currentMediaKey = mediaPageKey(state)
    val nestedStillCurrent: () -> Boolean = {
        !latestOverlayOpen && (parentBackOwner?.canHandle(browserBackKey) != false) && connectedFlow.value &&
            controller?.state?.value?.let {
                it.hasNestedBack && mediaPageKey(it) == currentMediaKey && it.accountGeneration == accountGeneration
            } == true
    }
    val performBack: () -> Unit = {
        releaseSearchFocus()
        controller?.dispatch(MediaBrowserIntent.Back)
    }
    val pageBack = rememberEviloBackAction(backTransition, state, session to currentMediaKey,
        enabled = pageActive && nestedBack && !overlayOpen,
        canHandle = nestedStillCurrent, onBack = performBack)
    // Close belongs only to the parent page transition. Do not enqueue a second
    // media handle waiting for a media key that closing the home route cannot change.
    val close: () -> Unit = {
        if (pageActive && parentBackOwner?.canHandle(browserBackKey) != false && !overlayOpen) {
            releaseSearchFocus()
            (parentBackOwner?.close ?: onClose)()
        }
    }
    val back: () -> Unit = {
        if (previewRetained) previewOpen = false
        else if (interactionOpen) controller?.dispatch(MediaBrowserIntent.CloseInteraction)
        else if (accessOpen) accessOpen = false
        else if (settingsOpen) settingsOpen = false
        else if (catalogSettingsOpen) catalogSettingsOpen = false
        else if (nestedBack) pageBack()
        else if (pageActive && parentBackOwner?.canHandle(browserBackKey) != false) {
            releaseSearchFocus()
            (parentBackOwner?.back ?: onClose)()
        }
    }
    LaunchedEffect(controller, state.page, connected) {
        if (state.page != MediaBrowserPage.DETAILS || !connected) previewOpen = false
        if (state.page != MediaBrowserPage.READER || !connected) settingsOpen = false
        if (state.page !in setOf(MediaBrowserPage.CATALOG, MediaBrowserPage.DETAILS) || !connected) catalogSettingsOpen = false
        if (!connected) {
            accessOpen = false
            controller?.dismissDisconnectedInteraction()
        }
    }
    val coverlessSettings = isCoverlessCatalog(
        descriptorExtensions,
        state.items.ifEmpty { listOfNotNull(state.selectedItem) },
    )
    if (catalogSettingsOpen && state.page in setOf(MediaBrowserPage.CATALOG, MediaBrowserPage.DETAILS) && connected && pageActive) MediaCatalogSettingsSheet(
        catalogDisplay, installationKey, catalogDisplayStore::dispatch, onDismiss = { catalogSettingsOpen = false },
        detailsOnly = state.page == MediaBrowserPage.DETAILS, coverless = coverlessSettings)
    if (settingsOpen && pageActive && connected && state.page == MediaBrowserPage.READER) ReaderTheme(effectiveReaderSettings.background) {
        ReaderSettingsSheet(readerSettings,
            hasImages = !state.content?.images.isNullOrEmpty(), hasText = !state.content?.text.isNullOrEmpty(),
            onIntent = readerSettingsStore::dispatch, onDismiss = { settingsOpen = false },
            work = readerWork.takeIf { it.isValid() && readerSettingsStore.supportsWorkSettings },
            onWorkSettings = { readerSettingsStore.setWorkSettings(readerWork, it) },
            onClearWorkSettings = { readerSettingsStore.clearWorkSettings(readerWork) })
    }
    // Direct saved launches and catalog/disconnected Back use the home transition.
    val browserBackEnabled = pageActive && !nestedBack && !overlayOpen
    val ownership = remember(browserBackEnabled, backTransition, currentMediaKey, connected) { Any() }
    val latestOwnership by rememberUpdatedState(ownership)
    val latestBrowserBackEnabled by rememberUpdatedState(browserBackEnabled)
    val latestParentBackOwner by rememberUpdatedState(parentBackOwner)
    val latestBrowserKey by rememberUpdatedState(browserBackKey)
    val latestController by rememberUpdatedState(controller)
    val latestConnectedFlow by rememberUpdatedState(connectedFlow)
    val latestOnClose by rememberUpdatedState(onClose)
    if (!androidx.compose.ui.platform.LocalInspectionMode.current) {
        androidx.compose.ui.backhandler.PredictiveBackHandler(
            enabled = browserBackEnabled,
            onBack = remember {
                { progress ->
                    val startedKey = latestBrowserKey
                    val startedOwnership = latestOwnership
                    val startedController = latestController
                    val startedMedia = startedController?.state?.value
                    val startedConnected = latestConnectedFlow.value
                    val owner = latestParentBackOwner
                    fun current(): Boolean {
                        val live = latestController?.state?.value
                        return latestBrowserBackEnabled && latestOwnership === startedOwnership &&
                            latestBrowserKey == startedKey && latestController === startedController &&
                            latestParentBackOwner === owner && owner?.canHandle(startedKey) != false &&
                            latestConnectedFlow.value == startedConnected && (!startedConnected || live?.hasNestedBack != true) &&
                            live?.accountGeneration == startedMedia?.accountGeneration &&
                            live?.let(::mediaPageKey) == startedMedia?.let(::mediaPageKey)
                    }
                    if (owner != null) owner.predictiveBack(
                        progress.map { crow.evilo.ui.EviloBackEvent(it.progress, it.touchY, it.swipeEdge == 1) }, isOwner = ::current,
                    ) else {
                        progress.collect { }
                        if (current()) latestOnClose()
                    }
                }
            })
    }
    EviloPredictiveBackHandler(pageActive && nestedBack && !overlayOpen,
        backTransition, state, navigationKey = session to currentMediaKey, onBack = performBack,
        previewDestination = { controller?.state?.value?.backDestination() }, canHandle = nestedStillCurrent)
    LaunchedEffect(controller, state.page, pageActive, overlayOpen) {
        if (pageActive && !overlayOpen && state.page != MediaBrowserPage.SEARCH && !imeVisible) focus.requestFocus()
    }
    val hasDisplayedContent = when (state.page) {
        MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> state.items.isNotEmpty()
        MediaBrowserPage.DETAILS -> state.chapters.isNotEmpty()
        MediaBrowserPage.READER -> state.content != null
    }
    LaunchedEffect(state.error, state.page, pageActive, connected, hasDisplayedContent) {
        errorToastId?.let { toasts.dismiss(it, notify = false) }
        errorToastId = state.error?.takeIf { pageActive && connected && hasDisplayedContent }?.let { error ->
            toasts.show(error, title = errorTitle, error = true, actionLabel = retryLabel,
                onAction = { controller?.dispatch(MediaBrowserIntent.Retry) })
        }
    }
    DisposableEffect(toasts) { onDispose { errorToastId?.let { toasts.dismiss(it, notify = false) } } }
    DisposableEffect(images) { onDispose { images?.close() } }
    LaunchedEffect(controller, browserSession) {
        try { awaitCancellation() }
        finally { closeResources({ controller?.close() }, { browserSession?.close() }) }
    }
    var opened by remember(controller, saved) { mutableStateOf(false) }
    LaunchedEffect(controller, saved, routeActive) {
        if (controller != null && routeActive && !opened) {
            opened = true
            controller.dispatch(if (saved == null) MediaBrowserIntent.Search("") else MediaBrowserIntent.OpenSaved(saved))
        }
    }
    val escape: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = {
        if (pageActive && !imeVisible && it.key == Key.Escape && it.type == KeyEventType.KeyUp) {
            back(); true
        } else false
    }
    val host = LocalMediaBrowserBarHost.current
    val hosted = host != null && chromeKey != null
    val resolvedPluginName = pluginName.ifBlank { browserSession?.source?.descriptor?.name.orEmpty() }
    val resolvedPluginVersion = pluginVersion.ifBlank { browserSession?.source?.descriptor?.version.orEmpty() }
    val ordinaryBar = mediaUsesOrdinaryBar(state, connected, headerMode, previewRetained)
    val currentOrdinary = mediaUsesOrdinaryBar(backTransition.transition.currentState.value, connected, headerMode, previewRetained)
    val targetOrdinary = mediaUsesOrdinaryBar(backTransition.transition.targetState.value, connected, headerMode, previewRetained)
    // Keep the shell AppBar only when both transition endpoints use an ordinary bar. While
    // transitioning to/from an immersive page (or previewing Back from one), each ordinary
    // scene paints its own bar so predictive Back reveals it and handoff happens on settle.
    val useShellBar = hosted && ordinaryBar && currentOrdinary && targetOrdinary
    val readyForBarActions = pageActive && !overlayOpen
    val latestOnBack by rememberUpdatedState(back)
    val stableOnBack: () -> Unit = remember { { latestOnBack() } }
    val latestEscape by rememberUpdatedState(escape)
    val stableEscape: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = remember { { latestEscape(it) } }
    val latestBarActions by rememberUpdatedState<@Composable androidx.compose.foundation.layout.RowScope.() -> Unit>({
        MediaBrowserBarActions(state, saved, enabled = readyForBarActions, connected = connected,
            configuration = configuration, onSettings = { releaseSearchFocus(); catalogSettingsOpen = true },
            onInteraction = { entry, location -> openInteraction(entry, location, null) },
            onAccess = if (legacyAccessAvailable) ({ releaseSearchFocus(); accessOpen = true }) else null,
            onDiagnostics = if (loadTimings.isNotEmpty()) ({ showLoadDiagnostics = true }) else null)
    })
    val stableBarActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = remember { { latestBarActions() } }
    val barSpec = MediaBrowserBarSpec(
        title = mediaBrowserBarTitle(state, saved, resolvedPluginName),
        subtitle = mediaBrowserBarSubtitle(state, saved, resolvedPluginVersion),
        backEnabled = readyForBarActions,
        onBack = stableOnBack,
        onKeyEvent = stableEscape,
        actions = stableBarActions,
    )
    val barOwner = remember(chromeKey) { Any() }
    DisposableEffect(host, barOwner) { onDispose { host?.remove(barOwner) } }
    SideEffect {
        if (host != null && chromeKey != null && routeActive) {
            host.publish(chromeKey, barOwner, if (useShellBar) barSpec else null)
        } else host?.remove(barOwner)
    }
    val shellBarPublished = hosted && chromeKey != null &&
        host?.entry(chromeKey)?.let { it.owner === barOwner && it.spec != null } == true
    // A single focus target survives AnimatedContent's incoming/outgoing copies.
    Box(modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent(escape)) {
    // Recreate the transition observer with the new session's SeekableTransitionState.
    // Pending -> connected must not reuse an observer bound to the pending owner.
    key(session, kind, accountGeneration) {
    SharedTransitionLayout(Modifier.fillMaxSize()) {
    val coverTransitions = this
    Box(Modifier.fillMaxSize()) {
    EviloPageTransition(state, contentKey = ::mediaPageKey, depth = { it.page.navigationDepth() },
        label = "media-page", backState = backTransition) { displayed ->
    val state = displayed
    val displayedActive = LocalEviloPageActive.current && pageActive && !previewRetained && !interactionOpen
    val surface = displayed.page.filterSurface()
    var displayedReaderSettings by remember(mediaPageKey(displayed)) { mutableStateOf(readerSettings.forWork(readerWorkKey(installationKey, displayed))) }
    if (displayedActive) androidx.compose.runtime.SideEffect {
        displayedReaderSettings = readerSettings.forWork(readerWorkKey(installationKey, displayed))
    }
    // Capture the media page endpoint before any child AnimatedVisibility scopes.
    // Catalog and search may both retain the same work during navigation; only the
    // list that opened details can supply its matching cover.
    val coverContext = MediaCoverTransitionContext(LocalEviloAnimatedVisibilityScope.current,
        installationKey, if (displayed.page == MediaBrowserPage.CATALOG || displayed.page == MediaBrowserPage.SEARCH)
            displayed.page else displayed.listOrigin)
    CompositionLocalProvider(LocalEviloPageActive provides displayedActive,
        LocalMediaCoverTransitionContext provides coverContext,
        LocalMediaCoverPreview provides MediaCoverPreviewContext(previewOpen, previewRetained)) {
    val reading = readerHasPage(displayed, connected)
    val sceneOrdinary = mediaUsesOrdinaryBar(displayed, connected, headerMode, previewRetained = false)
    val shellOwnsBar = hosted && (!routeActive || shellBarPublished)
    val showSceneBar = sceneOrdinary && !shellOwnsBar
    val topSpace = if (sceneOrdinary && shellOwnsBar) Modifier.eviloOrdinaryAppBarSpace() else Modifier
    ReaderPageSurface(if (reading) displayedReaderSettings.background else ReaderBackground.THEME) {
    Column(Modifier.fillMaxSize().eviloTransitionInput(displayedActive)) {
        if (showSceneBar) Surface(shadowElevation = crow.evilo.ui.EviloElevation.AppBar,
            color = crow.evilo.ui.eviloAppBarColor(MaterialTheme.colorScheme)) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
                MediaBrowserBar(displayed, saved, resolvedPluginName, resolvedPluginVersion,
                    enabled = displayedActive && !overlayOpen, connected = connected, configuration = configuration,
                    onBack = back, onSettings = { releaseSearchFocus(); catalogSettingsOpen = true },
                    onInteraction = { entry, location -> openInteraction(entry, location, null) },
                    onAccess = if (legacyAccessAvailable) ({ releaseSearchFocus(); accessOpen = true }) else null,
                    onDiagnostics = if (loadTimings.isNotEmpty()) ({ showLoadDiagnostics = true }) else null,
                    modifier = Modifier.onPreviewKeyEvent(escape))
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(topSpace)
            .then(if (reading) Modifier else Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))) {
            val pagePadding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
            Column(Modifier.fillMaxSize()) {
            if (saved != null && (savedIssue != null || !displayed.savedEntry || !connected)) {
                val issue = savedIssue ?: LibraryIssue(LibraryFailure.REQUEST_FAILED).takeIf {
                    session != null && !connected
                }
                SavedWorkUnavailable(saved.work, issue, onReopen, onLibraryRecovery, Modifier.weight(1f), pagePadding)
            } else if (session == null) {
                PendingPluginCatalog(connecting, connectionError, kind,
                    pagePadding, onReopen, onPluginDetails, Modifier.weight(1f))
            } else if (!connected) {
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                    EviloRetryState(stringResource(Res.string.plugin_session_closed), stringResource(Res.string.image_error_session_hint),
                        onReopen, Modifier.padding(pagePadding), retryLabel = stringResource(Res.string.plugin_reopen))
                }
            } else if (images != null && controller != null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box((if (reading || displayed.page == MediaBrowserPage.DETAILS) Modifier
                        else Modifier.widthIn(max = EviloLayout.ContentMaxWidth)).fillMaxSize()) {
                        savedPages.SaveableStateProvider(mediaPageKey(displayed)) {
                            val retry: () -> Unit = { if (displayedActive) controller.dispatch(MediaBrowserIntent.Retry) }
                            val openAccess: () -> Unit = {
                                if (displayedActive && legacyAccessAvailable) {
                                    releaseSearchFocus()
                                    accessOpen = true
                                }
                            }
                            val openAccessInteraction: (String, String) -> Unit = { entry, requirement ->
                                if (displayedActive) openInteraction(entry, PluginInteractionLocation.ACCESS, requirement)
                            }
                            val optionLoader = remember(controller, surface, configuration) {
                                if (surface == null || configuration.scopedGroups.none { scoped ->
                                        surface in scoped.surfaces && scoped.group.fields.any { it.dynamicOptions }
                                    }) null
                                else PluginFilterOptionLoader { query, draft -> controller.queryFilterOptions(surface, query, draft) }
                            }
                            val work = remember(browserSession, installationKey, displayed.selectedItem) {
                                displayed.selectedItem?.let { browserSession?.libraryWorkSnapshot(installationKey, it) }
                            }
                            when (displayed.page) {
                                MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> MediaCatalog(displayed, images, historyScope,
                                    displaySettings = catalogDisplay.preferences.effective(installationKey),
                                    searchOpen = displayed.page == MediaBrowserPage.SEARCH,
                                    searchFocus = remember { FocusRequester() },
                                    onSearchOpen = { if (displayedActive) controller.dispatch(MediaBrowserIntent.OpenSearch) },
                                    onSearchClose = { if (displayedActive) { releaseSearchFocus(); controller.dispatch(MediaBrowserIntent.Back) } },
                                    onSearch = { if (displayedActive) controller.dispatch(MediaBrowserIntent.SubmitSearch(it)) },
                                    onQuery = { if (displayedActive) controller.dispatch(MediaBrowserIntent.EditSearch(it)) },
                                    onRefresh = { if (displayedActive) controller.dispatch(MediaBrowserIntent.RefreshList) },
                                    configuration = configuration.forFilterSurface(surface),
                                    descriptorExtensions = descriptorExtensions,
                                    onFilters = { values -> if (displayedActive) controller.dispatch(MediaBrowserIntent.ApplyFilters(values)) },
                                    onQueryFilterOptions = optionLoader, onAccess = openAccess, onAccessInteraction = openAccessInteraction,
                                    onMore = { if (displayedActive) controller.dispatch(MediaBrowserIntent.LoadMore) },
                                    onItem = {
                                        if (displayedActive) {
                                            focusManager.clearFocus(force = true)
                                            keyboard?.hide()
                                            controller.dispatch(MediaBrowserIntent.OpenItem(it))
                                        }
                                    }, pagePadding = pagePadding,
                                    onPluginDetails = onPluginDetails, onRetry = retry,
                                    coverTransitions = coverTransitions, shareCovers = true)
                                MediaBrowserPage.DETAILS -> MediaDetails(displayed, images,
                                    { if (displayedActive) controller.dispatch(MediaBrowserIntent.OpenChapter(it)) }, pagePadding, onPluginDetails, retry,
                                    onResume = { if (displayedActive) controller.dispatch(MediaBrowserIntent.ResumeWork(it)) },
                                    coverTransitions = coverTransitions, shareCovers = true,
                                    configuration = configuration, onAccess = openAccess, onAccessInteraction = openAccessInteraction,
                                    onInteraction = { entry -> if (displayedActive) openInteraction(entry, PluginInteractionLocation.WORK_DETAILS, null) },
                                    library = library, work = work.takeIf { displayed.detailsLoaded },
                                    headerMode = headerMode, sourceName = pluginName.ifBlank { session.source.descriptor.name },
                                    onBack = back, onSettings = { if (displayedActive) catalogSettingsOpen = true },
                                    onCover = { target -> if (displayedActive && !backTransition.ordinaryTransitionRunning && !coverTransitions.isTransitionActive) {
                                        previewTarget = target; previewOpen = true
                                    } })
                                MediaBrowserPage.READER -> ReaderScreen(displayed, browserSession ?: session, images,
                                    displayedReaderSettings,
                                    { if (displayedActive) controller.dispatch(MediaBrowserIntent.OpenChapter(it)) }, back, close,
                                    onSettings = { if (displayedActive) settingsOpen = true }, onPluginDetails = onPluginDetails,
                                    onRetry = retry, installationKey = installationKey,
                                    onAccess = openAccess, guideSession = guideSession, onAccessInteraction = openAccessInteraction,
                                    guideEnabled = !settingsOpen && !accessOpen && !interactionOpen, libraryWork = work)
                            }
                        }
                    }
                }
            }
        }
        }
    }
    }
    }
    }
    previewTransition.AnimatedVisibility(visible = { it }, enter = fadeIn(EviloMotion.spatialSpec()),
        exit = fadeOut(EviloMotion.spatialSpec())) {
        val target = previewTarget
        if (target != null && images != null) CompositionLocalProvider(LocalEviloPageActive provides (pageActive && previewOpen)) {
            MediaCoverPreview(target, images, coverTransitions,
                visible = previewOpen, enabled = pageActive && previewOpen,
                onDismiss = { previewOpen = false }, onPluginDetails = onPluginDetails)
        }
    }
    androidx.compose.runtime.SideEffect {
        if (!previewRetained && !coverTransitions.isTransitionActive) previewTarget = null
    }
    if (!androidx.compose.ui.platform.LocalInspectionMode.current) {
        androidx.compose.ui.backhandler.PredictiveBackHandler(enabled = pageActive && previewRetained) { progress ->
            progress.collect { }
            previewOpen = false
        }
    }
    }
    }
    }
    }
}

internal fun mediaUsesOrdinaryBar(state: MediaBrowserState, connected: Boolean, headerMode: DetailHeaderMode,
    previewRetained: Boolean): Boolean = !previewRetained && (!connected || when (state.page) {
    MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> true
    MediaBrowserPage.DETAILS -> state.savedReferenceUnavailable ||
        state.selectedItem?.coverUrl.isNullOrBlank() ||
        headerMode == DetailHeaderMode.COMPACT
    MediaBrowserPage.READER -> false
})

@Composable
private fun mediaBrowserBarTitle(state: MediaBrowserState, saved: MediaLibraryLaunch?, pluginName: String): String =
    state.selectedItem?.title ?: saved?.work?.title
        ?: if (state.page == MediaBrowserPage.SEARCH) stringResource(Res.string.source_search) else pluginName

@Composable
private fun mediaBrowserBarSubtitle(state: MediaBrowserState, saved: MediaLibraryLaunch?, version: String): String? =
    if (state.page != MediaBrowserPage.DETAILS && state.page != MediaBrowserPage.SEARCH &&
        saved == null && version.isNotBlank()) stringResource(Res.string.source_plugin_version, version) else null

@Composable
private fun MediaBrowserBarActions(state: MediaBrowserState, saved: MediaLibraryLaunch?, enabled: Boolean,
    connected: Boolean, configuration: PluginConfiguration, onSettings: () -> Unit,
    onInteraction: (String, PluginInteractionLocation) -> Unit, onAccess: (() -> Unit)?,
    onDiagnostics: (() -> Unit)?) {
    val details = state.page == MediaBrowserPage.DETAILS
    val location = when (state.page) {
        MediaBrowserPage.CATALOG -> PluginInteractionLocation.CATALOG.takeIf { saved == null }
        MediaBrowserPage.SEARCH -> PluginInteractionLocation.SEARCH
        else -> null
    }
    if (location != null && connected) {
        PluginInteractionMenu(configuration.entries.filter { location in it.locations }, enabled = enabled && !state.busy,
            onOpen = { onInteraction(it, location) }, onLegacyAccess = onAccess)
    }
    if (connected && !state.savedReferenceUnavailable && (details || state.page == MediaBrowserPage.CATALOG && saved == null)) {
        IconButton(onClick = onSettings, enabled = enabled) {
            Icon(EviloIcons.Settings, stringResource(if (details) Res.string.detail_settings_title else Res.string.catalog_display_title))
        }
    }
    if (LocalAppDiagnostics.current && onDiagnostics != null) IconButton(onClick = onDiagnostics, enabled = enabled) {
        Icon(EviloIcons.Info, stringResource(Res.string.plugin_debug_timings))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaBrowserBar(state: MediaBrowserState, saved: MediaLibraryLaunch?, pluginName: String, version: String,
    enabled: Boolean, connected: Boolean, configuration: PluginConfiguration, onBack: () -> Unit, onSettings: () -> Unit,
    onInteraction: (String, PluginInteractionLocation) -> Unit, onAccess: (() -> Unit)?, onDiagnostics: (() -> Unit)?,
    modifier: Modifier = Modifier) {
    TopAppBar(
        modifier = modifier,
        title = {
            EviloAppBarTitle(
                title = mediaBrowserBarTitle(state, saved, pluginName),
                subtitle = mediaBrowserBarSubtitle(state, saved, version),
                titleLabel = "media-title",
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack, enabled = enabled) { Icon(EviloIcons.Back, stringResource(Res.string.source_back)) }
        },
        actions = {
            MediaBrowserBarActions(state, saved, enabled, connected, configuration, onSettings,
                onInteraction, onAccess, onDiagnostics)
        },
        expandedHeight = crow.evilo.ui.eviloOrdinaryAppBarHeight(),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
        windowInsets = WindowInsets(0, 0, 0, 0),
    )
}

@Composable
private fun SavedWorkUnavailable(work: MediaLibraryWorkSnapshot, issue: LibraryIssue?, onRetry: () -> Unit,
    onRecovery: (LibraryIssue) -> Unit, modifier: Modifier, pagePadding: Dp) {
    val active = LocalEviloPageActive.current
    Box(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(pagePadding), contentAlignment = Alignment.Center) {
        if (issue == null) EviloLoadingState(stringResource(Res.string.source_loading_content))
        else EviloEmptyState(EviloIcons.kind(work.key.mediaId.kind), stringResource(Res.string.library_unavailable), libraryIssueLabel(issue)) {
            val retry = issue.reason in setOf(LibraryFailure.REQUEST_FAILED, LibraryFailure.SOURCE_CHANGED, LibraryFailure.STORAGE_FAILED)
            if (retry) OutlinedButton(onClick = onRetry, enabled = active) { Text(stringResource(Res.string.source_retry)) }
            libraryRecoveryLabel(issue)?.let { label ->
                TextButton(onClick = { onRecovery(issue) }, enabled = active) { Text(label) }
            }
        }
    }
}

@Composable
private fun PendingPluginCatalog(loading: Boolean, error: String?, kind: MediaKind, pagePadding: Dp,
    onRetry: () -> Unit, onPluginDetails: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = pagePadding)) {
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            if (loading && error == null) EviloLoadingState(stringResource(Res.string.source_loading_content))
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MediaLoadFailure(MediaBrowserState(kind,
                    error = error ?: stringResource(Res.string.plugin_session_closed)), onRetry)
                onPluginDetails?.let { details -> TextButton(onClick = details) { Text(stringResource(Res.string.plugin_details)) } }
            }
        }
    }
}

internal enum class MediaLoadPhase { LOADING, ERROR, EMPTY, CONTENT }
internal fun mediaLoadPhase(busy: Boolean, error: String?, hasContent: Boolean): MediaLoadPhase = when {
    hasContent -> MediaLoadPhase.CONTENT
    busy -> MediaLoadPhase.LOADING
    error != null -> MediaLoadPhase.ERROR
    else -> MediaLoadPhase.EMPTY
}

@Composable
internal fun MediaLoadStateTransition(state: MediaBrowserState, hasContent: Boolean, label: String,
    modifier: Modifier = Modifier, content: @Composable (MediaBrowserState) -> Unit) {
    EviloContentTransition(state, contentKey = { mediaLoadPhase(it.busy, it.error, hasContent) },
        label = label, modifier = modifier.fillMaxWidth()) { displayed ->
        if (displayed.busy) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }
            AnimatedVisibility(visible, enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
                EviloLoadingState(stringResource(Res.string.source_loading_content))
            }
        } else content(displayed)
    }
}

internal enum class CatalogLoadingPlacement { NONE, CENTER, FOOTER, PULL }

internal fun catalogLoadingPlacement(busy: Boolean, hasItems: Boolean, refreshing: Boolean,
    error: String? = null): CatalogLoadingPlacement = when {
    !busy || error != null -> CatalogLoadingPlacement.NONE
    refreshing -> CatalogLoadingPlacement.PULL
    hasItems -> CatalogLoadingPlacement.FOOTER
    else -> CatalogLoadingPlacement.CENTER
}

/** Package preparation and the first API request share the same catalog destination. */
internal fun mediaRouteState(observed: MediaBrowserState, kind: MediaKind, sessionReady: Boolean,
    connecting: Boolean, connectionError: String?): MediaBrowserState =
    if (!sessionReady) MediaBrowserState(kind, busy = connecting, error = connectionError)
    else if (observed.page == MediaBrowserPage.CATALOG && observed.searchPage == 0 && observed.error == null && !observed.busy &&
        !observed.listNeedsReload)
        observed.copy(busy = true)
    else observed

internal fun mediaPageKey(state: MediaBrowserState): String = when (state.page) {
    MediaBrowserPage.CATALOG -> "catalog"
    MediaBrowserPage.SEARCH -> "search"
    MediaBrowserPage.DETAILS -> "details:${state.listOrigin}:${state.selectedItem?.id}"
    MediaBrowserPage.READER -> "reader:${state.listOrigin}:${state.selectedItem?.id}:${state.chapters.getOrNull(state.chapterIndex ?: -1)?.id}"
}

@Composable
private fun mediaFailureTitle(page: MediaBrowserPage): String = stringResource(when (page) {
    MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH -> Res.string.source_catalog_failed
    MediaBrowserPage.DETAILS -> Res.string.source_details_failed
    MediaBrowserPage.READER -> Res.string.source_content_failed
})

internal const val MediaMinimumLoadingMillis = 400L

internal fun mediaMinimumLoadingRemaining(elapsedMillis: Long): Long =
    (MediaMinimumLoadingMillis - elapsedMillis).coerceIn(0L, MediaMinimumLoadingMillis)

/** Delay presentation only, never the controller operation or its cancellation. */
@Composable
internal fun rememberMediaLoadingPresentation(observed: MediaBrowserState, owner: Any,
    timeSource: TimeSource = TimeSource.Monotonic): MediaBrowserState {
    val destination = mediaPageKey(observed)
    var presented by remember(owner) { mutableStateOf(observed) }
    var started by remember(owner) { mutableStateOf<kotlin.time.TimeMark?>(null) }
    LaunchedEffect(owner, destination, observed.busy) {
        if (observed.busy) {
            started = timeSource.markNow()
            presented = observed
        } else {
            if (mediaPageKey(presented) == destination && presented.busy) {
                delay(mediaMinimumLoadingRemaining(started?.elapsedNow()?.inWholeMilliseconds ?: MediaMinimumLoadingMillis))
            }
            started = null
            presented = observed.copy(busy = false)
        }
    }
    // While loading, freeze only the content response. Header/page identity may
    // update, but a short success/failure cannot replace the indicator mid-cycle.
    return if (presented.busy && mediaPageKey(presented) == destination) {
        observed.copy(busy = true, error = null, items = presented.items, chapters = presented.chapters, content = presented.content,
            readerTextBlocks = presented.readerTextBlocks)
    } else observed
}

/** Fade a newly populated region once; restoration and scrolling do not replay it. */
@Composable
internal fun mediaContentEntrance(hasContent: Boolean): Modifier {
    val alpha = remember { Animatable(if (hasContent) 1f else 0f) }
    LaunchedEffect(hasContent) {
        if (hasContent) alpha.animateTo(1f, EviloMotion.componentSpec()) else alpha.snapTo(0f)
    }
    return Modifier.graphicsLayer { this.alpha = alpha.value }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MediaDetails(state: MediaBrowserState, images: SessionImages, onChapter: (Int) -> Unit, pagePadding: Dp,
    onPluginDetails: (() -> Unit)?, onRetry: () -> Unit, coverTransitions: SharedTransitionScope, shareCovers: Boolean,
    configuration: PluginConfiguration, onAccess: () -> Unit, onAccessInteraction: (String, String) -> Unit,
    onInteraction: (String) -> Unit, onResume: (MediaLibraryWorkKey) -> Unit,
    library: MediaLibraryStore, work: MediaLibraryWorkSnapshot?, headerMode: DetailHeaderMode = DetailHeaderMode.FULL_WIDTH,
    sourceName: String = "", onBack: () -> Unit = {}, onSettings: () -> Unit = {},
    onCover: (MediaCoverPreviewTarget) -> Unit = {}) {
    val item = state.selectedItem ?: return
    val active = LocalEviloPageActive.current
    val colors = MaterialTheme.colorScheme
    val metadata = mediaDetailMetadata(item)
    val capsules = metadata.filter { it.field != MediaDetailField.CATEGORY }
    val categoryLabel = mediaDetailFieldLabel(MediaDetailField.CATEGORY)
    val genreTags = item.tags.map(String::trim).filter(String::isNotEmpty).distinct()
    val tags = genreTags + metadata.filter { it.field == MediaDetailField.CATEGORY &&
        genreTags.none { tag -> tag.equals(it.value, ignoreCase = true) } }.map { "$categoryLabel: ${it.value}" }
    val video = state.kind in setOf(MediaKind.ANIME, MediaKind.FILM)
    val countKnown = state.chapters.isNotEmpty() || (state.detailsLoaded && !state.busy && state.error == null)
    val chapterCount = if (countKnown) stringResource(if (video) Res.string.source_episodes else Res.string.source_chapters,
        state.chapters.size) else null
    val resume by key(work?.key) {
        produceState<MediaLibraryPosition?>(null, library, work?.key) {
            val workKey = work?.key ?: return@produceState
            try { library.position(workKey).collect { value = it } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = null }
        }
    }
    val detailScope = rememberCoroutineScope()
    val bookmarkWrites = remember(work?.key) { mutableStateMapOf<String, Unit>() }
    var savingFavorite by remember(work?.key) { mutableStateOf(false) }
    var favoriteRetry by remember(work?.key) { mutableStateOf(0) }
    var favoriteReadFailed by remember(work?.key) { mutableStateOf(false) }
    val favorited by key(work?.key) {
        produceState<Boolean?>(null, library, work?.key, favoriteRetry) {
            val workKey = work?.key ?: return@produceState
            try { library.favorite(workKey).collect { value = it != null } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = null; favoriteReadFailed = true }
        }
    }
    val toasts = LocalEviloToastState.current
    val favoriteFailure = stringResource(Res.string.library_favorite_save_failed)
    val listState = rememberLazyListState()
    val chapterProjection = remember(state.chapters) { chapterGroups(state.chapters) }
    var selectedGroup by remember(item.id) { mutableStateOf<ChapterGroupId?>(null) }
    val effectiveGroup = effectiveChapterGroup(chapterProjection.groups, selectedGroup)
    val chapters = chapterProjection.entriesFor(effectiveGroup)
    val headerKey = Triple(item.id, state.listOrigin, LocalMediaCoverTransitionContext.current?.sourceKey)
    // Compact controls live in the fixed AppBar; the cover and its controls stay here.
    val effectiveHeaderMode = if (item.coverUrl.isNullOrBlank()) DetailHeaderMode.COMPACT else headerMode
    val headerTransition = updateTransition(effectiveHeaderMode, label = "detail-header-layout")
    val headerRetained = headerTransition.currentState != headerTransition.targetState || headerTransition.isRunning
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().eviloVerticalEdgeFade(top = listState.canScrollBackward,
            bottom = listState.canScrollForward), state = listState,
            contentPadding = PaddingValues(bottom = pagePadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
            item(key = "work-header") {
                headerTransition.AnimatedContent(transitionSpec = {
                    (fadeIn(EviloMotion.spatialSpec()) togetherWith
                        (fadeOut(EviloMotion.spatialSpec()) + ExitTransition.KeepUntilTransitionsFinished))
                        .using(SizeTransform(clip = false) { _, _ -> EviloMotion.spatialSpec() })
                }) { mode ->
                    val showHeader = active && mode == headerTransition.targetState && !headerRetained
                    // Keep the route's own visibility scope for catalogue transitions.
                    CompositionLocalProvider(LocalMediaCoverHeader provides MediaCoverHeaderContext(
                        mode, headerRetained, this), LocalEviloPageActive provides showHeader) {
                        val contentWidth = if (mode == DetailHeaderMode.COMPACT)
                            Modifier.widthIn(max = EviloLayout.ContentMaxWidth) else Modifier
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(contentWidth.fillMaxWidth()) {
                                MediaDetailHeader(item, images, coverTransitions, shareCovers, onPluginDetails,
                                    mode, headerKey, sourceName, pagePadding, onCover = { if (showHeader) onCover(it) })
                            }
                        }
                    }
                }
            }
            // Metadata that arrives with the details response fades in and moves its neighbors,
            // instead of replacing the layout in one frame.
            if (capsules.isNotEmpty() || chapterCount != null) item(key = "work-metadata") {
                MediaDetailMetadataCapsules(capsules, chapterCount, Modifier.padding(horizontal = pagePadding)
                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()))
            }
            if (tags.isNotEmpty()) item(key = "tags") {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = pagePadding)
                    .animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    tags.forEach { tag ->
                        Surface(shape = MaterialTheme.shapes.small, color = colors.surfaceContainerHigh,
                            contentColor = colors.onSurfaceVariant) {
                            EviloEllipsisText(text = tag,
                                modifier = Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
                                style = MaterialTheme.typography.labelMedium, maxLines = 1, identity = item.id to tag, enabled = active)
                        }
                    }
                }
            }
            item.description?.takeIf(String::isNotBlank)?.let { description -> item(key = "description") {
                Box(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    ExpandableMediaDescription(description, item.id.toString())
                }
            } }
            if (work != null) item(key = "favorite") {
                val selected = favorited
                if (favoriteReadFailed) OutlinedButton(onClick = { favoriteReadFailed = false; favoriteRetry++ },
                    modifier = Modifier.padding(horizontal = pagePadding), enabled = active) {
                    Text(stringResource(Res.string.library_storage_failed))
                } else OutlinedButton(onClick = {
                    if (selected != null && active && !savingFavorite) {
                        savingFavorite = true
                        detailScope.launch {
                            try { library.setFavorite(work, !selected) }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { toasts.show(favoriteFailure, error = true) }
                            finally { savingFavorite = false }
                        }
                    }
                }, modifier = Modifier.padding(horizontal = pagePadding), enabled = active && selected != null && !savingFavorite) {
                    Icon(if (selected == true) EviloIcons.Check else EviloIcons.Favorite, null)
                    Spacer(Modifier.width(EviloSpacing.Small))
                    Text(stringResource(if (selected == true) Res.string.library_favorite_remove else Res.string.library_favorite_add))
                }
            }
            val entries = configuration.entries.filter { PluginInteractionLocation.WORK_DETAILS in it.locations }
            if (entries.isNotEmpty()) item(key = "plugin-actions") {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = pagePadding),
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    entries.forEach { entry ->
                        OutlinedButton(onClick = { onInteraction(entry.id) }, enabled = active && !state.busy) {
                            Text(entry.label.text())
                        }
                    }
                }
            }
            if (state.access.any { it.status != PluginAccessStatus.READY }) item(key = "access") {
                Box(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    PluginAccessNotice(state, configuration, onAccess, onInteraction = onAccessInteraction)
                }
            }
            val needsAccess = state.access.any { it.status != PluginAccessStatus.READY }
            if (state.savedChapterMissing || state.savedChapterListIncomplete) item(key = "saved-chapter-status") {
                Column(Modifier.padding(horizontal = pagePadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Text(stringResource(if (state.savedChapterMissing) Res.string.library_saved_chapter_missing
                        else Res.string.library_incomplete_chapters), style = MaterialTheme.typography.bodyMedium)
                    if (state.savedChapterListIncomplete) OutlinedButton(onClick = onRetry, enabled = active && !state.busy) {
                        Text(stringResource(Res.string.source_retry))
                    }
                }
            }
            if (state.resumePositionFailure != null && !needsAccess) item(key = "resume-failure") {
                Column(Modifier.padding(horizontal = pagePadding), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Text(stringResource(Res.string.library_resume_load_failed), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onRetry, enabled = active && !state.busy) {
                        Text(stringResource(Res.string.source_retry))
                    }
                }
            }
            if (work != null && resume != null && state.detailsLoaded && !needsAccess &&
                state.resumePositionFailure == null && !state.savedChapterMissing && !state.savedChapterListIncomplete) item(key = "resume") {
                OutlinedButton(onClick = { onResume(work.key) }, enabled = active && !state.busy,
                    modifier = Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                        placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) {
                    Icon(if (video) EviloIcons.Play else EviloIcons.Book, null)
                    Spacer(Modifier.width(EviloSpacing.Small))
                    Text(stringResource(when {
                        !video -> Res.string.reader_resume_action
                        resume?.videoCompleted == true -> Res.string.video_replay
                        else -> Res.string.video_resume
                    }))
                }
            }
            // Edge-to-edge row: its own content padding aligns the first choice with the page.
            if (chapterProjection.groups.size > 1) item(key = "chapter-groups") {
                ChapterGroupSelector(chapterProjection.groups, effectiveGroup, { selectedGroup = it },
                    Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(), placementSpec = EviloMotion.spatialSpec(),
                        fadeOutSpec = EviloMotion.exitSpec()),
                    enabled = active && !state.busy, horizontalPadding = pagePadding)
            }
            if (state.chapters.isEmpty() && !needsAccess && !state.savedChapterMissing && !state.savedChapterListIncomplete) item(key = "chapter-status") {
                MediaLoadStateTransition(state, hasContent = false, label = "chapter-load-state",
                    modifier = Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                        placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())) { displayed ->
                    if (displayed.error != null) MediaLoadFailure(displayed, onRetry,
                        // A failed details request leaves the chapter area empty too; name the
                        // request that actually failed instead of blaming the chapter list.
                        title = if (displayed.detailsLoaded) stringResource(Res.string.source_chapter_list_failed)
                        else mediaFailureTitle(displayed.page))
                    else EviloEmptyState(EviloIcons.Book, stringResource(Res.string.source_no_chapters),
                        stringResource(Res.string.source_load_failed_hint)) {
                        OutlinedButton(onClick = onRetry) { Text(stringResource(Res.string.source_reload)) }
                    }
                }
            }
            itemsIndexed(chapters, key = { _, entry -> "${entry.sourceIndex}:${entry.chapter.id}" }) { index, entry ->
                val chapter = entry.chapter
                val bookmark = work?.let { chapter.libraryBookmarkFor(it.key) }
                val rowEnabled = active && !state.busy
                Surface(Modifier.padding(horizontal = pagePadding).animateItem(fadeInSpec = EviloMotion.componentSpec(),
                    placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                    shape = MaterialTheme.shapes.medium, color = colors.surface,
                    border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable(enabled = rowEnabled, role = Role.Button) { onChapter(entry.sourceIndex) }
                            .heightIn(min = EviloLayout.MinimumTouchTarget).padding(EviloSpacing.Large),
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = MaterialTheme.shapes.small, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                                Text((index + 1).toString().padStart(2, '0'),
                                    Modifier.padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall), style = MaterialTheme.typography.labelMedium)
                            }
                            EviloEllipsisText(if (effectiveGroup == null) chapter.title else entry.displayTitle,
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                identity = item.id to chapter.id, enabled = rowEnabled)
                            if (bookmark == null) Icon(EviloIcons.ChevronRight, null, tint = colors.onSurfaceVariant)
                        }
                        if (work != null && bookmark != null) {
                            val name = if (effectiveGroup == null) chapter.title else entry.displayTitle
                            val failure = stringResource(Res.string.my_chapter_bookmark_change_error)
                            ChapterBookmarkButton(library, work.key, bookmark.id, name,
                                saving = bookmark.id in bookmarkWrites, enabled = rowEnabled) { selected ->
                                if (bookmark.id !in bookmarkWrites) {
                                    bookmarkWrites[bookmark.id] = Unit
                                    detailScope.launch {
                                        try { library.setBookmark(work, bookmark, selected) }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (_: Exception) { toasts.show(failure, error = true) }
                                        finally { bookmarkWrites.remove(bookmark.id) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        headerTransition.AnimatedVisibility(visible = { it == DetailHeaderMode.FULL_WIDTH },
            modifier = Modifier.align(Alignment.TopCenter), enter = EnterTransition.None, exit = ExitTransition.None) {
            val toolbarActive = active && effectiveHeaderMode == DetailHeaderMode.FULL_WIDTH
            DetailCoverToolbar(onBack, onSettings, toolbarActive,
                modifier = Modifier.eviloTransitionInput(toolbarActive),
                scrimModifier = mediaCoverChrome(coverTransitions, this),
                backModifier = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.BACK, this)
                    .then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)),
                settingsModifier = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.SETTINGS, this)
                    .then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)))
        }
    }
}

@Composable
private fun ChapterBookmarkButton(
    library: MediaLibraryStore,
    work: MediaLibraryWorkKey,
    chapterId: String,
    chapterTitle: String,
    saving: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) = key(library, work, chapterId) {
    var retry by remember { mutableStateOf(0) }
    var readFailed by remember { mutableStateOf(false) }
    val checked by produceState<Boolean?>(null, retry) {
        value = null
        try { library.bookmark(work, chapterId).collect { value = it != null } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { value = null; readFailed = true }
    }
    val name = chapterTitle.ifBlank { stringResource(Res.string.my_untitled_chapter) }
    if (readFailed) {
        IconButton(onClick = { readFailed = false; retry++ }, enabled = enabled && !saving) {
            Icon(EviloIcons.Refresh, stringResource(Res.string.my_chapter_bookmark_load_error))
        }
    } else {
        val selected = checked == true
        IconToggleButton(checked = selected, onCheckedChange = onChange, enabled = enabled && !saving && checked != null) {
            Icon(if (selected) EviloIcons.BookmarkChecked else EviloIcons.Bookmark,
                stringResource(if (selected) Res.string.my_chapter_bookmark_remove_named else Res.string.my_chapter_bookmark_add, name))
        }
    }
}

@Composable
private fun MediaDetailHeader(item: MediaItem, images: SessionImages, coverTransitions: SharedTransitionScope,
    shareCovers: Boolean, onPluginDetails: (() -> Unit)?, mode: DetailHeaderMode, headerKey: Any,
    sourceName: String, pagePadding: Dp, onCover: (MediaCoverPreviewTarget) -> Unit) {
    val header = LocalMediaCoverHeader.current
    val active = LocalEviloPageActive.current && header?.retained != true
    val authors = item.authors.map(String::trim).filter(String::isNotEmpty).distinct().joinToString(", ")
    val title = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.TITLE, header?.visibility)
    val authorLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.AUTHORS, header?.visibility)
    val sourceLabel = detailHeaderSharedBounds(coverTransitions, headerKey, DetailHeaderPart.SOURCE, header?.visibility)
    if (item.coverUrl.isNullOrBlank()) {
        Column(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = pagePadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            EviloEllipsisText(text = item.title, modifier = title, style = MaterialTheme.typography.headlineSmall,
                maxLines = 3, identity = item.id, enabled = active)
            DetailAuthorSourceLabels(item, authors, sourceName, authorModifier = authorLabel, sourceModifier = sourceLabel)
        }
    } else if (mode == DetailHeaderMode.FULL_WIDTH) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            // Bound a portrait cover's height on tablets without subcomposing the artwork
            // inside another BoxWithConstraints during the shared lookahead pass.
            Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
                val height = (constraints.maxWidth * 0.75f).toInt().coerceIn(224.dp.roundToPx(), 360.dp.roundToPx())
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }) {
                MediaCover(item, images, coverTransitions, shareCovers, Modifier.fillMaxSize(), onPluginDetails,
                    shape = RectangleShape, onPreview = onCover)
                Box(Modifier.matchParentSize().then(mediaCoverChrome(coverTransitions)).background(Brush.verticalGradient(
                    0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(pagePadding)) {
                    EviloEllipsisText(text = item.title,
                        modifier = title.then(mediaCoverChrome(coverTransitions, fadeWithHeader = false)),
                        color = Color.White, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, identity = item.id, enabled = active)
                }
            }
            DetailAuthorSourceLabels(item, authors, sourceName, Modifier.padding(horizontal = pagePadding), authorLabel, sourceLabel)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(start = pagePadding, end = pagePadding, top = pagePadding),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalAlignment = Alignment.CenterVertically) {
            MediaCover(item, images, coverTransitions, shareCovers,
                Modifier.width(EviloLayout.DetailCoverWidth).aspectRatio(2f / 3f), onPluginDetails, onPreview = onCover)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                EviloEllipsisText(text = item.title, modifier = title, style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, identity = item.id, enabled = active)
                DetailAuthorSourceLabels(item, authors, sourceName, authorModifier = authorLabel, sourceModifier = sourceLabel)
            }
        }
    }
}

/**
 * Scrims, titles and controls painted over a shared cover. During a page transition the cover
 * is drawn in the shared overlay above its page, so this chrome joins the overlay and fades
 * with the page instead of appearing in one frame when the cover returns to the page.
 */
@Composable
private fun mediaCoverChrome(transitions: SharedTransitionScope,
    headerVisibility: AnimatedVisibilityScope? = LocalMediaCoverHeader.current?.visibility,
    fadeWithHeader: Boolean = true): Modifier {
    val page = LocalMediaCoverTransitionContext.current?.visibility
    val header = headerVisibility?.transition
    val preview = LocalMediaCoverPreview.current
    val overlay = with(transitions) {
        // During preview, detail chrome stays above the detail cover but below the Fit image.
        Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = if (preview?.retained == true) 2.5f else 1.5f,
            renderInOverlay = {
                isTransitionActive && (preview?.retained == true ||
                    page?.transition?.let { it.currentState != it.targetState } == true ||
                    fadeWithHeader && header?.let { it.currentState != it.targetState } == true)
            })
    }
    val enter = fadeIn(EviloMotion.spatialSpec())
    val exit = fadeOut(EviloMotion.spatialSpec())
    val pageFade = if (page != null) with(page) { Modifier.animateEnterExit(enter, exit) } else Modifier
    val headerFade = if (fadeWithHeader && headerVisibility != null) with(headerVisibility) {
        Modifier.animateEnterExit(enter, exit)
    } else Modifier
    return overlay.then(pageFade).then(headerFade)
}

@Composable
internal fun MediaLoadFailure(state: MediaBrowserState, onRetry: () -> Unit, modifier: Modifier = Modifier,
    title: String = mediaFailureTitle(state.page)) {
    val active = LocalEviloPageActive.current
    Column(modifier.widthIn(max = EviloLayout.PageStateMaxWidth).fillMaxWidth().padding(EviloSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Icon(EviloIcons.Info, null, tint = MaterialTheme.colorScheme.error)
        Text(title, style = MaterialTheme.typography.titleMedium)
        state.error?.takeIf(String::isNotBlank)?.let { error ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                Column(Modifier.fillMaxWidth().padding(EviloSpacing.Medium), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    Text(stringResource(Res.string.catalog_failure_detail), style = MaterialTheme.typography.labelMedium)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        OutlinedButton(onClick = onRetry, enabled = active) { Text(stringResource(Res.string.source_retry)) }
    }
}

/** A media page, not a child loading/search visibility transition, owns both endpoints. */
internal data class MediaCoverTransitionContext(val visibility: AnimatedVisibilityScope?,
    val sourceKey: String, val origin: MediaBrowserPage)
internal val LocalMediaCoverTransitionContext = compositionLocalOf<MediaCoverTransitionContext?> { null }

internal data class MediaCoverHeaderContext(val mode: DetailHeaderMode, val retained: Boolean,
    val visibility: AnimatedVisibilityScope)
internal val LocalMediaCoverHeader = compositionLocalOf<MediaCoverHeaderContext?> { null }

internal enum class DetailHeaderPart { TITLE, AUTHORS, SOURCE, BACK, SETTINGS }
internal data class MediaCoverHeaderKey(val cover: MediaCoverKey)
private data class DetailHeaderKey(val work: Any, val part: DetailHeaderPart)

@Composable
private fun detailHeaderSharedBounds(transitions: SharedTransitionScope, work: Any, part: DetailHeaderPart,
    visibility: AnimatedVisibilityScope?): Modifier = if (visibility != null) with(transitions) {
    Modifier.sharedBounds(rememberSharedContentState(DetailHeaderKey(work, part)), visibility,
        enter = fadeIn(EviloMotion.spatialSpec()), exit = fadeOut(EviloMotion.spatialSpec()),
        boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
        resizeMode = if (part == DetailHeaderPart.TITLE) SharedTransitionScope.ResizeMode.RemeasureToBounds
            else SharedTransitionScope.ResizeMode.scaleToBounds(), zIndexInOverlay = 2f)
} else Modifier

/** Never share between sessions, source copies, list origins, works or changed artwork. */
internal data class MediaCoverKey(val scope: Any, val mediaId: Any, val url: String,
    val sourceKey: String = "", val origin: MediaBrowserPage = MediaBrowserPage.CATALOG)

internal fun mediaCoverKey(item: MediaItem, scope: Any, sourceKey: String, origin: MediaBrowserPage): MediaCoverKey? =
    item.coverUrl?.takeIf(String::isNotBlank)?.let { MediaCoverKey(scope, item.id, it, sourceKey, origin) }

@Composable
internal fun MediaCover(item: MediaItem, images: SessionImages, transitions: SharedTransitionScope,
    enabled: Boolean, modifier: Modifier, onPluginDetails: (() -> Unit)?,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.medium, onPreview: ((MediaCoverPreviewTarget) -> Unit)? = null) {
    val context = LocalMediaCoverTransitionContext.current
    val header = LocalMediaCoverHeader.current
    val coverKey = context?.let { mediaCoverKey(item, images, it.sourceKey, it.origin) }
    var decoded by remember(coverKey) { mutableStateOf<coil3.Image?>(null) }
    val previewEligible = onPreview != null && header != null && coverKey != null
    val shared = mediaCoverSharedModifier(coverKey, transitions, enabled, shape, previewEligible)
    // Size the endpoint first; the image then draws inside the animated bounds.
    MediaImage(item.coverUrl, emptyMap(), images, item.title,
        modifier.then(shared).clip(shape)
            .then(if (onPreview != null && header != null && coverKey != null) Modifier.clickable(
                enabled = LocalEviloPageActive.current && !header.retained) {
                onPreview(MediaCoverPreviewTarget(item, coverKey, header.mode, decoded))
            } else Modifier),
        onPluginDetails = onPluginDetails, onDecodedImage = if (previewEligible) ({ decoded = it }) else null)
}

/** Page, header-layout and preview transitions keep separate, stable registrations. */
@Composable
internal fun mediaCoverSharedModifier(coverKey: MediaCoverKey?, transitions: SharedTransitionScope,
    enabled: Boolean, shape: androidx.compose.ui.graphics.Shape, previewEligible: Boolean): Modifier {
    val visibility = LocalMediaCoverTransitionContext.current?.visibility
    val preview = LocalMediaCoverPreview.current
    val header = LocalMediaCoverHeader.current
    val sharingEnabled = rememberUpdatedState(enabled && preview?.retained != true && header?.retained != true)
    val config = remember {
        object : SharedTransitionScope.SharedContentConfig {
            override val SharedTransitionScope.SharedContentState.isEnabled: Boolean
                get() = sharingEnabled.value
            override val shouldKeepEnabledForOngoingAnimation: Boolean get() = false
        }
    }
    val headerShared = with(transitions) {
        if (header != null && coverKey != null) Modifier.sharedBounds(
            rememberSharedContentState(MediaCoverHeaderKey(coverKey)), header.visibility,
            enter = fadeIn(EviloMotion.spatialSpec()), exit = fadeOut(EviloMotion.spatialSpec()),
            boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape), zIndexInOverlay = 1f)
        else Modifier
    }
    val previewShared = if (previewEligible && coverKey != null && preview != null && header != null) {
        mediaCoverPreviewModifier(transitions, MediaCoverPreviewKey(coverKey, header.mode),
            visible = !preview.open, shape = shape, zIndexInOverlay = 2f)
    } else Modifier
    val shared = with(transitions) {
        if (visibility != null && coverKey != null) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(coverKey, config),
                animatedVisibilityScope = visibility,
                boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
                enter = fadeIn(EviloMotion.componentSpec()),
                exit = fadeOut(EviloMotion.componentSpec()),
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                clipInOverlayDuringTransition = OverlayClip(shape),
                zIndexInOverlay = 1f,
            )
        } else Modifier
    }
    return previewShared.then(headerShared).then(shared)
}

@Composable
internal fun MediaImage(url: String?, headers: Map<String, String>, loader: SessionImages, description: String,
    modifier: Modifier = Modifier, naturalSize: Boolean = false, pageNumber: Int? = null, onPluginDetails: (() -> Unit)? = null,
    onDecodedImage: ((coil3.Image?) -> Unit)? = null) {
    var attempt by remember(url, headers, loader) { mutableStateOf(0) }
    val request = remember(url, headers, loader, attempt, naturalSize) { loader.request(url, headers, attempt, naturalSize) }
    EviloAsyncImage(request, loader.loader, description, modifier, naturalSize, onRetry = { attempt++ },
        address = url, pageNumber = pageNumber, onPluginDetails = onPluginDetails, onDecodedImage = onDecodedImage)
}
