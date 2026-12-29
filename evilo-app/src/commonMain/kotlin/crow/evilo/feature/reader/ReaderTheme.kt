package crow.evilo.feature.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Alignment
import crow.evilo.ui.eviloCanvas
import crow.evilo.ui.EviloBarTransition
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.model.MediaKind
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloColorScheme
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.staticCompositionLocalOf

internal fun readerDarkTheme(background: ReaderBackground, appDark: Boolean): Boolean = when (background) {
    ReaderBackground.THEME -> appDark
    ReaderBackground.LIGHT -> false
    ReaderBackground.DARK -> true
}

/** Color and content roles cover chrome and sheets, not only the content viewport. */
@Composable
internal fun ReaderTheme(background: ReaderBackground, content: @Composable () -> Unit) {
    val dark = readerDarkTheme(background, LocalEviloDarkTheme.current)
    val colors = when (background) {
        ReaderBackground.THEME -> MaterialTheme.colorScheme
        ReaderBackground.LIGHT, ReaderBackground.DARK -> eviloColorScheme(dark)
    }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalEviloDarkTheme provides dark, content = content)
    }
}

@Composable
internal fun ReaderPageSurface(background: ReaderBackground, canvas: Boolean = false, content: @Composable () -> Unit) {
    ReaderTheme(background) {
        Surface(Modifier.fillMaxSize().then(if (canvas) Modifier.eviloCanvas() else Modifier),
            color = if (canvas) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground, content = content)
    }
}

/** The parent has already consumed IME padding; paint only the remaining safe bottom. */
@Composable
internal fun ReaderBottomBar(visible: Boolean, modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom), content: @Composable () -> Unit) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(insets)) {
            EviloBarTransition(visible, alignment = Alignment.Bottom, content = content)
        }
    }
}

internal fun readerHasPage(state: MediaBrowserState?, connected: Boolean): Boolean = connected &&
    state != null && state.page == MediaBrowserPage.READER && state.chapters.getOrNull(state.chapterIndex ?: -1) != null

/** Registers existing route flows; the root alone chooses and applies the window theme. */
internal class ReaderThemeOwner {
    private val registrations = mutableStateListOf<ReaderThemeRegistration>()

    fun register(registration: ReaderThemeRegistration) { registrations.add(registration) }
    fun unregister(registration: ReaderThemeRegistration) { registrations.remove(registration) }

    fun current(home: PluginHomeState?): ReaderThemeRegistration? {
        val currentHome = home ?: return null
        val offline = currentHome.page as? HomePage.OfflineBrowser
        if (offline != null) {
            val key = offline.workKey
            return registrations.lastOrNull { it.installationKey == "${key.sourceId}:${key.mediaId.pluginId}" &&
                it.kind == key.mediaId.kind && it.session.verifiedPublisherId == key.publisherId &&
                it.state.value.selectedItem?.id == key.mediaId && it.connected.value }
        }
        val page = currentHome.page as? HomePage.PluginBrowser ?: return null
        val active = currentHome.connection.active?.takeIf { it.installationKey == page.key } ?: return null
        return registrations.lastOrNull { it.installationKey == page.key && it.session === active.session &&
            it.kind == page.targetKind }
    }
}

internal class ReaderThemeRegistration(
    val installationKey: String,
    val session: MediaSourceSession,
    val kind: MediaKind,
    val state: StateFlow<MediaBrowserState>,
    val connected: StateFlow<Boolean>,
    val coverStatusBar: StateFlow<Boolean>? = null,
)

internal val LocalReaderThemeOwner = staticCompositionLocalOf<ReaderThemeOwner?> { null }

/** A dark cover gradient needs light status icons without recoloring the bottom bar. */
@Composable
internal fun readerCoverStatusBar(owner: ReaderThemeOwner, home: PluginHomeState?): Boolean {
    val registration = owner.current(home)
    return key(registration) {
        val cover = registration?.coverStatusBar?.collectAsState()?.value == true
        val connected = registration?.connected?.collectAsState()?.value == true
        cover && connected
    }
}

@Composable
internal fun readerSystemBarsDark(owner: ReaderThemeOwner, home: PluginHomeState?,
    background: ReaderBackground, appDark: Boolean): Boolean {
    val registration = owner.current(home)
    return key(registration) {
        val state = registration?.state?.collectAsState()?.value
        val connected = registration?.connected?.collectAsState()?.value == true
        val reading = readerHasPage(state, connected)
        readerDarkTheme(if (reading) background else ReaderBackground.THEME, appDark)
    }
}
