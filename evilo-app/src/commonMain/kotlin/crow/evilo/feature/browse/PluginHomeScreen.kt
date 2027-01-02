package crow.evilo.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import crow.evilo.app.EviloImages
import crow.evilo.app.resources.*
import crow.evilo.feature.library.LibraryFailure
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.LibraryUpdateCheck
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryOpenTarget
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryUpdates
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.feature.library.MyLibraryScreen
import crow.evilo.feature.library.MyLibrarySection
import crow.evilo.feature.library.MyUpdateFailure
import crow.evilo.feature.library.MyUpdatesPresentation
import crow.evilo.feature.library.installationKey
import crow.evilo.feature.reader.ImageFailure
import crow.evilo.feature.reader.LocalMediaBrowserBarHost
import crow.evilo.feature.reader.MediaBrowserBarHost
import crow.evilo.feature.reader.MediaBrowserRoute
import crow.evilo.feature.settings.AppAboutScreen
import crow.evilo.feature.settings.AppSafetyScreen
import crow.evilo.feature.settings.SettingsScreen
import crow.evilo.feature.settings.SettingsSearchScreen
import crow.evilo.feature.settings.AboutLibrariesScreen
import crow.evilo.feature.settings.settingsSectionTitle
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.catalog.PluginBlockCode
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloAppBarAction
import crow.evilo.ui.EviloAppBarActions
import crow.evilo.ui.EviloAppBarTitle
import crow.evilo.ui.EviloAsyncImage
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloButtonTone
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloGlassSurface
import crow.evilo.ui.EviloIconButton
import crow.evilo.ui.EviloIconButtonStyle
import crow.evilo.ui.EviloSoftHeading
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloElevation
import crow.evilo.ui.EviloEmptyState
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMenuEntry
import crow.evilo.ui.EviloMenuPopup
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloNavigationScrim
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.EviloBackHandler
import crow.evilo.ui.rememberEviloBackTransition
import crow.evilo.ui.EviloSearchField
import crow.evilo.ui.EviloSectionHeader
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloToastHost
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.ImagePresentation
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.captureEviloNavigationBackdrop
import crow.evilo.ui.eviloImeVisible
import crow.evilo.ui.eviloOrdinaryAppBarSpace
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.rememberEviloNavigationBackdrop
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

@Composable
internal fun PluginHome() {
    val store = koinInject<PluginHomeStore>()
    val state by store.state.collectAsState()
    val toasts = remember { EviloToastState() }
    val images = koinInject<EviloImages>()
    val library = koinInject<MediaLibraryStore>()
    val artwork = remember(images, library) { crow.evilo.ui.SavedArtwork(images, library) }
    val transport = koinInject<crow.evilo.network.ktor.BoundedHttpTransport>()
    val translation = remember(transport) {
        crow.evilo.feature.reader.TranslationService { endpoint, source, target, key ->
            crow.evilo.feature.reader.LibreTranslateClient(transport, endpoint, source, target, key)
        }
    }
    CompositionLocalProvider(LocalEviloToastState provides toasts, crow.evilo.ui.LocalSavedArtwork provides artwork,
        crow.evilo.feature.reader.LocalTranslationService provides translation) {
        PluginHomeScreen(state, images, koinInject(), store::dispatch)
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun PluginHomeScreen(state: PluginHomeState, images: EviloImages, host: HostDescriptor, dispatch: (PluginHomeIntent) -> Unit) {
    val page = state.page
    val active = (page as? HomePage.PluginBrowser)?.let { state.activeBrowser(it) }
    val themeReveal = crow.evilo.ui.LocalEviloThemeReveal.current
    val themeRevealing = themeReveal.running
    val fullscreenOverlay = crow.evilo.ui.LocalEviloFullscreenOverlay.current
    val browserPage = isHomeBrowserPage(page)
    val backEnabled = page != null || state.overlay != null
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = eviloImeVisible()
    var capsuleFocused by remember(page == null) { mutableStateOf(false) }
    val capsuleOverlay = state.overlay?.takeIf { it == HomeOverlay.ContentKinds || it == HomeOverlay.More }
    val capsuleMenu = capsuleOverlay != null
    val capsuleTransition = updateTransition(capsuleOverlay, label = "capsule-overlay")
    val shellInput = !themeRevealing && !fullscreenOverlay.active
    LaunchedEffect(capsuleOverlay, shellInput, page) {
        if (capsuleOverlay != null && (!shellInput || page != null)) {
            dispatch(PluginHomeIntent.DismissExpectedOverlay(capsuleOverlay))
        }
    }
    val savedPages = rememberSaveableStateHolder()
    val backTransition = rememberEviloBackTransition(state, ::homeTransitionKey)
    val navigationKey = Triple(state.displayedKind to state.rootDestination, state.pages, state.overlay)
    val releaseSearchFocus: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val performBack: () -> Unit = {
        if (!fullscreenOverlay.active) {
            if (capsuleOverlay != null) dispatch(PluginHomeIntent.DismissExpectedOverlay(capsuleOverlay))
            else {
                releaseSearchFocus()
                dispatch(PluginHomeIntent.Back)
            }
        }
    }
    val back = crow.evilo.ui.rememberEviloBackAction(backTransition, state, navigationKey,
        backEnabled && !fullscreenOverlay.active, onBack = performBack)
    val closeBrowser = crow.evilo.ui.rememberEviloBackAction(backTransition, state, navigationKey,
        browserPage && !fullscreenOverlay.active) {
        releaseSearchFocus()
        dispatch(if (page is HomePage.OfflineBrowser) PluginHomeIntent.Back else PluginHomeIntent.ClosePlugin)
    }
    val latestHomeState by rememberUpdatedState(state)
    val browserBackOwner = remember(back, closeBrowser) {
        crow.evilo.ui.EviloBrowserBackOwner(back, closeBrowser,
            canHandle = { key ->
                isHomeBrowserPage(latestHomeState.page) && latestHomeState.overlay == null &&
                    homeTransitionKey(latestHomeState) == key
            })
    }
    val rootBack = crow.evilo.ui.rememberEviloRootBackAction(page == null && state.overlay == null,
        navigationKey, imeVisible,
        enabled = !fullscreenOverlay.active)
    val pageDispatch: (PluginHomeIntent) -> Unit = { intent ->
        if (intent == PluginHomeIntent.Back) back()
        else {
            // A page action must not navigate underneath a retained old-theme frame.
            themeReveal.finishForNavigation()
            dispatch(intent)
        }
    }
    val toasts = LocalEviloToastState.current
    val latestState by rememberUpdatedState(state)
    var homeToastId by remember { mutableStateOf<Long?>(null) }
    val error = state.actionError ?: state.connection.error?.takeIf { active == null && page !is HomePage.PluginBrowser }
    val errorTitle = stringResource(Res.string.home_error)
    val installedMessage = stringResource(Res.string.plugin_installed_notice)
    val browseAction = stringResource(Res.string.plugin_browse)
    val searchLabels = browseSearchLabels()
    LaunchedEffect(homePageKey(state)) {
        // Selecting a tab with the keyboard must not move focus away from the capsule.
        if (page == null && capsuleFocused) return@LaunchedEffect
        if (browserPage) {
            // The browser takes its own focus; never carry the outgoing search IME into it.
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        } else if (page != HomePage.SettingsSearch && shellInput) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            focus.requestFocus()
        }
    }
    LaunchedEffect(searchLabels) { dispatch(PluginHomeIntent.SetSearchLabels(searchLabels)) }
    LaunchedEffect(error, state.actionError, state.connection.error, state.notice) {
        homeToastId?.let { toasts.dismiss(it, notify = false) }
        val notice = state.notice
        homeToastId = when {
            error != null -> toasts.show(error, title = errorTitle, error = true, onDismiss = {
                dispatch(PluginHomeIntent.DismissTransientError(expectedActionError = state.actionError,
                    expectedConnectionError = state.connection.error?.takeIf { state.actionError == null }))
            })
            notice != null -> toasts.show(installedMessage, actionLabel = browseAction,
                onAction = { dispatch(PluginHomeIntent.OpenPlugin(notice.installationKey)) },
                onDismiss = { if (latestState.notice == notice) dispatch(PluginHomeIntent.DismissNotice) })
            else -> null
        }
    }
    // A browser mounts the appropriate child callback for catalog or nested Back.
    // The parent must not remain a fallback that can close a nested media route.
    // Android's IME consumes the first system Back. Keep the page callback enabled
    // beneath it so a second Back cannot fall through during IME inset updates.
    EviloBackHandler(backEnabled && (!browserPage || state.overlay != null) &&
        !fullscreenOverlay.active, backTransition, state,
        navigationKey = navigationKey, onBack = performBack)
    val barHost = remember { MediaBrowserBarHost() }
    // One shared layout spans both mounted settings pages, not one layout per endpoint.
    SharedTransitionLayout {
        CompositionLocalProvider(
            crow.evilo.feature.settings.LocalSettingsSharedTransitionScope provides this,
            LocalMediaBrowserBarHost provides barHost,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val expanded = maxWidth >= EviloLayout.ExpandedBreakpoint
                val capsuleScroll = remember(state.displayedKind, state.rootDestination, page == null) { HomeCapsuleScroll() }
                val showCapsule = page == null && (!imeVisible || capsuleMenu) &&
                    (!capsuleScroll.hidden || capsuleFocused || capsuleMenu)
                val capsuleVisibility = remember { MutableTransitionState(showCapsule) }
                capsuleVisibility.targetState = showCapsule
                val drawingCapsule = showCapsule || capsuleVisibility.currentState || !capsuleVisibility.isIdle
                // A dialog's keyboard must not repaginate the reader behind it or renumber a jump target.
                val reading = browserPage && barHost.entry(homeTransitionKey(state))?.reading == true
                val homeInsets = if (reading) Modifier else Modifier.imePadding()
                // One focus target also receives Escape from controls outside the moving pages.
                Box(Modifier.fillMaxSize().then(homeInsets).onPreviewKeyEvent {
                    val browserOwnsEscape = browserPage && state.overlay == null &&
                        (active != null || barHost.entry(homeTransitionKey(state)) != null)
                    if ((!imeVisible || page == HomePage.SettingsSearch) &&
                        it.key == Key.Escape && it.type == KeyEventType.KeyUp) {
                        when {
                            fullscreenOverlay.active -> { fullscreenOverlay.dismiss(); true }
                            browserOwnsEscape -> false
                            else -> { if (backEnabled) back() else rootBack(); true }
                        }
                    } else false
                }.focusRequester(focus).focusable()) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        contentWindowInsets = homeBodyWindowInsets(page),
                        topBar = { HomeShellAppBar(state, barHost, pageDispatch, enabled = !fullscreenOverlay.active) },
                    ) { padding ->
                        var contentBounds by remember { mutableStateOf<Rect?>(null) }
                        var capsuleBounds by remember { mutableStateOf<Rect?>(null) }
                        Box(Modifier.fillMaxSize().onGloballyPositioned { contentBounds = it.boundsInRoot() }) {
                            val backdrop = if (drawingCapsule) rememberEviloNavigationBackdrop() else null
                            EviloPageTransition(state, contentKey = ::homeTransitionKey, depth = { it.pages.size },
                                modifier = Modifier.captureEviloNavigationBackdrop(backdrop),
                                label = "home-page", backState = backTransition) { displayed ->
                                val displayedPage = displayed.page
                                val contentWidth = when (displayedPage) {
                                    null, is HomePage.SourceCatalog, HomePage.InstalledPlugins,
                                    is HomePage.GlobalSearch, HomePage.PluginUpdates, HomePage.Downloads, HomePage.Statistics ->
                                        EviloLayout.ContentMaxWidth
                                    is HomePage.Settings -> if (displayedPage.section == SettingsSection.ROOT) EviloLayout.ContentMaxWidth
                                        else EviloLayout.ReaderMaxWidth
                                    else -> EviloLayout.ReaderMaxWidth
                                }
                                val sceneInsets = when {
                                    displayedPage is HomePage.PluginBrowser || displayedPage is HomePage.OfflineBrowser -> Modifier
                                    displayedPage == page -> Modifier.padding(padding).consumeWindowInsets(padding)
                                    else -> Modifier.eviloOrdinaryAppBarSpace().windowInsetsPadding(homeBodyWindowInsets(displayedPage))
                                }
                                val edgeToEdge = displayedPage is HomePage.PluginBrowser ||
                                    displayedPage is HomePage.OfflineBrowser ||
                                    displayedPage is HomePage.PluginDetail
                                Box(sceneInsets.then(if (edgeToEdge) Modifier else Modifier.widthIn(max = contentWidth)).fillMaxSize()) {
                                    val routeKey = homeTransitionKey(displayed)
                                    savedPages.SaveableStateProvider(routeKey) {
                                        when (displayedPage) {
                                            null -> EviloContentTransition(displayed, Modifier.fillMaxSize(),
                                                contentKey = ::homeRootKey, label = "home-destination", direction = ::homeRootDirection) { root ->
                                                val kind = root.displayedKind
                                                val visibleInput = LocalEviloPageActive.current && shellInput
                                                val input = visibleInput && state.overlay == null
                                                CompositionLocalProvider(LocalHomeCapsuleScroll provides capsuleScroll.takeIf { input && !imeVisible && page == null }) {
                                                    savedPages.SaveableStateProvider(homeRootKey(root)) {
                                                        val libraryInput = visibleInput && !state.selectingKind
                                                        // Keep controls visually enabled under the menu scrim; only input is blocked.
                                                        Box(Modifier.fillMaxSize().eviloTransitionInput(state.overlay == null)) {
                                                        when (root.rootDestination) {
                                                            HomeDestination.BROWSE -> PluginBrowseScreen(root, images, dispatch,
                                                                enabled = visibleInput, displayedKind = kind)
                                                            HomeDestination.HISTORY -> MyLibraryRoute(MyLibrarySection.HISTORY, kind, libraryInput, dispatch)
                                                            HomeDestination.UPDATES -> MyLibraryRoute(MyLibrarySection.UPDATES, kind, libraryInput, dispatch)
                                                            HomeDestination.FAVORITES -> MyLibraryRoute(MyLibrarySection.FAVORITES, kind, libraryInput, dispatch)
                                                        }
                                                        }
                                                    }
                                                }
                                            }
                                            HomePage.Sources -> PluginSourcesScreen(displayed, dispatch)
                                            HomePage.AddSource -> AddPluginSourceScreen(displayed, dispatch)
                                            is HomePage.SourceCatalog -> SourceCatalogScreen(displayed, displayedPage.id, images, dispatch)
                                            is HomePage.SourceSettings -> PluginSourceSettingsScreen(displayed, displayedPage.id, dispatch)
                                            is HomePage.PluginDetail -> displayed.entries[displayedPage.key]?.let { PluginDetailScreen(displayed, it, images, dispatch) }
                                            is HomePage.ChooseSource -> ChoosePluginSourceScreen(displayed, displayedPage.pluginId, images, dispatch)
                                            HomePage.InstalledPlugins -> InstalledPluginsScreen(displayed, images, dispatch)
                                            HomePage.PluginUpdates -> PluginUpdatesScreen(displayed, pageDispatch, enabled = LocalEviloPageActive.current)
                                            is HomePage.GlobalSearch -> crow.evilo.feature.search.GlobalSearchScreen(
                                                displayedPage.kind, pageDispatch, enabled = LocalEviloPageActive.current)
                                            HomePage.Downloads -> crow.evilo.feature.downloads.DownloadsScreen(
                                                pageDispatch, enabled = LocalEviloPageActive.current)
                                            HomePage.Statistics -> crow.evilo.feature.library.ReadingStatsScreen(
                                                library = koinInject<MediaLibraryStore>(), enabled = LocalEviloPageActive.current)
                                            is HomePage.OfflineBrowser -> CompositionLocalProvider(crow.evilo.ui.LocalEviloBrowserBackOwner provides browserBackOwner) {
                                                HomeOfflineBrowserRoute(displayedPage, routeKey, onClose = { dispatch(PluginHomeIntent.Back) })
                                            }
                                            is HomePage.Settings -> SettingsScreen(displayed, displayedPage.section, host, pageDispatch)
                                            HomePage.Safety -> AppSafetyScreen()
                                            HomePage.About -> AppAboutScreen(host, pageDispatch)
                                            HomePage.SettingsSearch -> SettingsSearchScreen(displayed, host, pageDispatch)
                                            HomePage.Libraries -> AboutLibrariesScreen(displayed, pageDispatch)
                                            is HomePage.PluginBrowser -> CompositionLocalProvider(crow.evilo.ui.LocalEviloBrowserBackOwner provides browserBackOwner) {
                                                HomeBrowserRoute(displayed, displayedPage, routeKey, closeBrowser, dispatch)
                                            }
                                        }
                                    }
                                }
                            }
                            EviloNavigationScrim(visible = capsuleOverlay != null, backdrop = backdrop,
                                modifier = Modifier.fillMaxSize())
                            if (capsuleOverlay != null) {
                                // A click anywhere outside the panel closes it; the capsule stays clickable.
                                Box(Modifier.fillMaxSize().pointerInput(capsuleOverlay) {
                                    detectTapGestures { dispatch(PluginHomeIntent.DismissExpectedOverlay(capsuleOverlay)) }
                                })
                            }
                            HomeNavigationCapsule(state, capsuleVisibility, dispatch,
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                                    .padding(horizontal = HomeCapsuleMargin, vertical = HomeCapsuleMargin),
                                enabled = page == null && shellInput && (state.overlay == null || capsuleMenu), backdrop = backdrop,
                                onFocus = { focused ->
                                    capsuleFocused = focused
                                    if (focused) capsuleScroll.reveal()
                                }, onBounds = { capsuleBounds = it }, menuTransition = capsuleTransition)
                            HomeCapsuleMenu(state, capsuleOverlay, capsuleBounds, contentBounds, backdrop, dispatch,
                                Modifier.align(Alignment.BottomEnd), menuTransition = capsuleTransition)
                            Box(Modifier.fillMaxSize().padding(padding)) {
                                EviloToastHost(toasts, expanded, bottomClearance = if (drawingCapsule) HomeCapsuleClearance else 0.dp)
                            }
                        }
                    }
                }
            }
        }
    }
    when (val overlay = state.overlay) {
        HomeOverlay.ContentKinds, HomeOverlay.More -> Unit // The capsule anchors these menus.
        HomeOverlay.BrowseSources -> BrowseSourcesDialog(state, dispatch)
        is HomeOverlay.RemoveSource -> SourceRemovalDialog(sourceName(state, overlay.id),
            state.catalog.installed.count { it.sourceId == overlay.id }, !state.canMutate,
            onDismiss = { dispatch(PluginHomeIntent.DismissOverlay) }, onConfirm = { dispatch(PluginHomeIntent.ConfirmSourceRemoval(overlay.id)) })
        is HomeOverlay.ReleaseReview -> state.entries[overlay.key]?.let { entry ->
            val choice = entry.releases.firstOrNull { it.release == overlay.release }
            PluginReleaseReviewDialog(entry, overlay.release, !state.canMutate,
                blocked = if (choice == null) stringResource(Res.string.plugin_release_changed) else pluginBlockLabel(choice.block) ?: choice.blocked,
                openAfterInstall = overlay.openAfterInstall,
                sharedPluginData = choice?.sharedPluginData == true, targetKind = overlay.targetKind,
                onDismiss = { dispatch(PluginHomeIntent.DismissOverlay) },
                onApprove = { publisherApproved -> dispatch(PluginHomeIntent.ApproveInstall(overlay, publisherApproved)) })
        }
        is HomeOverlay.Uninstall -> state.entries[overlay.key]?.let { entry ->
            PluginUninstallDialog(entry.plugin.name, sourceName(state, entry.sourceId),
                (state.catalog.installed.count { it.plugin.id == entry.plugin.id } - 1).coerceAtLeast(0), !state.canMutate,
                onDismiss = { dispatch(PluginHomeIntent.DismissOverlay) }, onConfirm = { dispatch(PluginHomeIntent.ConfirmUninstall(entry.key)) })
        }
        null -> Unit
    }
}

internal fun isHomeBrowserPage(page: HomePage?): Boolean = page is HomePage.PluginBrowser || page is HomePage.OfflineBrowser

private fun PluginHomeState.activeBrowser(page: HomePage.PluginBrowser) = connection.active?.takeIf { active ->
    val saved = page.saved
    active.installationKey == page.key && active.kind == page.targetKind &&
        (saved == null || (libraryIssue == null && active.session.verifiedPublisherId == saved.work.key.publisherId))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun homeBodyWindowInsets(page: HomePage?): WindowInsets = when (page) {
    is HomePage.PluginBrowser, is HomePage.OfflineBrowser -> WindowInsets(0, 0, 0, 0)
    is HomePage.PluginDetail -> NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal)
    else -> NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
}

@Composable
private fun HomeBrowserRoute(
    state: PluginHomeState,
    page: HomePage.PluginBrowser,
    routeKey: String,
    onClose: () -> Unit,
    dispatch: (PluginHomeIntent) -> Unit,
) {
    val session = state.activeBrowser(page)?.session
    // Invalidation clears the installation key but still reports the live browser's failure.
    val connection = state.connection.takeIf { it.installationKey == null || it.installationKey == page.key }
    val installation = state.catalog.installed.firstOrNull { it.key == page.key }
    val entry = state.entries[page.key]
    val saved = page.saved
    val active = LocalEviloPageActive.current
    MediaBrowserRoute(
        session, page.targetKind,
        onClose = onClose,
        onReopen = {
            if (active) dispatch(if (saved == null) PluginHomeIntent.OpenPlugin(page.key, rememberSource = false, targetKind = page.targetKind)
                else PluginHomeIntent.OpenSavedWork(saved))
        },
        onPluginDetails = if (saved != null) null else ({
            if (active) dispatch(PluginHomeIntent.ManagePlugin(page.key))
        }),
        pluginName = installation?.plugin?.name ?: entry?.plugin?.name.orEmpty(),
        pluginVersion = installation?.release?.version ?: entry?.installation?.release?.version.orEmpty(),
        connecting = state.libraryIssue == null && connection?.busy == true,
        loadingPlugin = connection?.takeIf { it.busy },
        connectionError = connection?.error,
        loadTimings = connection?.loadTimings.orEmpty(),
        installationKey = page.key,
        chromeKey = routeKey,
        saved = saved,
        initialItem = page.initialItem,
        libraryIssue = state.libraryIssue,
        onLibraryRecovery = { issue ->
            if (active && saved != null) dispatch(saved.work.recoveryIntent(issue))
        },
    )
}

@Composable
private fun HomeOfflineBrowserRoute(
    page: HomePage.OfflineBrowser,
    routeKey: String,
    onClose: () -> Unit,
) {
    val store = koinInject<crow.evilo.feature.downloads.OfflineDownloadStore>()
    val loaded by androidx.compose.runtime.produceState<Pair<crow.evilo.feature.downloads.OfflineDownloadedWork, List<crow.evilo.feature.downloads.OfflineDownloadedChapter>>?>(
        initialValue = null,
        key1 = page.workKey,
        key2 = store,
    ) {
        val work = store.work(page.workKey)
        value = if (work != null) work to store.chapterList(page.workKey) else null
    }
    val offline = loaded
    val session = remember(offline, page.workKey, store) {
        offline?.let { (work, chapters) ->
            crow.evilo.feature.downloads.OfflineMediaSourceSession(page.workKey, store, work, chapters)
        }
    }
    MediaBrowserRoute(
        session = session,
        kind = page.workKey.mediaId.kind,
        onClose = onClose,
        onReopen = onClose,
        pluginName = offline?.first?.pluginName.orEmpty(),
        pluginVersion = "offline",
        connecting = offline == null,
        installationKey = "${page.workKey.sourceId}:${page.workKey.mediaId.pluginId}",
        chromeKey = routeKey,
        initialItem = offline?.first?.item,
        initialChapterId = page.initialChapterId,
        unmanagedSession = true,
    )
}

@Composable
private fun MyLibraryRoute(section: MyLibrarySection, kind: MediaKind, enabled: Boolean, dispatch: (PluginHomeIntent) -> Unit) {
    val updates = if (section == MyLibrarySection.UPDATES) koinInject<MediaLibraryUpdates>() else null
    val refresh = if (updates != null) {
        val check by updates.state.collectAsState()
        when {
            check.kind == kind -> libraryUpdatesPresentation(check, dispatch)
            check.running -> MyUpdatesPresentation(otherCheckRunning = true,
                otherCheckKind = check.kind?.let { mediaKindLabel(it) })
            else -> MyUpdatesPresentation()
        }
    } else MyUpdatesPresentation()
    MyLibraryScreen(section, kind, library = koinInject<MediaLibraryStore>(), enabled = enabled,
        onOpen = { work, target -> dispatch(PluginHomeIntent.OpenSavedWork(MediaLibraryLaunch(work, target))) },
        refresh = refresh, onRefresh = updates?.let { { it.refresh(kind) } })
}

@Composable
private fun libraryUpdatesPresentation(check: LibraryUpdateCheck, dispatch: (PluginHomeIntent) -> Unit): MyUpdatesPresentation =
    MyUpdatesPresentation(
        running = check.running,
        total = check.total,
        completed = check.completed,
        newChapterCount = check.newChapters.takeIf { check.checked && !check.storageFailure },
        failureCount = check.failureCount.takeIf { check.checked },
        storageError = if (check.storageFailure) stringResource(Res.string.library_storage_failed) else null,
        failures = check.failures.map { failure ->
            val recoveryLabel = libraryRecoveryLabel(failure.issue)
            val recovery = recoveryLabel?.let {
                if (failure.issue.reason == LibraryFailure.NEEDS_ACCESS) {
                    PluginHomeIntent.OpenSavedWork(MediaLibraryLaunch(failure.work, MediaLibraryOpenTarget.Details))
                } else failure.work.recoveryIntent(failure.issue)
            }
            MyUpdateFailure(failure.work.title, libraryIssueLabel(failure.issue), recoveryLabel,
                onAction = recovery?.let { { dispatch(it) } })
        },
    )

private fun MediaLibraryWorkSnapshot.recoveryIntent(issue: LibraryIssue) =
    PluginHomeIntent.RecoverSavedWork(key.sourceId, key.installationKey, issue)

@Composable
internal fun libraryIssueLabel(issue: LibraryIssue): String = when (issue.block?.code) {
    PluginBlockCode.PUBLISHER_CHANGED -> stringResource(Res.string.library_publisher_changed)
    PluginBlockCode.KIND_UNSUPPORTED -> stringResource(Res.string.library_kind_unsupported)
    else -> pluginBlockLabel(issue.block) ?: stringResource(when (issue.reason) {
        LibraryFailure.NO_INSTALLATION -> Res.string.library_no_installation
        LibraryFailure.NO_PUBLIC_REFERENCE -> Res.string.library_no_public_reference
        LibraryFailure.NEEDS_ACCESS -> Res.string.library_needs_access
        LibraryFailure.INCOMPLETE_CHAPTERS -> Res.string.library_incomplete_chapters
        LibraryFailure.SOURCE_CHANGED -> Res.string.library_source_changed
        LibraryFailure.REQUEST_FAILED -> Res.string.library_request_failed
        LibraryFailure.STORAGE_FAILED -> Res.string.library_storage_failed
        null -> Res.string.library_unavailable
    })
}

@Composable
internal fun libraryRecoveryLabel(issue: LibraryIssue): String? = when (issue.block?.code) {
    PluginBlockCode.NSFW_HIDDEN -> stringResource(Res.string.library_recovery_browse_settings)
    null -> when (issue.reason) {
        LibraryFailure.NEEDS_ACCESS -> stringResource(Res.string.my_open_details)
        LibraryFailure.NO_INSTALLATION, LibraryFailure.SOURCE_CHANGED, LibraryFailure.REQUEST_FAILED ->
            stringResource(Res.string.library_recovery_original_source)
        LibraryFailure.NO_PUBLIC_REFERENCE, LibraryFailure.INCOMPLETE_CHAPTERS, LibraryFailure.STORAGE_FAILED, null -> null
    }
    else -> stringResource(Res.string.library_recovery_original_source)
}

/** Route identity excludes queries, connection status and other presentation updates. */
internal fun homeTransitionKey(state: PluginHomeState): String = when (val page = state.page) {
    null -> "home-root"
    HomePage.Sources -> "sources"
    HomePage.AddSource -> "add-source"
    is HomePage.SourceCatalog -> "source-catalog:${page.id}"
    is HomePage.SourceSettings -> "source-settings:${page.id}"
    is HomePage.PluginDetail -> "plugin-detail:${page.key}"
    is HomePage.ChooseSource -> "choose-source:${page.pluginId}"
    is HomePage.PluginBrowser -> {
        val work = page.saved?.work?.key
        "plugin-browser:${page.key}:${page.targetKind}" +
            (work?.let { ":${it.publisherId}:${it.mediaId.value}" } ?: "") +
            (page.initialItem?.let { ":item:${it.id.value}" } ?: "")
    }
    HomePage.InstalledPlugins -> "installed-plugins"
    HomePage.PluginUpdates -> "plugin-updates"
    is HomePage.GlobalSearch -> "global-search:${page.kind.name}"
    HomePage.Downloads -> "downloads"
    is HomePage.OfflineBrowser -> "offline-browser:${page.workKey.sourceId}:${page.workKey.mediaId.pluginId}:${page.workKey.mediaId.value}"
    HomePage.Statistics -> "statistics"
    // Opening an indexed row in the originating category must not reuse its
    // saved scroll position or erase that category's original return entry.
    is HomePage.Settings -> "settings:${page.section}:${state.pages.count { it == page }}"
    HomePage.SettingsSearch -> "settings-search"
    HomePage.Libraries -> "libraries"
    HomePage.Safety -> "safety"
    HomePage.About -> "about"
}

/** The outer root stays mounted; each of its content lists saves under a kind-specific key. */
internal fun homeRootKey(state: PluginHomeState): String = "root:${state.displayedKind.name}:${state.rootDestination.name}"

internal fun homeRootDirection(from: PluginHomeState, to: PluginHomeState): Int {
    if (from.displayedKind != to.displayedKind) return 0
    val slots = to.displayedKind.homeNavigation.destinations
    val fromIndex = slots.indexOf(from.rootDestination)
    val toIndex = slots.indexOf(to.rootDestination)
    return if (fromIndex >= 0 && toIndex >= 0) toIndex.compareTo(fromIndex) else 0
}

private fun homePageKey(state: PluginHomeState): String = if (state.page == null) homeRootKey(state) else homeTransitionKey(state)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeShellAppBar(state: PluginHomeState, barHost: MediaBrowserBarHost, dispatch: (PluginHomeIntent) -> Unit, enabled: Boolean) {
    val browser = if (state.page is HomePage.PluginBrowser || state.page is HomePage.OfflineBrowser) barHost.entry(homeTransitionKey(state)) else null
    val browserSpec = browser?.spec
    // Immersive details, fullscreen cover preview and reading paint their own status area.
    if (browser != null && browserSpec == null) return
    val page = state.page
    val hasBack = browserSpec != null || page != null
    val title = browserSpec?.title ?: pageTitle(state)
    val subtitle = when {
        browserSpec != null -> browserSpec.subtitle
        page is HomePage.Settings -> page.section.let { crow.evilo.feature.settings.settingsSectionPath(it) }
        page == HomePage.InstalledPlugins -> stringResource(Res.string.browse_installed_all_types)
        page == HomePage.Sources -> stringResource(Res.string.source_subtitle)
        page is HomePage.SourceCatalog -> stringResource(Res.string.source_catalog_subtitle)
        else -> null
    }
    val backEnabled = enabled && (browserSpec?.backEnabled ?: hasBack)
    val onBack: () -> Unit = browserSpec?.onBack ?: { dispatch(PluginHomeIntent.Back) }
    Surface(color = crow.evilo.ui.eviloAppBarColor(MaterialTheme.colorScheme), shadowElevation = EviloElevation.AppBar) {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
            // Keep one persistent TopAppBar across home routes and ordinary browser screens so
            // returning from a plugin catalog to Browse animates title, subtitle, and Back icon.
            TopAppBar(
                modifier = if (browserSpec != null) Modifier.onPreviewKeyEvent(browserSpec.onKeyEvent) else Modifier,
                title = {
                    EviloAppBarTitle(
                        title = title,
                        subtitle = subtitle,
                        titleLabel = "home-title",
                        titleWave = false,
                    )
                },
                navigationIcon = {
                    EviloAppBarAction(hasBack, Alignment.Start) {
                        IconButton(
                            onClick = onBack,
                            enabled = backEnabled,
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Back, stringResource(Res.string.source_back))
                        }
                    }
                },
                actions = {
                    EviloAppBarAction(browserSpec == null && state.connection.busy) {
                        IconButton(onClick = { dispatch(PluginHomeIntent.ClosePlugin) },
                            modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                            Icon(EviloIcons.Close, stringResource(Res.string.home_cancel))
                        }
                    }
                    val group = when {
                        page == null && state.rootDestination == HomeDestination.BROWSE -> HomeBarGroup.BROWSE
                        page == HomePage.Sources -> HomeBarGroup.SOURCES
                        page is HomePage.SourceCatalog -> HomeBarGroup.SOURCE_SETTINGS
                        page is HomePage.Settings -> HomeBarGroup.SETTINGS
                        else -> HomeBarGroup.EMPTY
                    }
                    // The hosted slot is stable and reads the browser's live structural state.
                    EviloAppBarActions(group to browserSpec?.actions) { (displayed, hosted) ->
                        if (hosted != null) hosted(this) else HomeAppBarActions(displayed, state, dispatch)
                    }
                },
                expandedHeight = crow.evilo.ui.eviloOrdinaryAppBarHeight(),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        }
    }
}

private enum class HomeBarGroup { BROWSE, SOURCES, SOURCE_SETTINGS, SETTINGS, EMPTY }

@Composable
private fun HomeAppBarActions(group: HomeBarGroup, state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    when (group) {
        HomeBarGroup.EMPTY -> Unit
        HomeBarGroup.BROWSE -> IconButton(
            onClick = { dispatch(PluginHomeIntent.ShowGlobalSearch(state.displayedKind)) },
            enabled = state.overlay == null,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Search, stringResource(Res.string.global_search_title))
        }
        HomeBarGroup.SOURCES -> {
            IconButton(
                onClick = { dispatch(PluginHomeIntent.ShowAddSource) },
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Add, stringResource(Res.string.source_add_title))
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(
                    onClick = { menu = true },
                    modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                ) { Icon(EviloIcons.More, stringResource(Res.string.source_check_all)) }
                EviloMenuPopup(menu, listOf(EviloMenuEntry(stringResource(Res.string.source_check_all),
                    enabled = !state.catalog.refreshing && state.catalog.subscriptions.any { it.enabled },
                    onClick = { dispatch(PluginHomeIntent.Refresh) })), alignEnd = true, onDismiss = { menu = false })
            }
        }
        HomeBarGroup.SOURCE_SETTINGS -> IconButton(
            onClick = { (state.page as? HomePage.SourceCatalog)?.let { dispatch(PluginHomeIntent.ShowSourceSettings(it.id)) } },
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Settings, stringResource(Res.string.source_settings))
        }
        HomeBarGroup.SETTINGS -> IconButton(
            onClick = { dispatch(PluginHomeIntent.ShowSettingsSearch) },
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Search, stringResource(Res.string.settings_plan_search_title))
        }
    }
}

@Composable
private fun pageTitle(state: PluginHomeState): String = when (val page = state.page) {
    null -> homeDestinationLabel(state.rootDestination)
    HomePage.Sources -> stringResource(Res.string.source_title)
    HomePage.AddSource -> stringResource(Res.string.source_add_title)
    is HomePage.SourceCatalog -> sourceName(state, page.id)
    is HomePage.SourceSettings -> stringResource(Res.string.source_settings)
    is HomePage.PluginDetail -> stringResource(Res.string.plugin_details)
    is HomePage.ChooseSource -> stringResource(Res.string.plugin_choose_source)
    HomePage.InstalledPlugins -> stringResource(Res.string.more_installed)
    HomePage.PluginUpdates -> stringResource(Res.string.plugin_updates_title)
    is HomePage.GlobalSearch -> stringResource(Res.string.global_search_title)
    HomePage.Downloads -> stringResource(Res.string.downloads_title)
    is HomePage.OfflineBrowser -> stringResource(Res.string.downloads_open_offline)
    HomePage.Statistics -> stringResource(Res.string.stats_title)
    is HomePage.Settings -> settingsSectionTitle(page.section)
    HomePage.Safety -> stringResource(Res.string.more_safety)
    HomePage.About -> stringResource(Res.string.settings_experience_about)
    HomePage.SettingsSearch -> stringResource(Res.string.settings_plan_search_title)
    HomePage.Libraries -> stringResource(Res.string.settings_experience_open_source)
    is HomePage.PluginBrowser -> page.saved?.work?.title?.takeIf { it.isNotBlank() }
        ?: state.entries[page.key]?.plugin?.name ?: stringResource(Res.string.home_browse)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PluginBrowseScreen(state: PluginHomeState, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit, enabled: Boolean = true,
    displayedKind: crow.evilo.model.MediaKind = state.displayedKind) {
    val filters = state.browseFilters[displayedKind]
    val query = filters?.query.orEmpty()
    val sourceId = filters?.sourceId
    val history = crow.evilo.ui.LocalEviloSearchHistory.current
    val historyEntries = history?.entries?.collectAsState()?.value
        ?.get(crow.evilo.search.SearchHistoryScope.Browse).orEmpty()
    val grid = rememberLazyGridState()
    val showHistory = crow.evilo.ui.rememberHistoryVisibility(grid, query) {
        grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val compactSourceFilter = maxWidth - padding * 2 < 320.dp || LocalDensity.current.fontScale > 1.25f
        crow.evilo.ui.EviloSearchResults(Modifier.fillMaxSize(), header = {
            // The transfer host draws above both regions; its Box must have a single layout child.
            crow.evilo.ui.EviloSearchTransferHost(Modifier.fillMaxWidth().padding(horizontal = padding).padding(top = padding), enabled) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        EviloSearchField(query, { dispatch(PluginHomeIntent.Search(it)) },
                            stringResource(Res.string.browse_search_plugins), Modifier.weight(1f), enabled = enabled,
                            historyScope = crow.evilo.search.SearchHistoryScope.Browse,
                            showHistory = false, clearFocusOnClose = true)
                        val filterDescription = sourceId?.let { sourceName(state, it) }
                            ?: stringResource(Res.string.browse_all_sources)
                        val openSources = { dispatch(PluginHomeIntent.ShowBrowseSources) }
                        val sourceState = Modifier.semantics { stateDescription = filterDescription }
                        if (compactSourceFilter) {
                            EviloIconButton(EviloIcons.Tune, stringResource(Res.string.browse_filter_source), openSources,
                                modifier = sourceState, selected = sourceId != null, enabled = enabled)
                        } else {
                            EviloButton(filterDescription, openSources, sourceState.widthIn(max = 148.dp),
                                icon = EviloIcons.Tune, enabled = enabled,
                                tone = if (sourceId != null) EviloButtonTone.ACCENT else EviloButtonTone.OUTLINED)
                        }
                    }
                    AnimatedVisibility(
                        visible = showHistory && historyEntries.isNotEmpty(),
                        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                    ) {
                        if (history != null) crow.evilo.ui.EviloSearchHistoryChips(
                            history = if (enabled && crow.evilo.ui.LocalEviloPageActive.current) historyEntries else emptyList(),
                            onPick = { term ->
                                dispatch(PluginHomeIntent.Search(term))
                                history.record(crow.evilo.search.SearchHistoryScope.Browse, term)
                            },
                            onRemove = { history.remove(crow.evilo.search.SearchHistoryScope.Browse, it) },
                            onClear = { history.clear(crow.evilo.search.SearchHistoryScope.Browse) },
                            enabled = enabled && showHistory,
                        )
                    }
                }
            }
        }) {
            LazyVerticalGrid(GridCells.Adaptive(EviloLayout.PluginCardMinWidth),
                Modifier.fillMaxWidth().weight(1f).observeHomeCapsuleScroll(enabled) { !grid.canScrollBackward },
                state = grid, userScrollEnabled = enabled,
                contentPadding = PaddingValues(start = padding, end = padding, top = EviloSpacing.Medium, bottom = padding + HomeCapsuleClearance),
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                if (state.browse.emptyReason != BrowseEmptyReason.NSFW_HIDDEN && state.browse.hiddenNsfw > 0) {
                    item(key = "hidden-notice", span = { GridItemSpan(maxLineSpan) }) {
                        AnimatedHiddenPluginsNotice(
                            count = state.browse.hiddenNsfw,
                            enabled = enabled,
                            onAdjust = { dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)) },
                        )
                    }
                }
                if (state.browse.count > 0) item(key = "installed-heading", span = { GridItemSpan(maxLineSpan) }) {
                    FlowRow(Modifier.fillMaxWidth().padding(top = EviloSpacing.Small),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        EviloSoftHeading(EviloIcons.Episodes, stringResource(Res.string.browse_installed_heading),
                            modifier = Modifier.padding(end = EviloSpacing.Small), count = state.browse.count.toString())
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            Icon(EviloIcons.kind(displayedKind), null, Modifier.size(EviloLayout.InlineIconSize),
                                tint = MaterialTheme.colorScheme.primary)
                            EviloAnimatedText(stringResource(Res.string.browse_installed_scope, mediaKindLabel(displayedKind)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                state.browse.groups.forEach { group ->
                    items(group.items, key = { it.key }) { row ->
                        val onUse = {
                            if (row.needsSourceChoice) dispatch(PluginHomeIntent.ChoosePluginSource(row.pluginId))
                            else dispatch(PluginHomeIntent.OpenPlugin(checkNotNull(row.installationKey),
                                rememberSource = sourceId == null, targetKind = displayedKind))
                        }
                        PluginRow(row.entry, images, enabled = enabled && !state.changing && !state.selectingKind, nsfw = row.nsfw,
                            modifier = Modifier.animateItem(fadeInSpec = EviloMotion.listItemFadeInSpec(),
                                placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                            sourceCaption = row.sourceId?.takeIf { row.installedKeys.size > 1 }?.let { sourceName(state, it) },
                            status = if (row.needsSourceChoice) stringResource(Res.string.plugin_choose_source) else null,
                            onOpen = onUse, onSettings = {
                                dispatch(PluginHomeIntent.ManagePlugin(row.entry.key, rememberSourceOnOpen = !row.needsSourceChoice && sourceId == null))
                            })
                    }
                }
                if (state.browse.count == 0) item(span = { GridItemSpan(maxLineSpan) }) { BrowseEmptyState(state, dispatch, enabled, displayedKind) }
            }
        }
    }
}

@Composable
internal fun BrowseSelectedSourceChip(
    sourceName: String?,
    enabled: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var displayedName by remember { mutableStateOf(sourceName) }
    if (sourceName != null) displayedName = sourceName
    AnimatedVisibility(
        visible = sourceName != null,
        modifier = modifier,
        enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
        exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
    ) {
        val label = displayedName ?: return@AnimatedVisibility
        val clearDescription = stringResource(Res.string.browse_all_sources)
        InputChip(
            selected = true,
            onClick = onClear,
            enabled = enabled,
            label = {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingIcon = {
                Icon(
                    EviloIcons.Close,
                    contentDescription = clearDescription,
                    modifier = Modifier.size(16.dp),
                )
            },
        )
    }
}

@Composable
private fun BrowseEmptyState(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit, enabled: Boolean,
    displayedKind: crow.evilo.model.MediaKind) {
    val ready = state.catalog.subscriptions.isNotEmpty()
    val title = when (state.browse.emptyReason) {
        BrowseEmptyReason.NO_INSTALLATIONS -> if (ready) Res.string.browse_sources_ready else Res.string.browse_empty_installed
        BrowseEmptyReason.SOURCES_DISABLED -> Res.string.browse_disabled_title
        BrowseEmptyReason.UNSUPPORTED_KIND -> Res.string.browse_kind_empty
        BrowseEmptyReason.NSFW_HIDDEN -> Res.string.home_hidden_title
        BrowseEmptyReason.SOURCE_FILTER -> Res.string.browse_source_empty
        else -> Res.string.home_no_matches
    }
    val description = when (state.browse.emptyReason) {
        BrowseEmptyReason.NO_INSTALLATIONS -> if (ready) Res.string.browse_sources_ready_hint else Res.string.browse_empty_install_hint
        BrowseEmptyReason.SOURCES_DISABLED -> Res.string.browse_disabled_description
        BrowseEmptyReason.UNSUPPORTED_KIND -> Res.string.browse_kind_description
        BrowseEmptyReason.NSFW_HIDDEN -> Res.string.more_nsfw_description
        BrowseEmptyReason.SOURCE_FILTER -> Res.string.browse_source_description
        else -> Res.string.home_no_matches_description
    }
    EviloEmptyState(EviloIcons.kind(displayedKind), stringResource(title), stringResource(description), Modifier.fillMaxWidth()) {
        when (state.browse.emptyReason) {
            BrowseEmptyReason.NO_MATCHES, BrowseEmptyReason.SOURCE_FILTER -> OutlinedButton(
                onClick = {
                    dispatch(PluginHomeIntent.Search(""))
                    dispatch(PluginHomeIntent.SelectBrowseSource(null))
                },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                Text(stringResource(Res.string.home_clear_filters), Modifier.padding(start = 6.dp))
            }
            BrowseEmptyReason.NSFW_HIDDEN -> Button(
                onClick = { dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Shield, null, Modifier.size(EviloLayout.InlineIconSize))
                Text(stringResource(Res.string.home_hidden_nsfw_action), Modifier.padding(start = EviloSpacing.Small))
            }
            BrowseEmptyReason.UNSUPPORTED_KIND -> Button(
                onClick = { dispatch(PluginHomeIntent.ShowContentKinds) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) { Text(stringResource(Res.string.home_select_kind)) }
            else -> Button(
                onClick = { dispatch(PluginHomeIntent.ShowSources) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Link, null, Modifier.size(EviloLayout.InlineIconSize))
                Text(stringResource(Res.string.home_manage_sources), Modifier.padding(start = EviloSpacing.Small))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InstalledPluginsScreen(state: PluginHomeState, images: EviloImages, dispatch: (PluginHomeIntent) -> Unit) {
    val projection = remember(state.entries, state.catalog, state.installedQuery) { projectInstalledManagement(state) }
    val totalMatched = remember(projection) { projection.groups.sumOf { it.entries.size } }
    val active = LocalEviloPageActive.current
    val hasEnabledInstallations = state.catalog.subscriptions.any { source ->
        source.enabled && state.catalog.installed.any { it.sourceId == source.id }
    }
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.catalog.refreshing,
        onRefresh = {
            if (active && !state.catalog.refreshing && hasEnabledInstallations) {
                dispatch(PluginHomeIntent.RefreshInstalled)
            }
        },
        enabled = active && !state.catalog.refreshing && hasEnabledInstallations,
        state = pullState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            if (state.catalog.refreshing || pullState.distanceFraction > 0f) {
                PullToRefreshDefaults.LoadingIndicator(pullState, state.catalog.refreshing, Modifier.align(Alignment.TopCenter))
            }
        },
    ) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val padding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val grid = rememberLazyGridState()
        val showHistory = crow.evilo.ui.rememberHistoryVisibility(grid, state.installedQuery) {
            grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
        }
        crow.evilo.ui.EviloSearchResults(Modifier.fillMaxSize(), header = {
            EviloSearchField(state.installedQuery, { dispatch(PluginHomeIntent.SearchInstalled(it)) },
                stringResource(Res.string.browse_search_installed), Modifier.fillMaxWidth().padding(horizontal = padding).padding(top = padding),
                historyScope = crow.evilo.search.SearchHistoryScope.InstalledPlugins, historyVisible = showHistory)
        }) {
            LazyVerticalGrid(GridCells.Adaptive(EviloLayout.PluginCardMinWidth), Modifier.weight(1f).fillMaxWidth(),
                state = grid, contentPadding = PaddingValues(padding), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                if (state.installedQuery.isNotBlank() && totalMatched > 0) item(key = "installed-filter-count", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(Res.string.home_result_count, totalMatched),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { dispatch(PluginHomeIntent.SearchInstalled("")) },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                            Text(stringResource(Res.string.home_clear_search), Modifier.padding(start = 6.dp))
                        }
                    }
                }
                val availableUpdates = state.entries.values.count { entry ->
                    val installed = entry.installation
                    val recommended = entry.recommended
                    installed != null && recommended != null && recommended.versionCode > installed.release.versionCode
                }
                if (availableUpdates > 0) item(key = "installed-updates-banner", span = { GridItemSpan(maxLineSpan) }) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { dispatch(PluginHomeIntent.ShowPluginUpdates) },
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Refresh, null)
                        Text(stringResource(Res.string.plugin_updates_entry_count, availableUpdates),
                            Modifier.padding(start = EviloSpacing.Small))
                    }
                }
                if (projection.hiddenNsfw > 0 && projection.groups.isNotEmpty()) item(key = "installed-hidden-notice", span = { GridItemSpan(maxLineSpan) }) {
                    HiddenPluginsNotice(
                        count = projection.hiddenNsfw,
                        enabled = LocalEviloPageActive.current,
                        onAdjust = { dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)) },
                        modifier = Modifier.animateItem(fadeInSpec = EviloMotion.listItemFadeInSpec(),
                            placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                    )
                }
                projection.groups.forEach { group ->
                    item(key = "installed:${group.sourceId}", span = { GridItemSpan(maxLineSpan) }) {
                        EviloSectionHeader(
                            title = sourceName(state, group.sourceId),
                            subtitle = stringResource(Res.string.source_installed_count, group.entries.size),
                            modifier = Modifier.animateItem(fadeInSpec = EviloMotion.listItemFadeInSpec(),
                                placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                        )
                    }
                    items(group.entries, key = { it.key }) { entry -> PluginRow(entry, images, !state.changing, compact = false,
                        nsfw = entry.plugin.nsfw || state.catalog.isPluginNsfw(entry.plugin.id),
                        modifier = Modifier.animateItem(fadeInSpec = EviloMotion.listItemFadeInSpec(),
                            placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec()),
                        onOpen = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) }, onSettings = { dispatch(PluginHomeIntent.ManagePlugin(entry.key)) }) }
                }
                if (projection.groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    val onlyHidden = state.catalog.installed.isNotEmpty() && projection.hiddenNsfw == state.catalog.installed.size
                    val noSearchMatches = !onlyHidden && state.installedQuery.isNotBlank() && state.catalog.installed.isNotEmpty()
                    EviloEmptyState(
                        if (noSearchMatches) EviloIcons.Search else EviloIcons.Book,
                        stringResource(when {
                            onlyHidden -> Res.string.home_hidden_title
                            noSearchMatches -> Res.string.home_no_matches
                            else -> Res.string.more_no_installed
                        }),
                        stringResource(if (onlyHidden) Res.string.more_nsfw_description else if (state.catalog.installed.isEmpty()) Res.string.more_install_hint else Res.string.home_no_matches_description),
                        Modifier.fillMaxWidth()) {
                        if (onlyHidden) Button(
                            onClick = { dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)) },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Shield, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.home_hidden_nsfw_action), Modifier.padding(start = EviloSpacing.Small))
                        }
                        else if (state.installedQuery.isNotBlank()) OutlinedButton(
                            onClick = { dispatch(PluginHomeIntent.SearchInstalled("")) },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Close, null, Modifier.size(18.dp))
                            Text(stringResource(Res.string.home_clear_search), Modifier.padding(start = 6.dp))
                        }
                        else Button(
                            onClick = { dispatch(PluginHomeIntent.ShowSources) },
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Link, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.home_manage_sources), Modifier.padding(start = EviloSpacing.Small))
                        }
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginRow(entry: PluginEntry, images: EviloImages, enabled: Boolean, onOpen: () -> Unit, onSettings: () -> Unit,
    compact: Boolean = true, nsfw: Boolean = entry.plugin.nsfw, status: String? = null, modifier: Modifier = Modifier,
    sourceCaption: String? = null) {
    val plugin = entry.plugin
    val colors = MaterialTheme.colorScheme
    val nameLines = if (LocalDensity.current.fontScale > 1.2f) 2 else 1
    val languages = entry.installation?.release?.languages ?: plugin.languages
    val update = entry.installation?.let { installed -> entry.recommended?.versionCode?.let { it > installed.release.versionCode } } == true
    val interactive = enabled && LocalEviloPageActive.current
    val versionUnderName = !compact && status == null && sourceCaption == null
    val showRegion = showOverseasBadge(plugin.overseas, androidx.compose.ui.text.intl.Locale.current.language)
    val badges: @Composable () -> Unit = {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), itemVerticalAlignment = Alignment.CenterVertically) {
            if (!compact) {
                val installed = entry.installation
                if (installed == null) PluginBadge(stringResource(Res.string.plugin_not_installed))
                else {
                    if (!versionUnderName) PluginBadge(stringResource(Res.string.source_plugin_version, installed.release.version))
                    PluginBadge(stringResource(Res.string.home_filter_installed), success = true)
                }
            }
            if (showRegion) PluginBadge(stringResource(Res.string.plugin_overseas))
            if (nsfw) PluginBadge(stringResource(Res.string.plugin_nsfw), warning = true)
            if (update) PluginBadge(stringResource(Res.string.plugin_update_available))
            if (!nsfw && !update && languages.size == 1) PluginBadge(languages.single())
        }
    }
    EviloGlassSurface(modifier, onClick = onOpen, enabled = interactive, softContent = true,
        containerColor = if (compact) Color.Unspecified else colors.surface.copy(alpha = .92f)) {
        Column(Modifier.fillMaxWidth().padding(if (compact) EviloSpacing.Medium else EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(if (compact) EviloSpacing.Small else EviloSpacing.Medium)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                verticalAlignment = Alignment.CenterVertically) {
                PluginAvatar(plugin.name, plugin.iconUrl, entry.allowHttp, images)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(crow.evilo.ui.displayText(plugin.name), style = MaterialTheme.typography.titleMedium, maxLines = nameLines, overflow = TextOverflow.Ellipsis)
                        if (compact) entry.installation?.let { PluginBadge(stringResource(Res.string.source_plugin_version, it.release.version)) }
                    }
                    if (status != null || sourceCaption != null) {
                        Text(status ?: crow.evilo.ui.displayText(sourceCaption.orEmpty()), style = MaterialTheme.typography.bodySmall,
                            color = if (status != null) colors.primary else colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else if (versionUnderName) {
                        val version = entry.installation?.release?.version ?: plugin.version
                        Text(stringResource(Res.string.source_plugin_version, version),
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Both side controls center on the whole summary, including wrapped badges.
                    if (compact && (nsfw || update || showRegion || languages.size == 1)) badges()
                    if (compact && status == null) pluginBlockLabel(entry.openBlock)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                EviloIconButton(EviloIcons.Info, stringResource(Res.string.plugin_about_for, plugin.name),
                    onSettings, enabled = interactive, style = if (compact) EviloIconButtonStyle.INSET else EviloIconButtonStyle.PLAIN)
            }
            if (!compact && plugin.description.isNotBlank()) Text(crow.evilo.ui.displayText(plugin.description), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!compact) badges()
            if (!compact && status == null) pluginBlockLabel(entry.openBlock)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun PluginAvatar(name: String, url: String, allowHttp: Boolean, images: EviloImages, attempt: Int = 0, onFailure: ((ImageFailure?) -> Unit)? = null) {
    val request = remember(url, allowHttp, images, attempt) { if (url.isBlank()) null else images.iconRequest(url, allowHttp, attempt) }
    val displayedName = crow.evilo.ui.displayText(name)
    EviloAsyncImage(request, images.loader, displayedName, Modifier.size(EviloLayout.AvatarSize).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Fit,
        placeholder = { Text(displayedName.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) },
        presentation = ImagePresentation.ICON, address = url, onFailure = onFailure)
}

@Composable
private fun BrowseSourcesDialog(state: PluginHomeState, dispatch: (PluginHomeIntent) -> Unit) {
    EviloDialog(
        onDismissRequest = { dispatch(PluginHomeIntent.DismissOverlay) },
        title = stringResource(Res.string.browse_filter_source),
        icon = EviloIcons.Tune,
        actions = {
            EviloDialogButton(stringResource(Res.string.home_cancel),
                onClick = { dispatch(PluginHomeIntent.DismissOverlay) }, primary = false)
            EviloDialogButton(stringResource(Res.string.browse_manage_sources_action), onClick = {
                dispatch(PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.BrowseSources))
                dispatch(PluginHomeIntent.ShowSources)
            })
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
        ) {
            BrowseSourceOptionRow(
                label = stringResource(Res.string.browse_all_sources),
                selected = state.browseSourceId == null,
                onClick = { dispatch(PluginHomeIntent.SelectBrowseSource(null)) },
            )
            state.catalog.subscriptions.filter { it.enabled }.forEach { source ->
                BrowseSourceOptionRow(
                    label = sourceName(state, source.id),
                    selected = state.browseSourceId == source.id,
                    onClick = { dispatch(PluginHomeIntent.SelectBrowseSource(source.id)) },
                )
            }
        }
    }
}

@Composable
private fun BrowseSourceOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f) else Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EviloLayout.MinimumTouchTarget)
                .padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        ) {
            RadioButton(selected = selected, onClick = null)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

