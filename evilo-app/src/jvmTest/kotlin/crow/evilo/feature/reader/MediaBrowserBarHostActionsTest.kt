package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class, ExperimentalCoroutinesApi::class)
class MediaBrowserBarHostActionsTest {
    @Test
    fun hostedCatalogTopBarUpdatesImmediatelyWhenSessionConnectsWithoutLeavingCatalog() = runTest {
        var connected by mutableStateOf(false)
        val host = MediaBrowserBarHost()
        val routeKey = "plugin-browser:official:crow.evilo.source.copymanga:MANGA"
        val scene = ImageComposeScene(480, 120, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                val barActionsState by rememberUpdatedState(
                    MediaBrowserBarActionsState(
                        page = MediaBrowserPage.CATALOG,
                        busy = false,
                        savedReferenceUnavailable = false,
                        hasSaved = false,
                        enabled = true,
                        connected = connected,
                        configuration = PluginConfiguration(),
                        hasAccess = false,
                        hasDiagnostics = false,
                    ),
                )
                val stableActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = remember {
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
                            onSettings = {},
                            onInteraction = { _, _ -> },
                            onAccess = null,
                            onDiagnostics = null,
                        )
                    }
                }
                val owner = remember { Any() }
                val spec = MediaBrowserBarSpec(
                    title = "CopyManga",
                    subtitle = "v1.0.1",
                    backEnabled = true,
                    onBack = {},
                    onKeyEvent = { false },
                    actions = stableActions,
                )
                SideEffect { host.publish(routeKey, owner, spec) }

                Column(Modifier.fillMaxSize()) {
                    val published = host.entry(routeKey)?.spec
                    if (published != null) {
                        TopAppBar(
                            title = {},
                            actions = { published.actions(this) },
                        )
                    }
                }
            }
        }
        try {
            val disconnectedActionsHash = renderRightActionRegion(scene)
            connected = true
            val connectedActionsHash = renderRightActionRegion(scene)
            assertNotEquals(
                disconnectedActionsHash,
                connectedActionsHash,
                "Settings icon must appear in hosted TopAppBar immediately once connected becomes true.",
            )
        } finally {
            scene.close()
        }
    }

    private fun TestScope.renderRightActionRegion(scene: ImageComposeScene): Long {
        repeat(18) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 17L
            for (y in 0 until pixels.height step 2) {
                for (x in (pixels.width - 120) until pixels.width step 2) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
