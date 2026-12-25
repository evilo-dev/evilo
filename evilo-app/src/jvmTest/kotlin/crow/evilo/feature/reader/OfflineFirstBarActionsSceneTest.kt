package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.feature.downloads.OfflineFirstMediaSourceSession
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.plugin.api.*
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class, ExperimentalCoroutinesApi::class)
class OfflineFirstBarActionsSceneTest {
    @Test
    fun offlineWrappingKeepsPluginInteractionAndSessionAccessMenuActionsVisible() = runTest {
        val declaredConfiguration = PluginConfiguration(
            entries = listOf(PluginInteractionEntry("options", PluginLabel("Options"), setOf(PluginInteractionLocation.CATALOG))),
            access = listOf(PluginAccessRequirement("account", PluginLabel("Account"), PluginAccessKind.TOKEN, actionId = "token-account")),
            actions = listOf(PluginAccessAction("token-account", PluginLabel("Authorize"), "account", PluginAccessActionKind.SESSION_TOKEN,
                grants = listOf(PluginCredentialGrant("https://api.example.invalid", pathPrefix = "/api/")))),
        )
        val live = object : ConfigurableMediaSourceSession {
            override val configuration = declaredConfiguration
            override val source = object : MediaSource {
                override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L, setOf(MediaKind.MANGA), listOf("en"))
                override suspend fun execute(operation: PluginOperation) = PluginResult()
                override suspend fun close() = Unit
            }
            override fun grantCredential(actionId: String, accountId: String, secret: String): PluginCredentialReference =
                error("This scene does not grant credentials.")
            override fun revokeCredential(reference: PluginCredentialReference) = Unit
            override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url = url, headers = headers)
            override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("This scene does not load images.")
            override fun externalStreamUrl(stream: MediaStream) = stream.url
            override suspend fun close() = Unit
        }
        val wrapped = OfflineFirstMediaSourceSession.wrap(live, "src:demo.plugin", MemoryOfflineDownloadStore())
        val interactions = mutableListOf<Pair<String, PluginInteractionLocation>>()
        var accessClicks = 0
        var settingsClicks = 0
        val scene = ImageComposeScene(480, 320, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column {
                        TopAppBar(title = { Text("Plugin") }, actions = {
                            val current = wrapped.pluginConfiguration
                            MediaBrowserBarActions(MediaBrowserPage.CATALOG, busy = false, savedReferenceUnavailable = false,
                                hasSaved = false, enabled = true, connected = true, configuration = current,
                                onSettings = { settingsClicks++ }, onInteraction = { entry, location -> interactions += entry to location },
                                onAccess = if (current.actions.any { it.kind == PluginAccessActionKind.SESSION_TOKEN }) ({ accessClicks++ }) else null,
                                onDiagnostics = null)
                        })
                    }
                }
            }
        }
        try {
            settle(scene)
            assertEquals(2, buttons(scene).size, "The plugin menu and settings action must remain visible after offline wrapping.")
            tap(scene, buttons(scene).first())
            settle(scene)
            var items = menuItems(scene)
            assertEquals(2, items.size, "The menu must retain both the plugin entry and session access action.")
            capture(scene, "offline-plugin-actions")
            activateMenuItem(items.single { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Options" } == true })
            settle(scene)
            assertEquals(listOf("options" to PluginInteractionLocation.CATALOG), interactions)
            tap(scene, buttons(scene).first())
            settle(scene)
            items = menuItems(scene)
            activateMenuItem(items.single { it.config.getOrNull(SemanticsProperties.Text)?.none { text -> text.text == "Options" } == true })
            settle(scene)
            assertEquals(1, accessClicks)
            tap(scene, buttons(scene).last())
            settle(scene)
            assertEquals(1, settingsClicks)
            assertTrue(menuItems(scene).isEmpty())
            capture(scene, "offline-plugin-toolbar")
        } finally {
            scene.close()
            wrapped.close()
        }
    }

    private fun buttons(scene: ImageComposeScene) = allNodes(scene)
        .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
        .sortedBy { it.boundsInRoot.left }

    private fun menuItems(scene: ImageComposeScene) = buttons(scene)
        .filter { it.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun activateMenuItem(node: SemanticsNode) {
        assertTrue(node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true,
            "Popup menu items must support accessibility activation.")
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(18) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
