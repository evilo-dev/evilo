package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.model.MediaKind
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginAuthor
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginRepositoryState
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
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

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginSourceTouchSceneTest {
    @Test
    fun pluginSourceCopyViewButtonMeets48dpAndDispatchesOnce() = runTest {
        val release = PluginRelease(
            version = "1.0.0",
            versionCode = 1,
            kinds = setOf(MediaKind.MANGA),
            languages = listOf("en"),
            manifestUrl = "https://plugins.example.com/1/manifest.wlm",
            sourceUrl = "https://code.example.com/tree/1",
            sourceRevision = "a".repeat(40),
            sourceArchiveUrl = "https://plugins.example.com/1/sources.zip",
            sourceArchiveSha256 = "b".repeat(64),
            publishedAt = "2026-11-09T00:00:00Z",
        )
        val plugin = CatalogPlugin(
            id = "demo.plugin",
            name = "Demo Plugin",
            authors = listOf(PluginAuthor("Fixture Author")),
            overseas = false,
            languages = listOf("en"),
            kinds = setOf(MediaKind.MANGA),
            nsfw = false,
            description = "Fixture description.",
            sourceUrl = "https://code.example.com/plugin",
            iconUrl = "",
            version = "1.0.0",
            createdAt = "2026-11-08T00:00:00Z",
            updatedAt = "2026-11-09T00:00:00Z",
            availableVersions = listOf(release),
        )
        val subscription = CatalogSubscription("demo-source", "https://plugins.example.com/catalog.json")
        val installation = InstalledPlugin(
            sourceId = subscription.id,
            sourceUrl = subscription.url,
            plugin = plugin,
            release = release,
            installedAt = "2026-11-09T00:00:00Z",
            allowHttp = false,
        )
        val entry = PluginEntry(
            key = installation.key,
            listing = null,
            installation = installation,
            releases = listOf(PluginReleaseChoice(release, blocked = null)),
            recommended = release,
            openBlockReason = null,
        )
        val state = PluginHomeState(
            catalog = PluginRepositoryState(subscriptions = listOf(subscription)),
            entries = mapOf(entry.key to entry),
        )
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 360, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PluginSourceCopy(state, entry) { dispatched += it }
                    }
                }
            }
        }
        try {
            settle(scene)
            val view = control(scene, "View this source copy")
            val bounds = view.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "View source copy needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "View source copy must stay inside 360dp: $bounds")
            capture(scene, "plugin-source-copy-360")

            val useDefault = scene.textButton("Use as default")
            val defaultBounds = useDefault.boundsInRoot
            assertTrue(defaultBounds.height >= 47.5f, "Use as default needs a 48dp touch target: $defaultBounds")
            assertTrue(defaultBounds.left >= -0.5f && defaultBounds.right <= 360.5f, "Use as default outside 360dp: $defaultBounds")
            assertTrue(
                useDefault.boundsInRoot.right <= view.boundsInRoot.left + 0.5f ||
                    view.boundsInRoot.right <= useDefault.boundsInRoot.left + 0.5f ||
                    useDefault.boundsInRoot.bottom <= view.boundsInRoot.top + 0.5f ||
                    view.boundsInRoot.bottom <= useDefault.boundsInRoot.top + 0.5f,
                "Use as default must not overlap View this source copy: ${useDefault.boundsInRoot} vs $view.boundsInRoot",
            )
            tap(scene, defaultBounds.center)
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.SelectPreferredInstallation(entry.key)),
                dispatched.take(1), "Use as default must dispatch SelectPreferredInstallation once.")

            tap(scene, bounds.center)
            settle(scene)
            assertEquals(listOf(PluginHomeIntent.ManagePlugin(entry.key)), dispatched.drop(1),
                "View this source copy must dispatch ManagePlugin once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun addSourceClearUrlButtonMeets48dpAndClearsField() = runTest {
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AddPluginSourceScreen(PluginHomeState(), dispatch = { dispatched += it })
                    }
                }
            }
        }
        try {
            settle(scene)
            val field = textField(scene)
            assertEquals(true, field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(
                AnnotatedString("https://plugins.example.com/catalog.json"),
            ))
            settle(scene)
            val clear = control(scene, "Clear URL")
            val bounds = clear.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Clear URL needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Clear URL must stay inside 360dp: $bounds")
            capture(scene, "plugin-add-source-clear-360")

            tap(scene, bounds.center)
            settle(scene)
            val after = textField(scene)
            assertTrue(after.config.getOrNull(SemanticsProperties.EditableText)?.text.isNullOrEmpty(),
                "Clear URL must empty the source URL field.")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Clear URL" } == true
            }, "Clear URL should disappear after clearing the field.")
            assertTrue(dispatched.isEmpty(), "Clearing the field must not dispatch add source.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun addSourceSubmitMeets48dpAndDispatchesOnce() = runTest {
        val dispatched = mutableListOf<PluginHomeIntent>()
        val visible = mutableStateOf(true)
        val scene = ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val pages = rememberSaveableStateHolder()
                        if (visible.value) pages.SaveableStateProvider("add-source") {
                            AddPluginSourceScreen(PluginHomeState(), dispatch = { dispatched += it })
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val field = textField(scene)
            assertEquals(true, field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(
                AnnotatedString("https://plugins.example.com/catalog.json"),
            ))
            settle(scene)
            val subscribe = scene.textButton("Subscribe")
            val bounds = subscribe.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Subscribe needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Subscribe outside 360dp: $bounds")
            capture(scene, "plugin-add-source-submit-360")
            tap(scene, bounds.center)
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(
                PluginHomeIntent.AddSource("https://plugins.example.com/catalog.json", false),
            ), dispatched, "Subscribe must dispatch AddSource once.")
            assertEquals("https://plugins.example.com/catalog.json",
                textField(scene).config.getOrNull(SemanticsProperties.EditableText)?.text,
                "Keep the URL available while waiting or retrying.")
            visible.value = false
            settle(scene)
            visible.value = true
            settle(scene)
            assertEquals("", textField(scene).config.getOrNull(SemanticsProperties.EditableText)?.text,
                "Adding the next source must not append its address to the last one.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun sourceSettingsCoreActionsMeet48dpAndDispatchOnce() = runTest {
        val subscription = CatalogSubscription("demo-source", "https://plugins.example.com/catalog.json")
        val state = PluginHomeState(catalog = PluginRepositoryState(subscriptions = listOf(subscription)))
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 1400, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PluginSourceSettingsScreen(state, subscription.id) { dispatched += it }
                    }
                }
            }
        }
        try {
            settle(scene)
            val copy = scene.textButton("Copy source URL")
            val check = scene.textButton("Check updates")
            val remove = scene.textButton("Remove source")
            listOf("Copy source URL" to copy, "Check updates" to check, "Remove source" to remove).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            capture(scene, "plugin-source-settings-actions-360")
            tap(scene, check.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.RefreshSource("demo-source")), dispatched)
            tap(scene, remove.boundsInRoot.center)
            settle(scene)
            assertEquals(2, dispatched.size)
            assertEquals(PluginHomeIntent.RequestSourceRemoval("demo-source"), dispatched.last())
        } finally {
            scene.close()
        }
    }

    private fun ImageComposeScene.textButton(label: String): SemanticsNode =
        nodes(this).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun textField(scene: ImageComposeScene): SemanticsNode =
        nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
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
