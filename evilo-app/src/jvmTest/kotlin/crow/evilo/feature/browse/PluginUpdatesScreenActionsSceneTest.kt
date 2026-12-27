package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import coil3.PlatformContext
import crow.evilo.app.AppPluginController
import crow.evilo.app.EviloImages
import crow.evilo.app.PluginSessionConnector
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginUpdatesScreenActionsSceneTest {
    @Test
    fun emptyCheckUpdatesActionMeets48dpAndDispatchesOnce() = runTest {
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("This scene must not request network.") }) { followRedirects = false },
            requestTimeoutMillis = 0,
        )
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val repository = PluginCatalogRepository(
            MemoryPluginCatalogStore(), preferences, transport, HostDescriptor("1.0.0", 1, capabilities = emptySet()),
        )
        val controller = AppPluginController(repository, PluginSessionConnector { _, _, _, _ ->
            error("No plugin session is expected for an empty update list.")
        }, backgroundScope)
        val updatesStore = PluginUpdatesStore(repository, controller, backgroundScope)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val container = koinApplication { modules(module { single { updatesStore }; single { images } }) }
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                KoinIsolatedContext(container) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            PluginUpdatesScreen(
                                homeState = PluginHomeState(),
                                dispatch = { dispatched += it },
                            )
                        }
                    }
                }
            }
        }
        try {
            repository.initialize()
            settle(scene)
            val check = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Check updates" } == true
            }
            val bounds = check.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Check updates needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Check updates outside 360dp: $bounds")
            capture(scene, "plugin-updates-empty-check-360")
            check.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.RefreshInstalled), dispatched)
        } finally {
            scene.close()
            updatesStore.close()
            controller.close()
            images.close()
            transport.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(20) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
