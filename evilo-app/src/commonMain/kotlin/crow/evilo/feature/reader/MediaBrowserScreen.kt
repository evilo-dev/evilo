package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.EviloImages
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.PluginConnectionState
import crow.evilo.app.PluginLoadTiming
import crow.evilo.feature.browse.PluginInstallProgress
import crow.evilo.plugin.api.PluginFilterOptionQuery
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.app.resources.*
import crow.evilo.architecture.closeResources
import crow.evilo.feature.browse.libraryIssueLabel
import crow.evilo.feature.browse.libraryRecoveryLabel
import crow.evilo.feature.browse.PluginLoadDiagnosticsDialog
import crow.evilo.feature.library.LibraryFailure
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.libraryWorkSnapshot
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.forFilterSurface
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterSurface
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.ui.EviloAppBarAction
import crow.evilo.ui.EviloAppBarTitle
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.eviloImeVisible
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloLoadingState
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.eviloOrdinaryAppBarSpace
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.EviloBackHandler
import crow.evilo.ui.EviloRetryState
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.LocalEviloAnimatedVisibilityScope
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.rememberEviloBackAction
import crow.evilo.ui.rememberEviloBackTransition
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import crow.evilo.feature.library.MAX_LIBRARY_COVER_BYTES
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun MediaBrowserRoute(session: MediaSourceSession?, kind: MediaKind, onClose: () -> Unit, modifier: Modifier = Modifier,
    onReopen: () -> Unit = onClose, onPluginDetails: (() -> Unit)? = null, loadTimings: List<PluginLoadTiming> = emptyList(),
    pluginName: String = "", pluginVersion: String = "", connecting: Boolean = false, connectionError: String? = null,
    installationKey: String = "", chromeKey: String? = null, saved: MediaLibraryLaunch? = null,
    libraryIssue: LibraryIssue? = null, onLibraryRecovery: (LibraryIssue) -> Unit = {},
    initialItem: crow.evilo.model.MediaItem? = null, initialChapterId: String? = null,
    unmanagedSession: Boolean = false, loadingPlugin: PluginConnectionState? = null) {
    val imageLoader = koinInject<EviloImages>()
    val sessionOwner = koinInject<crow.evilo.app.AppPluginController>()
    val offlineDownloadManager = koinInject<crow.evilo.feature.downloads.OfflineDownloadManager>()
    val browserSession = remember(session, sessionOwner, unmanagedSession, installationKey, offlineDownloadManager) {
        if (session == null) null
        else if (unmanagedSession) session
        else {
            val retained = try { sessionOwner.retainSession(session) }
            catch (_: PluginSessionClosedException) { null }
            retained?.let { crow.evilo.feature.downloads.OfflineFirstMediaSourceSession.wrap(it, installationKey, offlineDownloadManager.store) }
        }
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
    val translationOptions = rememberTranslationOptions(rawState, browserSession, installationKey)
    val experienceStore = koinInject<ReaderExperienceStore>()
    val library = koinInject<MediaLibraryStore>()
    val guideSession = remember(experienceStore) { ReaderGuideSession() }
    // Own capture above the details/reader transition: opening the first chapter must not
    // cancel it. A list of saved works never opens a plugin or reads a stored remote URL.
    val coverItem = observed.selectedItem?.takeIf { !unmanagedSession && observed.detailsLoaded &&
        it.accessRequirements.isEmpty() && observed.access.all { access -> access.status == crow.evilo.plugin.api.PluginAccessStatus.READY } }
    LaunchedEffect(images, installationKey, coverItem?.id, coverItem?.coverUrl) {
        if (images == null || coverItem == null || browserSession == null) return@LaunchedEffect
        val work = browserSession.libraryWorkSnapshot(installationKey, coverItem) ?: return@LaunchedEffect
        val request = images.request(coverItem.coverUrl, emptyMap()) ?: return@LaunchedEffect
        try {
            library.snapshot(work.key).first { it != null }
            if (library.workCover(work.key) == null) {
                val original = images.original(request)
                if (original.bytes.size <= MAX_LIBRARY_COVER_BYTES) {
                    images.approveOriginal(request)
                    library.saveWorkCover(work.key, original.bytes)
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Network or storage failure here must not interrupt reading. */ }
    }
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
    // A visual theme capture may suspend content input, never the page's Back ownership.
    val pageActive = routeActive && ownsBack
    val contentActive = pageActive && !crow.evilo.ui.LocalEviloThemeReveal.current.running
    val displaySettings = catalogDisplay.preferences.effective(installationKey)
    val preferredHeaderMode = displaySettings.detailHeaderMode
    val headerMode = previewTarget?.headerMode?.takeIf { previewRetained } ?: preferredHeaderMode
    androidx.compose.runtime.SideEffect {
        coverStatusBar.value = pageActive && connected && (previewRetained ||
            state.page == MediaBrowserPage.DETAILS && !state.savedReferenceUnavailable &&
                !state.selectedItem?.coverUrl.isNullOrBlank() && headerMode == DetailHeaderMode.FULL_WIDTH)
    }
    if (accessOpen && contentActive && connected && controller != null && legacyAccessAvailable) PluginFilterSheet(
        configuration, emptyMap(), MediaCatalogSort.SOURCE, "", "",
        onApply = { _, _, _, _ -> }, onCredential = controller::grantCredential, onDismiss = { accessOpen = false },
        authorizedRequirements = state.authorizedRequirements, onRevoke = controller::revokeCredential,
        onRetryAccess = { controller.dispatch(MediaBrowserIntent.Retry) }, accessOnly = true)
    val releaseSearchFocus: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val openInteraction: (String, PluginInteractionLocation, String?) -> Unit = { entry, location, requirement ->
        if (contentActive && connected && !previewRetained && !accessOpen && !settingsOpen && !catalogSettingsOpen) {
            releaseSearchFocus()
            controller?.dispatch(MediaBrowserIntent.OpenInteraction(entry, location, requirement))
        }
    }
    val interactionSource = browserSession?.source?.descriptor?.name ?: pluginName
    val interactionOwner = stringResource(Res.string.plugin_interaction_owner, interactionSource)
    if (interactionScreen != null && controller != null && contentActive && connected) PluginInteractionSheet(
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
    // A mixed catalog (or a direct entry) may have a different header from the current work.
    val coverlessSettings = if (state.page == MediaBrowserPage.DETAILS) state.selectedItem?.coverUrl.isNullOrBlank()
        else isCoverlessCatalog(descriptorExtensions, state.items)
    if (catalogSettingsOpen && state.page in setOf(MediaBrowserPage.CATALOG, MediaBrowserPage.DETAILS) && connected && contentActive) MediaCatalogSettingsSheet(
        catalogDisplay, installationKey, catalogDisplayStore::dispatch, onDismiss = { catalogSettingsOpen = false },
        detailsOnly = state.page == MediaBrowserPage.DETAILS, coverless = coverlessSettings)
    if (settingsOpen && contentActive && connected && state.page == MediaBrowserPage.READER) ReaderTheme(effectiveReaderSettings.background) {
        ReaderSettingsSheet(readerSettings, kind = state.kind,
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
        androidx.compose.ui.backhandler.BackHandler(
            enabled = browserBackEnabled,
            onBack = remember {
                {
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
                    if (current()) (owner?.back ?: latestOnClose)()
                }
            })
    }
    EviloBackHandler(pageActive && nestedBack && !overlayOpen,
        backTransition, state, navigationKey = session to currentMediaKey, onBack = performBack,
        canHandle = nestedStillCurrent)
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
    var opened by remember(controller, saved, initialItem) { mutableStateOf(false) }
    LaunchedEffect(controller, saved, initialItem, initialChapterId, routeActive) {
        if (controller != null && routeActive && !opened) {
            opened = true
            controller.dispatch(
                when {
                    saved != null -> MediaBrowserIntent.OpenSaved(saved)
                    initialItem != null -> MediaBrowserIntent.OpenExternalItem(initialItem, initialChapterId)
                    else -> MediaBrowserIntent.Search("")
                },
            )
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
    val readyForBarActions = contentActive && !overlayOpen
    val latestOnBack by rememberUpdatedState(back)
    val stableOnBack: () -> Unit = remember { { latestOnBack() } }
    val latestEscape by rememberUpdatedState(escape)
    val stableEscape: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = remember { { latestEscape(it) } }
    val latestOnSettings by rememberUpdatedState<() -> Unit>({ releaseSearchFocus(); catalogSettingsOpen = true })
    val latestOnInteraction by rememberUpdatedState<(String, PluginInteractionLocation) -> Unit>({ entry, location -> openInteraction(entry, location, null) })
    val latestOnAccess by rememberUpdatedState<(() -> Unit)?>(if (legacyAccessAvailable) ({ releaseSearchFocus(); accessOpen = true }) else null)
    val latestOnDiagnostics by rememberUpdatedState<(() -> Unit)?>(if (loadTimings.isNotEmpty()) ({ showLoadDiagnostics = true }) else null)
    // Hold plain structural state rather than a @Composable lambda in rememberUpdatedState:
    // Compose reuses the same ComposableLambdaImpl instance across recompositions, so a
    // lambda-backed MutableState never notifies the hosted TopAppBar when connected flips true.
    val barActionsState by rememberUpdatedState(
        MediaBrowserBarActionsState(
            page = state.page,
            busy = state.busy,
            savedReferenceUnavailable = state.savedReferenceUnavailable,
            hasSaved = saved != null,
            enabled = readyForBarActions,
            connected = connected,
            configuration = configuration,
            hasAccess = legacyAccessAvailable,
            hasDiagnostics = loadTimings.isNotEmpty(),
        ),
    )
    val stableBarActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = remember {
        {
            val current = barActionsState
            MediaBrowserBarActions(
                page = current.page,
                busy = current.busy,
                savedReferenceUnavailable = current.savedReferenceUnavailable,
                hasSaved = current.hasSaved,
                enabled = current.enabled,
                connected = current.connected,
                configuration = current.configuration,
                onSettings = { latestOnSettings() },
                onInteraction = { entry, location -> latestOnInteraction(entry, location) },
                onAccess = if (current.hasAccess) ({ latestOnAccess?.invoke() }) else null,
                onDiagnostics = if (current.hasDiagnostics) ({ latestOnDiagnostics?.invoke() }) else null,
            )
        }
    }
    val barSpec = MediaBrowserBarSpec(
        title = mediaBrowserBarTitle(state, saved, resolvedPluginName),
        subtitle = mediaBrowserBarSubtitle(state, saved, resolvedPluginVersion),
        backEnabled = pageActive && !overlayOpen,
        onBack = stableOnBack,
        onKeyEvent = stableEscape,
        actions = stableBarActions,
    )
    val barOwner = remember(chromeKey) { Any() }
    DisposableEffect(host, barOwner) { onDispose { host?.remove(barOwner) } }
    SideEffect {
        if (host != null && chromeKey != null && routeActive) {
            host.publish(chromeKey, barOwner, if (useShellBar) barSpec else null, reading = readerHasPage(state, connected))
        } else host?.remove(barOwner)
    }
    val shellBarPublished = hosted &&
        host.entry(chromeKey)?.let { it.owner === barOwner && it.spec != null } == true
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
    val displayedActive = LocalEviloPageActive.current && contentActive && !previewRetained && !interactionOpen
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
    ReaderPageSurface(if (reading) displayedReaderSettings.background else ReaderBackground.THEME, canvas = !reading) {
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
            // The art stays edge-to-edge; detail text and chapter actions align with the other page bodies.
            val detailPadding = pagePadding + ((maxWidth - EviloLayout.ContentMaxWidth) / 2).coerceAtLeast(0.dp)
            Column(Modifier.fillMaxSize()) {
            if (saved != null && (savedIssue != null || !displayed.savedEntry || !connected)) {
                val issue = savedIssue ?: LibraryIssue(LibraryFailure.REQUEST_FAILED).takeIf {
                    session != null && !connected
                }
                SavedWorkUnavailable(saved.work, issue, onReopen, onLibraryRecovery, Modifier.weight(1f), pagePadding)
            } else if (session == null) {
                PendingPluginCatalog(connecting, connectionError, kind,
                    pagePadding, onReopen, onPluginDetails, Modifier.weight(1f), loadingPlugin)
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
                                if (surface == null || !mediaSupportsDynamicFilterOptions(configuration, surface)) null
                                else BrowserFilterOptionLoader(controller, surface)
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
                                MediaBrowserPage.DETAILS -> {
                                    val retainDownloadSession = remember(session, sessionOwner, unmanagedSession) {
                                        if (unmanagedSession) null else ({ sessionOwner.retainSession(session) })
                                    }
                                    MediaDetails(displayed, images,
                                        { if (displayedActive) { releaseSearchFocus(); controller.dispatch(MediaBrowserIntent.OpenChapter(it)) } }, pagePadding, onPluginDetails, retry,
                                        onResume = { if (displayedActive) { releaseSearchFocus(); controller.dispatch(MediaBrowserIntent.ResumeWork(it)) } },
                                        coverTransitions = coverTransitions, shareCovers = true,
                                        configuration = configuration, onAccess = openAccess, onAccessInteraction = openAccessInteraction,
                                        onInteraction = { entry -> if (displayedActive) openInteraction(entry, PluginInteractionLocation.WORK_DETAILS, null) },
                                        library = library, work = work.takeIf { displayed.detailsLoaded },
                                        headerMode = headerMode, scrollMode = displaySettings.detailScrollMode, bodyPadding = detailPadding,
                                        sourceName = pluginName.ifBlank { session.source.descriptor.name },
                                        sourceLanguage = session.source.descriptor.languages.singleOrNull(),
                                        onBack = back, onSettings = { if (displayedActive) catalogSettingsOpen = true },
                                        onCover = { target -> if (displayedActive && !backTransition.ordinaryTransitionRunning && !coverTransitions.isTransitionActive) {
                                            previewTarget = target; previewOpen = true
                                        } },
                                        downloadSession = if (unmanagedSession) null else browserSession,
                                        retainDownloadSession = retainDownloadSession,
                                        downloadManager = offlineDownloadManager)
                                }
                                MediaBrowserPage.READER -> {
                                    val downloadedFlow = remember(offlineDownloadManager, work?.key) {
                                        work?.key?.let { offlineDownloadManager.store.downloadedChapterIds(it) }
                                            ?: MutableStateFlow(emptySet())
                                    }
                                    val downloadedChapterIds by downloadedFlow.collectAsState(initial = emptySet())
                                    MediaContentRoute(displayed, browserSession ?: session, images,
                                        displayedReaderSettings,
                                        { if (displayedActive) { releaseSearchFocus(); controller.dispatch(MediaBrowserIntent.OpenChapter(it)) } }, back, close,
                                        onSettings = { if (displayedActive) settingsOpen = true }, onPluginDetails = onPluginDetails,
                                        onRetry = retry, installationKey = installationKey,
                                        onAccess = openAccess, guideSession = guideSession, onAccessInteraction = openAccessInteraction,
                                        guideEnabled = !settingsOpen && !accessOpen && !interactionOpen, libraryWork = work,
                                        downloadedChapterIds = downloadedChapterIds, library = library,
                                        translationOptions = translationOptions.takeIf { displayed.selectedItem?.id == rawState.selectedItem?.id })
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
        androidx.compose.ui.backhandler.BackHandler(enabled = pageActive && previewRetained) {
            previewOpen = false
        }
    }
    }
    }
    }
    }
}

private class BrowserFilterOptionLoader(private val controller: MediaBrowserController,
    private val surface: PluginFilterSurface) : PluginFilterOptionLoader {
    override suspend fun load(query: PluginFilterOptionQuery,
        draft: Map<String, PluginFilterValue>) = controller.queryFilterOptions(surface, query, draft)
    override fun cached(query: PluginFilterOptionQuery,
        draft: Map<String, PluginFilterValue>) = controller.cachedFilterOptions(surface, query, draft)
}

internal fun mediaSupportsDynamicFilterOptions(configuration: PluginConfiguration, surface: PluginFilterSurface?): Boolean =
    surface != null && configuration.forFilterSurface(surface).groups.any { group ->
        group.fields.any { it.dynamicOptions }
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
    when (state.page) {
        MediaBrowserPage.DETAILS -> stringResource(Res.string.work_details_title)
        MediaBrowserPage.SEARCH -> stringResource(Res.string.source_search)
        else -> state.selectedItem?.title ?: saved?.work?.title ?: pluginName
    }

@Composable
private fun mediaBrowserBarSubtitle(state: MediaBrowserState, saved: MediaLibraryLaunch?, version: String): String? =
    if (state.page != MediaBrowserPage.DETAILS && state.page != MediaBrowserPage.SEARCH &&
        saved == null && version.isNotBlank()) stringResource(Res.string.source_plugin_version, version) else null

internal data class MediaBrowserBarActionsState(
    val page: MediaBrowserPage,
    val busy: Boolean,
    val savedReferenceUnavailable: Boolean,
    val hasSaved: Boolean,
    val enabled: Boolean,
    val connected: Boolean,
    val configuration: PluginConfiguration,
    val hasAccess: Boolean,
    val hasDiagnostics: Boolean,
)

@Composable
internal fun MediaBrowserBarActions(
    page: MediaBrowserPage,
    busy: Boolean,
    savedReferenceUnavailable: Boolean,
    hasSaved: Boolean,
    enabled: Boolean,
    connected: Boolean,
    configuration: PluginConfiguration,
    onSettings: () -> Unit,
    onInteraction: (String, PluginInteractionLocation) -> Unit,
    onAccess: (() -> Unit)?,
    onDiagnostics: (() -> Unit)?,
) {
    val details = page == MediaBrowserPage.DETAILS
    val location = when (page) {
        MediaBrowserPage.CATALOG -> PluginInteractionLocation.CATALOG.takeIf { !hasSaved }
        MediaBrowserPage.SEARCH -> PluginInteractionLocation.SEARCH
        else -> null
    }
    val entries = if (location != null && connected) configuration.entries.filter { location in it.locations } else emptyList()
    PluginInteractionMenu(entries, enabled = enabled && !busy,
        onOpen = { if (location != null) onInteraction(it, location) },
        onLegacyAccess = onAccess.takeIf { location != null && connected })
    val showSettings = connected && !savedReferenceUnavailable && (details || page == MediaBrowserPage.CATALOG && !hasSaved)
    EviloAppBarAction(showSettings) {
        IconButton(
            onClick = onSettings,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Settings, stringResource(if (details) Res.string.detail_settings_title else Res.string.catalog_display_title))
        }
    }
    EviloAppBarAction(LocalAppDiagnostics.current && onDiagnostics != null) {
        IconButton(onClick = { onDiagnostics?.invoke() }, enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
            Icon(EviloIcons.Info, stringResource(Res.string.plugin_debug_timings))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaBrowserBar(state: MediaBrowserState, saved: MediaLibraryLaunch?, pluginName: String, version: String,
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
            IconButton(
                onClick = onBack,
                enabled = enabled,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) { Icon(EviloIcons.Back, stringResource(Res.string.source_back)) }
        },
        actions = {
            MediaBrowserBarActions(
                page = state.page,
                busy = state.busy,
                savedReferenceUnavailable = state.savedReferenceUnavailable,
                hasSaved = saved != null,
                enabled = enabled,
                connected = connected,
                configuration = configuration,
                onSettings = onSettings,
                onInteraction = onInteraction,
                onAccess = onAccess,
                onDiagnostics = onDiagnostics,
            )
        },
        expandedHeight = crow.evilo.ui.eviloOrdinaryAppBarHeight(),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
        windowInsets = WindowInsets(0, 0, 0, 0),
    )
}

@Composable
internal fun SavedWorkUnavailable(work: MediaLibraryWorkSnapshot, issue: LibraryIssue?, onRetry: () -> Unit,
    onRecovery: (LibraryIssue) -> Unit, modifier: Modifier, pagePadding: Dp) {
    val active = LocalEviloPageActive.current
    Box(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(pagePadding), contentAlignment = Alignment.Center) {
        if (issue == null) EviloLoadingState(stringResource(Res.string.source_loading_content))
        else {
            val title = stringResource(Res.string.library_unavailable)
            val reason = libraryIssueLabel(issue)
            val recovery: @Composable () -> Unit = {
                libraryRecoveryLabel(issue)?.let { label ->
                    EviloButton(label, { onRecovery(issue) }, enabled = active, maxLines = 2)
                }
            }
            if (issue.reason in setOf(LibraryFailure.REQUEST_FAILED, LibraryFailure.SOURCE_CHANGED, LibraryFailure.STORAGE_FAILED)) {
                EviloRetryState(title, reason, onRetry, retryLabel = stringResource(Res.string.source_retry), secondaryAction = recovery)
            } else EviloEmptyState(EviloIcons.kind(work.key.mediaId.kind), title, reason) { recovery() }
        }
    }
}

@Composable
internal fun PendingPluginCatalog(loading: Boolean, error: String?, kind: MediaKind, pagePadding: Dp,
    onRetry: () -> Unit, onPluginDetails: (() -> Unit)?, modifier: Modifier = Modifier,
    loadingPlugin: PluginConnectionState? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = pagePadding)) {
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            if (loading && error == null && loadingPlugin != null) PluginInstallProgress(
                loadingPlugin, Modifier.widthIn(max = EviloLayout.PageStateMaxWidth))
            else if (loading && error == null) EviloLoadingState(stringResource(Res.string.source_loading_content))
            else MediaLoadFailure(MediaBrowserState(kind,
                error = error ?: stringResource(Res.string.plugin_session_closed)), onRetry) {
                onPluginDetails?.let { details ->
                    EviloButton(stringResource(Res.string.plugin_details), details,
                        icon = EviloIcons.Info, enabled = LocalEviloPageActive.current, maxLines = 2)
                }
            }
        }
    }
}
