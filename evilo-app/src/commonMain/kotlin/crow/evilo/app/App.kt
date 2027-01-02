package crow.evilo.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import crow.evilo.font.FontCatalog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import coil3.compose.LocalPlatformContext
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.app_loading
import crow.evilo.app.resources.app_retry
import crow.evilo.feature.browse.PluginHome
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.reader.LocalReaderThemeOwner
import crow.evilo.feature.reader.ReaderBackground
import crow.evilo.feature.reader.ReaderThemeOwner
import crow.evilo.feature.reader.readerSystemBarsDark
import androidx.compose.runtime.key
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloThemeRevealHost
import crow.evilo.ui.EviloFullscreenOverlayHost
import crow.evilo.ui.LocalEviloStatusBarDark
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.platformThemeApplied
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.KoinIsolatedContext

@Composable
fun App(debugDiagnostics: Boolean = platformDebugDiagnostics(), contentReady: Boolean = true) {
    val inspection = LocalInspectionMode.current
    val factory = if (inspection) remember { AppStorageFactory { AppStorage.preview() } } else rememberAppStorageFactory()
    val context = LocalPlatformContext.current
    val environments = remember { Mutex() }
    var environment by remember { mutableStateOf<AppEnvironment?>(null) }
    var startupError by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(factory, context, attempt, debugDiagnostics) {
        // A retry cannot open the same DataStore files until the previous environment has closed.
        environments.withLock {
            startupError = null
            var owned: AppEnvironment? = null
            var failure: Throwable? = null
            try {
                val ready = AppEnvironment.create(factory, context, CoroutineScope(currentCoroutineContext()), debugDiagnostics)
                owned = ready
                environment = ready
                if (!inspection) ready.home.dispatch(PluginHomeIntent.RefreshInstalled)
                awaitCancellation()
            } catch (error: Throwable) {
                failure = error
                if (error is CancellationException || error !is Exception) throw error
                startupError = (error.message ?: error.toString()).take(4000)
            } finally {
                if (environment === owned) environment = null
                try {
                    withContext(NonCancellable) { owned?.close() }
                } catch (closeFailure: Throwable) {
                    val original = failure
                    if (original != null) {
                        if (original !== closeFailure) original.addSuppressed(closeFailure)
                    } else startupError = (closeFailure.message ?: closeFailure.toString()).take(4000)
                }
            }
        }
    }

    val currentEnvironment = environment
    val fontState = currentEnvironment?.fonts?.state?.collectAsState()?.value
    val fontId = fontState?.selectedId ?: FontCatalog.SYSTEM_ID
    val family = remember(currentEnvironment, fontId, fontState?.selectedFont) {
        fontState?.selectedFont?.let { currentEnvironment.fontLoader.family(it) } ?: FontFamily.Default
    }
    val appearanceState = currentEnvironment?.appearance?.state?.collectAsState()?.value
    val appearance = appearanceState?.settings ?: crow.evilo.appearance.AppearanceSettings()
    val readerThemeOwner = remember(currentEnvironment) { ReaderThemeOwner() }
    val homeState = key(currentEnvironment) { currentEnvironment?.home?.state?.collectAsState()?.value }
    val readerBackground = key(currentEnvironment) {
        currentEnvironment?.readerSettings?.state?.collectAsState()?.value?.settings?.background
            ?: ReaderBackground.THEME
    }
    EviloTheme(fontFamily = family, fontWeight = FontWeight(fontState?.selectedFont?.weight ?: 400), appearance = appearance) {
    EviloThemeRevealHost(appearance, appearanceState?.revision ?: 0L, appearanceState?.saving == true) {
    CompositionLocalProvider(LocalEviloSearchHistory provides currentEnvironment?.searchHistory,
        crow.evilo.feature.settings.LocalScriptSettings provides currentEnvironment?.appearance,
        LocalReaderThemeOwner provides readerThemeOwner) {
    EviloFullscreenOverlayHost {
        // Resolve the current route, not animated outgoing page effects, and restore app mode on leave.
        val barsDark = readerSystemBarsDark(readerThemeOwner,
            homeState.takeIf { contentReady }, readerBackground, LocalEviloDarkTheme.current)
        val statusBarDark = barsDark ||
            crow.evilo.ui.LocalEviloFullscreenOverlay.current.entry?.key == crow.evilo.feature.reader.CatalogPreviewKey ||
            crow.evilo.feature.reader.readerCoverStatusBar(readerThemeOwner, homeState.takeIf { contentReady })
        platformThemeApplied(barsDark, statusBarDark = statusBarDark)
        CompositionLocalProvider(LocalEviloStatusBarDark provides statusBarDark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surfaceContainerLow,
                MaterialTheme.colorScheme.background)))) {
                val ready = environment
                val showApp = ready != null && contentReady
                val splash = remember { MutableTransitionState(true) }
                splash.targetState = !showApp
                // Never retain a closed environment in an outgoing AnimatedContent snapshot.
                if (ready != null && showApp) CompositionLocalProvider(LocalAppDiagnostics provides debugDiagnostics) {
                    KoinIsolatedContext(ready.koin) { PluginHome() }
                }
                AnimatedVisibility(
                    visibleState = splash,
                    modifier = Modifier.fillMaxSize(),
                    enter = EnterTransition.None,
                    exit = fadeOut(EviloMotion.componentSpec()),
                ) {
                    AppStartupSurface(error = startupError, onRetry = {
                        startupError = null
                        attempt++
                    })
                }
            }
        }
        }
    }
    }
    }
    }
}

/** Also used before Android permission resolution; this surface opens no app resources. */
@Composable
fun AppStartup() {
    EviloTheme { AppStartupSurface() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppStartupSurface(error: String? = null, onRetry: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(EviloSpacing.ExtraLarge), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = EviloLayout.PageStateMaxWidth), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraLarge)) {
                Text("evilo", style = MaterialTheme.typography.displayMedium, color = colors.primary)
                if (error == null) {
                    LoadingIndicator(Modifier.size(EviloLayout.LoadingIndicatorSize), color = colors.primary)
                    Text(stringResource(Res.string.app_loading), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                } else {
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = colors.error,
                        textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                    ) {
                        Icon(EviloIcons.Refresh, null, Modifier.size(EviloLayout.InlineIconSize))
                        Text(stringResource(Res.string.app_retry), Modifier.padding(start = EviloSpacing.Small))
                    }
                }
            }
        }
    }
}
